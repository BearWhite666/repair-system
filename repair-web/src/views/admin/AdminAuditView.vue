<script setup lang="ts">
import { Icon } from '@iconify/vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { exportAudit, loadAudit, loadAuditDetail, lookupDiagnostic } from '@/api/auditDiagnostics'
import type { AuditDetail, AuditFilters, AuditPage, AuditRow, DiagnosticResult } from '@/api/auditDiagnostics'
import type { ApiError } from '@/api/http'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import {
  actionCode,
  actionOptions,
  actionTitle,
  actorTitle,
  errorTitle,
  formatDate,
  formatDatePart,
  formatFilterDate,
  formatTimePart,
  projectedFields,
  reasonTitle,
  resourceCode,
  resourceOptions,
  resourceTitle,
  resultOptions,
  resultTitle,
  resultTone,
  roleTitle,
  routeTitle,
} from '@/diagnostics/auditPresentation'
import { normalizedShortCode, normalizedTraceId } from '@/diagnostics/trace'

type Mode = 'audit' | 'diagnostics'
type Range = 'day' | 'week' | 'month' | 'custom'
type LookupState = 'idle' | 'loading' | 'missing' | 'forbidden' | 'failed' | 'ready'

const DAY = 86_400_000
const EXPORT_LIMIT = 10_000
const ranges: { value: Range; label: string }[] = [
  { value: 'day', label: '近 24 小时' },
  { value: 'week', label: '近 7 天' },
  { value: 'month', label: '近 30 天' },
  { value: 'custom', label: '自定义时间' },
]
const modes: { value: Mode; label: string }[] = [
  { value: 'audit', label: '操作记录' },
  { value: 'diagnostics', label: '按错误编号定位' },
]
const pageSizes = [20, 50, 100].map((value) => ({ value, label: value + ' 条/页' }))
const emptyForm = () => ({
  range: 'week' as Range,
  from: '',
  to: '',
  actor: '',
  action: '',
  customAction: '',
  result: '',
  resourceType: '',
  customResource: '',
  resourceId: '',
  traceId: '',
})

const mode = ref<Mode>('audit')
const form = reactive(emptyForm())
const advanced = ref(false)
const size = ref(20)
const criteria = ref<AuditFilters>()
const applied = ref('')
const rows = ref<AuditPage>({ rows: [], total: 0, page: 1, size: 20 })
const loading = ref(true)
const listError = ref('')
const formError = ref('')
const exporting = ref(false)
const exportFeedback = ref('')
const selected = ref<AuditRow>()
const drawer = ref(false)
const detail = ref<AuditDetail>()
const detailLoading = ref(false)
const detailError = ref('')
const detailCopy = ref('')
const code = ref('')
const found = ref<DiagnosticResult>()
const lookupState = ref<LookupState>('idle')
const lookupReference = computed(() => normalizedShortCode(code.value.trim()))
const lookupTrace = computed(() => normalizedTraceId(code.value.trim()))
const lookupValid = computed(() => !!(lookupReference.value || lookupTrace.value))
const lookupHint = computed(() =>
  code.value.trim() && !lookupValid.value
    ? '编号不完整，请粘贴完整短码或 32 位追踪编号。'
    : '从错误提示复制短码或 32 位追踪编号。',
)
const lookupCopy = ref('')
const matchedCode = ref('')
let opener: HTMLElement | undefined
let searchTimer: ReturnType<typeof setTimeout> | undefined
let listRequest: AbortController | undefined
let detailRequest: AbortController | undefined
let lookupRequest: AbortController | undefined
let exportRequest: AbortController | undefined

const fingerprint = computed(() => JSON.stringify(form))
const advancedCount = computed(
  () => [form.resourceType, form.resourceId.trim(), form.traceId.trim()].filter(Boolean).length,
)
const changes = computed(() => projectedFields(detail.value))
const showBefore = computed(() => Object.values(detail.value?.before ?? {}).some((value) => value != null))
const showAfter = computed(() => Object.values(detail.value?.after ?? {}).some((value) => value != null))
const events = computed(() =>
  [...(found.value?.serverErrors ?? []), ...(found.value?.clientErrors ?? [])].sort(
    (a, b) => Date.parse(b.occurredAt) - Date.parse(a.occurredAt),
  ),
)
const exportAvailable = computed(
  () =>
    !!criteria.value &&
    !loading.value &&
    !listError.value &&
    fingerprint.value === applied.value &&
    rows.value.total > 0 &&
    rows.value.total <= EXPORT_LIMIT,
)
const exportHint = computed(() => {
  if (formError.value) return '请完善筛选条件后导出'
  if (fingerprint.value !== applied.value || loading.value) return '筛选记录正在更新，完成后可导出'
  if (!loading.value && !listError.value && rows.value.total > EXPORT_LIMIT) return '超过 10,000 条，请缩短时间范围'
  if (!loading.value && !listError.value && rows.value.total === 0) return '当前没有可导出的记录'
  return '导出当前查询，最多 31 天、10,000 条'
})

const lookupEmpty = computed(() => {
  if (lookupState.value === 'missing') {
    return {
      icon: 'ph:tray',
      title: '未找到与此编号关联的记录',
      description: '请检查编号是否完整，或确认编号是否已过期。',
    }
  }
  if (lookupState.value === 'forbidden') {
    return { icon: 'ph:lock-key', title: '没有查看诊断摘要的权限', description: '请联系有操作审计权限的管理员。' }
  }
  if (lookupState.value === 'failed') {
    return { icon: 'ph:warning-circle', title: '暂时无法读取诊断摘要', description: '请稍后重试。' }
  }
  return {
    icon: 'ph:magnifying-glass',
    title: '输入错误编号开始定位',
    description: '可使用提示中复制的短码，或完整的 32 位追踪编号。',
  }
})

function invalid(message: string) {
  formError.value = message
  return undefined
}

function validId(value: string) {
  return /^[1-9]\d{0,18}$/.test(value) && (value.length < 19 || value <= '9223372036854775807')
}

function filtersFromForm(): AuditFilters | undefined {
  const now = Date.now()
  const range = form.range
  const custom = range === 'custom'
  const previous = custom ? new Date(form.from).getTime() : now - { day: 1, week: 7, month: 30 }[range] * DAY
  const end = custom ? new Date(form.to).getTime() : now
  if (!Number.isFinite(previous) || !Number.isFinite(end)) return invalid('请选择完整的开始时间和结束时间')
  if (previous < now - 180 * DAY || end > now || end <= previous || end - previous > 31 * DAY)
    return invalid('请选择近 180 天内不超过 31 天的范围，结束时间应晚于开始时间')
  const value: AuditFilters = { from: new Date(previous).toISOString(), to: new Date(end).toISOString() }
  const actor = form.actor.trim()
  if (actor) {
    if (/^[0-9]+$/.test(actor)) {
      if (!validId(actor)) return invalid('请输入有效的用户编号')
      value.actorId = actor
    } else {
      if (actor.length > 64 || actor.includes('@') || !/\p{L}/u.test(actor) || /[\p{Cc}\p{Cf}]/u.test(actor))
        return invalid('请输入完整的操作者显示名或用户编号')
      value.actorName = actor
    }
  }
  const resourceId = form.resourceId.trim()
  if (resourceId) {
    if (!validId(resourceId)) return invalid('请输入有效的资源编号')
    value.resourceId = resourceId
  }
  const action = (form.action === 'custom' ? form.customAction : form.action).trim().toUpperCase()
  if (form.action && !/^[A-Z][A-Z0-9_]{0,63}$/.test(action)) return invalid('请输入有效的动作代码')
  if (action) value.action = action
  const resource = (form.resourceType === 'custom' ? form.customResource : form.resourceType).trim().toUpperCase()
  if (form.resourceType && !/^[A-Z][A-Z0-9_]{0,31}$/.test(resource)) return invalid('请输入有效的资源类型代码')
  if (resource) value.resourceType = resource
  if (form.result) value.result = form.result
  if (form.traceId.trim()) {
    const traceId = normalizedTraceId(form.traceId.trim())
    if (!traceId) return invalid('请输入完整的 32 位追踪编号')
    value.traceId = traceId
  }
  return value
}

function cancelStaleExport() {
  if (exporting.value) {
    exportRequest?.abort()
    exporting.value = false
  }
  exportFeedback.value = ''
}

function search() {
  clearTimeout(searchTimer)
  searchTimer = undefined
  listRequest?.abort()
  cancelStaleExport()
  formError.value = ''
  const filters = filtersFromForm()
  if (!filters) {
    loading.value = false
    return
  }
  criteria.value = filters
  applied.value = fingerprint.value
  rows.value = { rows: [], total: 0, page: 1, size: size.value }
  void refresh(1)
}

// Element Plus 在中文输入法合成结束后再发出 input；文本统一防抖。
function scheduleSearch() {
  clearTimeout(searchTimer)
  listRequest?.abort()
  cancelStaleExport()
  formError.value = ''
  loading.value = true
  searchTimer = setTimeout(search, 300)
}

function refreshPage(page: number) {
  if (searchTimer || fingerprint.value !== applied.value) search()
  else void refresh(page)
}

function reset() {
  Object.assign(form, emptyForm())
  advanced.value = false
  search()
}

function restricted(error: unknown) {
  const status = (error as ApiError | undefined)?.status
  return status === 401 || status === 403
}

async function refresh(page: number) {
  if (!criteria.value) return
  listRequest?.abort()
  const request = new AbortController()
  listRequest = request
  loading.value = true
  listError.value = ''
  try {
    const result = await loadAudit(criteria.value, page, size.value, request.signal)
    if (!request.signal.aborted) rows.value = result
  } catch (error) {
    if (request.signal.aborted) return
    rows.value = { rows: [], total: 0, page, size: size.value }
    listError.value = restricted(error) ? '没有查看操作审计的权限' : '审计记录未能加载，请重试'
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

async function openDetail(row: AuditRow, trigger?: EventTarget | null) {
  if (trigger instanceof HTMLElement) opener = trigger
  detailRequest?.abort()
  const request = new AbortController()
  detailRequest = request
  selected.value = row
  drawer.value = true
  detail.value = undefined
  detailError.value = ''
  detailCopy.value = ''
  detailLoading.value = true
  try {
    const record = await loadAuditDetail(row.id, request.signal)
    if (!request.signal.aborted) detail.value = record
  } catch (error) {
    if (!request.signal.aborted)
      detailError.value = restricted(error) ? '没有查看这条审计记录的权限' : '未能读取这条记录的详情'
  } finally {
    if (!request.signal.aborted) detailLoading.value = false
  }
}

function openRow(row: AuditRow, event: MouseEvent) {
  if (!(event.currentTarget instanceof HTMLElement)) return
  if (
    !(event.target instanceof Element && event.target.closest('button')) &&
    window.getSelection()?.isCollapsed === false
  )
    return
  const trigger = event.currentTarget.querySelector<HTMLButtonElement>('[data-audit-detail]')
  if (trigger) void openDetail(row, trigger)
}

function closeDetail() {
  detailRequest?.abort()
  detail.value = undefined
  selected.value = undefined
  const restore = opener
  opener = undefined
  void nextTick(() => {
    if (restore?.isConnected) restore.focus({ preventScroll: true })
  })
}

async function downloadCsv() {
  if (!exportAvailable.value || exporting.value || !criteria.value) return
  const request = new AbortController()
  exportRequest = request
  exporting.value = true
  exportFeedback.value = ''
  try {
    const blob = await exportAudit(criteria.value, request.signal)
    if (request.signal.aborted) return
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '操作审计.csv'
    link.click()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    exportFeedback.value = '已交给浏览器下载'
  } catch (error) {
    if (request.signal.aborted) return
    const status = (error as ApiError | undefined)?.status
    exportFeedback.value = restricted(error)
      ? '没有导出操作审计的权限'
      : status === 400 || status === 409 || status === 413
        ? '无法导出，请缩小范围后重试（最多 31 天、10,000 条）'
        : '未能导出审计文件，请重试'
  } finally {
    if (!request.signal.aborted) exporting.value = false
  }
}

function resetLookup() {
  lookupRequest?.abort()
  found.value = undefined
  lookupState.value = 'idle'
  lookupCopy.value = ''
  matchedCode.value = ''
}
async function locate() {
  if (!lookupValid.value || lookupState.value === 'loading') return
  const traceId = lookupTrace.value
  const reference = lookupReference.value
  resetLookup()
  const request = new AbortController()
  lookupRequest = request
  lookupState.value = 'loading'
  try {
    const result = await lookupDiagnostic(traceId ? { traceId } : { code: reference ?? '' }, request.signal)
    if (request.signal.aborted) return
    if (!(result.clientErrors.length || result.serverErrors.length || result.auditRows.length)) {
      lookupState.value = 'missing'
      return
    }
    matchedCode.value = reference ?? ''
    found.value = result
    lookupState.value = 'ready'
  } catch (error) {
    if (!request.signal.aborted)
      lookupState.value = restricted(error) ? 'forbidden' : (error as ApiError).status === 404 ? 'missing' : 'failed'
  }
}

async function copyTrace(trace: string, area: 'detail' | 'lookup') {
  const feedback = area === 'detail' ? detailCopy : lookupCopy
  try {
    await navigator.clipboard.writeText(trace)
    feedback.value = '追踪编号已复制'
  } catch {
    feedback.value = '未能自动复制，请选中编号手动复制'
  }
}

watch(code, resetLookup)
watch(drawer, (open) => {
  if (!open) detailRequest?.abort()
})
onMounted(search)
onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  listRequest?.abort()
  detailRequest?.abort()
  lookupRequest?.abort()
  exportRequest?.abort()
})
</script>
<template>
  <AdminDirectoryLayout
    :class="{ 'audit-diagnostic-mode': mode === 'diagnostics' }"
    title="操作审计"
    count-label="条操作记录"
    selection-unit="条"
    :total="rows.total"
    :selected="0"
    :page="rows.page"
    :page-size="size"
    :page-sizes="pageSizes"
    :table-visible="mode === 'audit' && !listError && !formError && (!loading || rows.rows.length > 0)"
    @update:page-size="size = $event"
    @page-size-change="refreshPage(1)"
    @page-change="refreshPage"
  >
    <template v-if="mode === 'audit'" #actions>
      <span :title="exportHint">
        <el-button
          :disabled="!exportAvailable"
          :loading="exporting"
          aria-describedby="audit-export-hint"
          @click="downloadCsv"
        >
          <Icon icon="ph:download-simple" aria-hidden="true" />导出 CSV
        </el-button>
        <span id="audit-export-hint" class="sr-only">{{ exportHint }}</span>
      </span>
    </template>

    <template #segments>
      <nav class="segments audit-segments" aria-label="操作审计视图">
        <button
          v-for="choice in modes"
          :key="choice.value"
          type="button"
          :aria-pressed="mode === choice.value"
          @click="mode = choice.value"
        >
          {{ choice.label }}
        </button>
      </nav>
    </template>

    <template v-if="mode === 'audit'" #filters>
      <form aria-label="筛选操作记录" @submit.prevent="search">
        <div class="audit-filters">
          <DirectorySelect
            v-model="form.range"
            class="audit-range"
            label="发生时间"
            :options="ranges"
            @change="search"
          />
          <el-input
            v-model="form.actor"
            class="audit-actor"
            aria-label="操作者显示名或用户编号"
            placeholder="操作者姓名或用户编号"
            maxlength="64"
            clearable
            @input="scheduleSearch"
          >
            <template #prefix><Icon icon="ph:user" aria-hidden="true" /></template>
          </el-input>
          <DirectorySelect
            v-model="form.action"
            class="audit-action"
            label="操作动作"
            placeholder="全部动作"
            search-placeholder="查找动作"
            :options="actionOptions"
            @change="search"
          />
          <DirectorySelect
            v-model="form.result"
            class="audit-result"
            label="操作结果"
            :options="resultOptions"
            @change="search"
          />
          <div class="audit-buttons">
            <el-button :aria-expanded="advanced" aria-controls="audit-advanced" @click="advanced = !advanced">
              <Icon icon="ph:faders-horizontal" aria-hidden="true" />高级筛选<span v-if="advancedCount"
                >（{{ advancedCount }}）</span
              >
            </el-button>
          </div>
        </div>
        <div v-if="form.range === 'custom' || form.action === 'custom'" class="audit-extra">
          <el-config-provider v-if="form.range === 'custom'" :locale="zhCn">
            <div class="audit-date-controls">
              <div>
                <label for="audit-from">开始时间（本地）</label>
                <el-date-picker
                  id="audit-from"
                  v-model="form.from"
                  type="datetime"
                  value-format="YYYY-MM-DDTHH:mm:ss"
                  format="YYYY-MM-DD HH:mm"
                  placeholder="选择开始时间"
                  :editable="false"
                  popper-class="audit-date-popper"
                  @change="search"
                />
              </div>
              <div>
                <label for="audit-to">结束时间（本地）</label>
                <el-date-picker
                  id="audit-to"
                  v-model="form.to"
                  type="datetime"
                  value-format="YYYY-MM-DDTHH:mm:ss"
                  format="YYYY-MM-DD HH:mm"
                  placeholder="选择结束时间"
                  :editable="false"
                  popper-class="audit-date-popper"
                  @change="search"
                />
              </div>
            </div>
          </el-config-provider>
          <div v-if="form.action === 'custom'">
            <label for="audit-action-code">历史动作代码</label>
            <el-input
              id="audit-action-code"
              v-model="form.customAction"
              maxlength="64"
              placeholder="输入完整动作代码"
              @input="scheduleSearch"
            />
          </div>
        </div>
        <div v-show="advanced" id="audit-advanced" class="audit-extra">
          <div>
            <span class="block">资源类型</span>
            <DirectorySelect v-model="form.resourceType" label="资源类型" :options="resourceOptions" @change="search" />
          </div>
          <div v-if="form.resourceType === 'custom'">
            <label for="audit-resource-code">历史资源类型代码</label>
            <el-input
              id="audit-resource-code"
              v-model="form.customResource"
              maxlength="32"
              placeholder="输入完整类型代码"
              @input="scheduleSearch"
            />
          </div>
          <div>
            <label for="audit-resource-id">资源编号</label>
            <el-input
              id="audit-resource-id"
              v-model="form.resourceId"
              inputmode="numeric"
              maxlength="19"
              placeholder="输入资源编号"
              @input="scheduleSearch"
            />
          </div>
          <div class="audit-trace-filter">
            <label for="audit-trace">追踪编号</label>
            <el-input
              id="audit-trace"
              v-model="form.traceId"
              maxlength="32"
              placeholder="输入完整的 32 位追踪编号"
              @input="scheduleSearch"
            />
          </div>
        </div>
        <div class="audit-filter-summary">
          <p v-if="criteria?.from && criteria.to">
            查询范围：{{ formatFilterDate(criteria.from) }} 至 {{ formatFilterDate(criteria.to) }}（本地时间）
          </p>
          <el-button text size="small" @click="reset">重置筛选</el-button>
        </div>
        <p v-if="formError" role="alert" class="mb-3 text-body-sm text-danger-fg">{{ formError }}</p>
        <p v-if="exportFeedback" role="status" class="mb-3 text-body-sm text-ink-secondary">{{ exportFeedback }}</p>
      </form>
    </template>

    <template #table-status>
      <div v-if="mode === 'audit'" class="audit-surface">
        <p v-if="loading" role="status" class="p-6 text-center text-ink-caption">正在查询操作记录…</p>
        <AdminEmptyState v-else-if="formError" icon="ph:faders-horizontal" title="完善筛选条件后显示记录" />
        <AdminEmptyState v-else icon="ph:warning-circle" :title="listError">
          <el-button @click="refreshPage(rows.page)">重试</el-button>
        </AdminEmptyState>
      </div>
    </template>

    <template #table>
      <div :aria-busy="loading">
        <table v-if="rows.rows.length" class="audit-table" aria-label="操作记录">
          <thead>
            <tr>
              <th scope="col">发生时间</th>
              <th scope="col">操作者</th>
              <th scope="col">操作动作</th>
              <th scope="col">关联资源</th>
              <th scope="col">结果</th>
              <th scope="col" class="text-right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in rows.rows"
              :key="row.id"
              :class="{ 'bg-row-selected': selected?.id === row.id }"
              @click="openRow(row, $event)"
            >
              <td class="whitespace-nowrap">
                <time :datetime="row.occurredAt">
                  {{ formatDatePart(row.occurredAt) }}<small>{{ formatTimePart(row.occurredAt) }}</small>
                </time>
              </td>
              <td>
                <strong class="font-medium">{{ actorTitle(row) }}</strong>
                <small v-if="row.actorDisplayName && row.actorId">用户 #{{ row.actorId }}</small>
              </td>
              <td>
                <strong class="font-semibold">{{ actionTitle(row.action) }}</strong>
                <small v-if="actionCode(row.action)">{{ actionCode(row.action) }}</small>
              </td>
              <td>
                {{ resourceTitle(row.resourceType) }}
                <small v-if="row.resourceId">#{{ row.resourceId }}</small>
                <small v-if="resourceCode(row.resourceType)">{{ resourceCode(row.resourceType) }}</small>
              </td>
              <td>
                <el-tag round :type="resultTone(row.result)">{{ resultTitle(row.result) }}</el-tag>
              </td>
              <td>
                <div class="row-tools">
                  <button
                    type="button"
                    data-audit-detail
                    :aria-label="'查看详情：' + actionTitle(row.action) + '，' + formatDate(row.occurredAt)"
                  >
                    <Icon icon="ph:eye" aria-hidden="true" />查看详情
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <AdminEmptyState v-else icon="ph:clipboard-text" title="没有符合条件的操作记录">
          <p class="text-body-sm text-ink-caption">试试扩大时间范围或调整筛选条件。</p>
        </AdminEmptyState>
      </div>
    </template>

    <section v-if="mode === 'diagnostics'" class="audit-diagnostics" aria-label="按错误编号定位">
      <form class="audit-lookup-form" aria-label="错误编号查询" @submit.prevent="locate">
        <label for="audit-error-number">错误编号</label>
        <div class="audit-lookup-controls">
          <el-input
            id="audit-error-number"
            v-model="code"
            maxlength="40"
            placeholder="请输入错误编号"
            aria-describedby="audit-lookup-input-feedback"
            clearable
          >
            <template #prefix><Icon icon="ph:hash" aria-hidden="true" /></template>
          </el-input>
          <el-button type="primary" native-type="submit" :disabled="!lookupValid" :loading="lookupState === 'loading'">
            <Icon icon="ph:magnifying-glass" aria-hidden="true" />定位
          </el-button>
        </div>
        <p id="audit-lookup-input-feedback" class="text-body-sm text-ink-caption" aria-live="polite">
          {{ lookupHint }}
        </p>
      </form>

      <div class="audit-lookup-result" :aria-busy="lookupState === 'loading'">
        <AdminEmptyState v-if="lookupState === 'idle'" icon="ph:magnifying-glass" title="请输入错误编号进行定位" />
        <p v-else-if="lookupState === 'loading'" role="status" class="text-body-sm text-ink-caption">
          正在定位故障记录…
        </p>
        <AdminEmptyState v-else-if="!found" :icon="lookupEmpty.icon" :title="lookupEmpty.title">
          <el-button v-if="lookupState === 'failed'" @click="locate">重试</el-button>
        </AdminEmptyState>
        <section v-else class="audit-diagnostic-content" aria-labelledby="audit-lookup-result-title">
          <div class="audit-heading">
            <h2 id="audit-lookup-result-title">定位结果</h2>
            <span v-if="matchedCode" class="text-body-sm text-ink-caption">错误短码 {{ matchedCode }}</span>
          </div>
          <div class="audit-trace-card">
            <div>
              <p class="text-caption text-ink-caption">追踪编号</p>
              <code>{{ found.traceId }}</code>
            </div>
            <el-button size="small" @click="copyTrace(found.traceId, 'lookup')">
              <Icon icon="ph:copy" aria-hidden="true" />复制追踪编号
            </el-button>
          </div>
          <p v-if="lookupCopy" role="status" class="text-body-sm text-ink-secondary">{{ lookupCopy }}</p>

          <div v-if="events.length" class="audit-diagnostic-section">
            <h3>故障记录</h3>
            <ul>
              <li v-for="(entry, index) in events" :key="index">
                <div>
                  <strong>{{ errorTitle(entry) }}</strong>
                  <small>{{ routeTitle(entry) }}</small>
                </div>
                <time :datetime="entry.occurredAt" class="text-ink-caption">{{ formatDate(entry.occurredAt) }}</time>
              </li>
            </ul>
          </div>
          <div v-if="found.auditRows.length" class="audit-diagnostic-section">
            <h3>关联操作</h3>
            <ul>
              <li v-for="row in found.auditRows" :key="row.id">
                <div>
                  <strong>{{ actionTitle(row.action) }}</strong>
                  <small>{{ actorTitle(row) }} · {{ formatDate(row.occurredAt) }}</small>
                </div>
                <el-tag round :type="resultTone(row.result)">{{ resultTitle(row.result) }}</el-tag>
                <el-button
                  size="small"
                  :aria-label="'查看详情：' + actionTitle(row.action) + '，' + formatDate(row.occurredAt)"
                  @click="openDetail(row, $event.currentTarget)"
                >
                  查看详情
                </el-button>
              </li>
            </ul>
          </div>
          <p
            v-if="found.logStatus === 'NOT_CONFIGURED' || found.traceStatus === 'NOT_CONFIGURED'"
            class="text-caption text-ink-caption"
          >
            仅显示本系统诊断记录。
          </p>
        </section>
      </div>
    </section>

    <el-drawer
      v-model="drawer"
      title="操作记录详情"
      size="min(100%, 40rem)"
      append-to-body
      destroy-on-close
      @closed="closeDetail"
    >
      <template #header="{ titleId, titleClass }">
        <h2 :id="titleId" :class="[titleClass, 'audit-drawer-title']">操作记录详情</h2>
      </template>
      <p v-if="detailLoading" role="status" class="text-body text-ink-secondary">正在读取操作详情…</p>
      <AdminEmptyState v-else-if="detailError" icon="ph:warning-circle" :title="detailError">
        <el-button v-if="selected" @click="openDetail(selected)">重试</el-button>
      </AdminEmptyState>
      <div v-else-if="detail" class="audit-detail">
        <section class="audit-detail-summary" aria-labelledby="audit-summary-heading">
          <div class="audit-heading">
            <h2 id="audit-summary-heading">{{ actionTitle(detail.action) }}</h2>
            <el-tag round :type="resultTone(detail.result)">{{ resultTitle(detail.result) }}</el-tag>
          </div>
          <dl>
            <div>
              <dt>发生时间</dt>
              <dd>
                <time :datetime="detail.occurredAt">{{ formatDate(detail.occurredAt) }}</time>
              </dd>
            </div>
            <div>
              <dt>操作者</dt>
              <dd>{{ actorTitle(detail) }}</dd>
            </div>
            <div>
              <dt>关联资源</dt>
              <dd>
                {{ resourceTitle(detail.resourceType) }}<span v-if="detail.resourceId"> #{{ detail.resourceId }}</span>
              </dd>
            </div>
            <div v-if="detail.roleSnapshot?.length">
              <dt>操作时角色</dt>
              <dd>{{ detail.roleSnapshot.map(roleTitle).join('、') }}</dd>
            </div>
          </dl>
        </section>

        <section v-if="detail.reasonCode" class="audit-detail-section" aria-labelledby="audit-reason-heading">
          <h3 id="audit-reason-heading">未成功原因</h3>
          <p>{{ reasonTitle(detail.reasonCode) }}</p>
        </section>

        <section v-if="changes.length" class="audit-detail-section" aria-labelledby="audit-change-heading">
          <h3 id="audit-change-heading">
            {{ showBefore && showAfter ? '变更对照' : showAfter ? '变更后' : '变更前' }}
          </h3>
          <div class="audit-change-table">
            <table aria-labelledby="audit-change-heading">
              <thead>
                <tr>
                  <th scope="col">字段</th>
                  <th v-if="showBefore" scope="col">变更前</th>
                  <th v-if="showAfter" scope="col">变更后</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="entry in changes" :key="entry.field">
                  <th scope="row">{{ entry.label }}</th>
                  <td v-if="showBefore">{{ entry.before }}</td>
                  <td v-if="showAfter" :class="{ 'font-semibold text-link': showBefore && entry.changed }">
                    {{ entry.after }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
        <details
          v-if="
            detail.traceId ||
            detail.reasonCode ||
            actionCode(detail.action) ||
            resourceCode(detail.resourceType) ||
            (detail.actorDisplayName && detail.actorId)
          "
          class="audit-technical"
        >
          <summary>追溯信息</summary>
          <dl>
            <div v-if="detail.actorDisplayName && detail.actorId">
              <dt>用户编号</dt>
              <dd>{{ detail.actorId }}</dd>
            </div>
            <div v-if="actionCode(detail.action)">
              <dt>操作代码</dt>
              <dd>
                <code>{{ actionCode(detail.action) }}</code>
              </dd>
            </div>
            <div v-if="resourceCode(detail.resourceType)">
              <dt>资源代码</dt>
              <dd>
                <code>{{ resourceCode(detail.resourceType) }}</code>
              </dd>
            </div>
            <div v-if="detail.reasonCode">
              <dt>原因代码</dt>
              <dd>
                <code>{{ detail.reasonCode }}</code>
              </dd>
            </div>
          </dl>
          <div v-if="detail.traceId" class="audit-trace-card">
            <div>
              <p class="text-body text-ink-secondary">追踪编号</p>
              <code>{{ detail.traceId }}</code>
            </div>
            <el-button size="small" @click="copyTrace(detail.traceId, 'detail')">
              <Icon icon="ph:copy" aria-hidden="true" />复制编号
            </el-button>
          </div>
          <p v-if="detailCopy" role="status" class="text-body-sm text-ink-secondary">{{ detailCopy }}</p>
        </details>
      </div>
    </el-drawer>
  </AdminDirectoryLayout>
</template>
<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>

<style scoped>
.audit-segments button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}

.audit-filters,
.audit-extra,
.audit-filter-summary,
.audit-lookup-controls,
.audit-heading,
.audit-trace-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
}

.audit-filters {
  gap: var(--bx-space-2);
  margin-top: var(--bx-space-4);
}
.audit-actor {
  flex: 1 1 12rem;
  max-width: 17rem;
}
.audit-range {
  width: 10rem;
}
.audit-action {
  width: 10.5rem;
}
.audit-result {
  width: 8rem;
}
.audit-buttons {
  display: inline-flex;
  flex-wrap: wrap;
  gap: var(--bx-space-2);
}
.audit-buttons :deep(.el-button + .el-button),
.audit-lookup-controls :deep(.el-button + .el-button) {
  margin-inline-start: 0;
}
.audit-buttons :deep(.el-button > span),
.audit-lookup-controls :deep(.el-button > span),
.audit-trace-card :deep(.el-button > span) {
  gap: var(--bx-space-1);
}
.audit-extra {
  align-items: end;
  gap: var(--bx-space-3);
  padding: var(--bx-space-3);
  margin-top: var(--bx-space-3);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
  border: 1px solid var(--bx-border-divider);
}
.audit-extra > div {
  min-width: 0;
  flex: 1 1 10rem;
  max-width: 15rem;
}
.audit-extra .audit-trace-filter {
  flex-basis: 16rem;
  max-width: 21rem;
}
.audit-extra label,
.audit-extra :where(span.block),
.audit-lookup-form label {
  display: block;
  margin-bottom: var(--bx-space-1);
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-13);
  font-weight: var(--bx-font-medium);
}
.audit-extra .audit-date-controls {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bx-space-3);
  max-width: none;
  flex-basis: 26rem;
}
.audit-date-controls > div {
  flex: 1 1 12rem;
  min-width: 0;
  max-width: 14rem;
}
.audit-date-controls :deep(.el-date-editor) {
  width: 100%;
}
.audit-filter-summary {
  gap: var(--bx-space-1) var(--bx-space-3);
  margin-block: var(--bx-space-1) var(--bx-space-2);
  color: var(--bx-text-caption);
  font-size: var(--bx-text-12);
}
.audit-filter-summary p:first-child {
  margin-inline-end: auto;
}
.audit-table {
  min-width: 39rem;
  font-size: var(--bx-text-14);
}
.audit-table :is(th, td):first-child {
  padding-inline-start: var(--bx-space-4);
}
.audit-table :is(th, td):nth-last-child(2) {
  white-space: nowrap;
}
.audit-table tbody tr {
  cursor: pointer;
}
.audit-table tbody tr:has(button:focus-visible) {
  background: var(--bx-color-row-selected);
}
.audit-table .row-tools button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.audit-surface {
  display: grid;
  min-height: 13rem;
  padding: var(--bx-space-4);
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-table);
  background: var(--bx-color-surface);
  box-shadow: var(--bx-shadow-sm);
}
.audit-diagnostic-mode :deep(.directory-count) {
  display: none;
}
.audit-diagnostics {
  width: 100%;
  margin-top: var(--bx-space-4);
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-table);
  background: var(--bx-color-surface);
  box-shadow: var(--bx-shadow-sm);
}
.audit-lookup-form,
.audit-lookup-result {
  padding: var(--bx-space-5);
}
.audit-lookup-result {
  border-top: 1px solid var(--bx-border-divider);
}
.audit-lookup-controls {
  gap: var(--bx-space-2);
  margin-bottom: var(--bx-space-2);
}
.audit-lookup-controls :deep(.el-input) {
  flex: 1 1 13rem;
  max-width: 30rem;
}
.audit-lookup-controls :deep(.el-button) {
  height: var(--bx-space-10);
  padding-inline: var(--bx-space-4);
}

.audit-diagnostic-content,
.audit-detail,
.audit-detail-section {
  display: grid;
  min-width: 0;
  gap: var(--bx-space-3);
  font-size: var(--bx-text-14);
}
.audit-drawer-title {
  color: var(--bx-text-primary);
  font-size: var(--bx-text-20);
  font-weight: var(--bx-font-semibold);
  line-height: var(--bx-leading-normal);
}
.audit-detail {
  gap: var(--bx-space-4);
  color: var(--bx-text-primary);
  font-size: var(--bx-text-14);
  line-height: var(--bx-leading-normal);
}
.audit-detail .audit-heading h2 {
  font-size: var(--bx-text-20);
}
.audit-detail .audit-heading :deep(.el-tag) {
  font-size: var(--bx-text-14);
}
.audit-detail-section h3,
.audit-technical summary {
  font-size: var(--bx-text-16);
  line-height: var(--bx-leading-normal);
}
.audit-heading {
  gap: var(--bx-space-2);
  justify-content: space-between;
}
.audit-heading h2,
.audit-diagnostic-section h3,
.audit-detail-section h3 {
  color: var(--bx-text-primary);
  font-weight: var(--bx-font-semibold);
}
.audit-heading h2 {
  font-size: var(--bx-text-18);
}
.audit-diagnostic-section ul {
  padding-inline: var(--bx-space-3);
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-control);
  margin-top: var(--bx-space-2);
}
.audit-diagnostic-section li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-2);
  padding-block: var(--bx-space-3);
}
.audit-diagnostic-section li + li {
  border-top: 1px solid var(--bx-border-divider);
}
.audit-diagnostic-section li > div:first-child {
  margin-inline-end: auto;
}
.audit-detail-summary,
.audit-trace-card {
  padding: var(--bx-space-3);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-th-bg);
  border: 1px solid var(--bx-border-divider);
}
.audit-detail-summary dl,
.audit-technical dl {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  align-items: start;
  gap: var(--bx-space-3) var(--bx-space-5);
  margin-top: var(--bx-space-4);
}
.audit-detail-summary dl > div,
.audit-technical dl > div {
  display: contents;
}
.audit-detail-summary dd {
  font-size: var(--bx-text-16);
  line-height: var(--bx-leading-normal);
}
.audit-detail-summary dt,
.audit-technical dt {
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-14);
  line-height: var(--bx-leading-normal);
}
.audit-detail-summary dd,
.audit-technical dd {
  overflow-wrap: anywhere;
}
.audit-detail-section {
  border-top: 1px solid var(--bx-border-divider);
  padding-top: var(--bx-space-3);
}
.audit-technical {
  min-width: 0;
  border-top: 1px solid var(--bx-border-divider);
  padding-top: var(--bx-space-3);
}
.audit-technical summary {
  cursor: pointer;
  font-weight: var(--bx-font-semibold);
  color: var(--bx-text-primary);
}
.audit-technical .audit-trace-card {
  margin-top: var(--bx-space-3);
}
.audit-trace-card {
  justify-content: space-between;
  gap: var(--bx-space-2) var(--bx-space-4);
}
.audit-trace-card > div {
  min-width: 0;
}
.audit-trace-card code {
  overflow-wrap: anywhere;
  user-select: text;
}
.audit-change-table {
  overflow: auto;
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-control);
}
.audit-change-table tbody th {
  background: var(--bx-color-surface);
  border-top: 1px solid var(--bx-border-divider);
}
.audit-change-table :is(th, td) {
  height: var(--bx-size-control);
  font-size: var(--bx-text-14);
  line-height: var(--bx-leading-normal);
}

@media (width < 768px) {
  .audit-filters .audit-actor {
    order: -1;
    flex-basis: 100%;
    max-width: none;
  }
  .audit-filters :is(.audit-range, .audit-action, .audit-result) {
    flex: 1 1 7rem;
    width: auto;
  }
  .audit-extra > div:not(.audit-date-controls),
  .audit-date-controls > div {
    max-width: none;
  }
  .audit-segments button {
    min-height: var(--bx-size-touch);
  }
}

@media (width < 359px) {
  :global(.audit-date-popper .el-date-picker) {
    width: calc(100vw - var(--bx-space-4));
  }
  :global(.audit-date-popper .el-picker-panel__content) {
    width: auto;
    margin-inline: var(--bx-space-2);
  }
}
</style>
