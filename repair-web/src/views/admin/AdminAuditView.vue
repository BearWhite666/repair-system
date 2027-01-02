<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { exportAudit, loadAudit, loadAuditDetail } from '@/api/auditDiagnostics'
import type { AuditDetail, AuditFilters, AuditPage, AuditRow } from '@/api/auditDiagnostics'
import type { ApiError } from '@/api/http'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import {
  actionCode,
  actionOptions,
  actionTitle,
  actorTitle,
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
} from '@/diagnostics/auditPresentation'

type Range = 'day' | 'week' | 'month' | 'custom'

const DAY = 86_400_000
const EXPORT_LIMIT = 10_000
const ranges: { value: Range; label: string }[] = [
  { value: 'day', label: '近 24 小时' },
  { value: 'week', label: '近 7 天' },
  { value: 'month', label: '近 30 天' },
  { value: 'custom', label: '自定义时间' },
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
})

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
let opener: HTMLElement | undefined
let searchTimer: ReturnType<typeof setTimeout> | undefined
let listRequest: AbortController | undefined
let detailRequest: AbortController | undefined
let exportRequest: AbortController | undefined

const fingerprint = computed(() => JSON.stringify(form))
const advancedCount = computed(() => [form.resourceType, form.resourceId.trim()].filter(Boolean).length)
const changes = computed(() => projectedFields(detail.value))
const showBefore = computed(() => Object.values(detail.value?.before ?? {}).some((value) => value != null))
const showAfter = computed(() => Object.values(detail.value?.after ?? {}).some((value) => value != null))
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

watch(drawer, (open) => {
  if (!open) detailRequest?.abort()
})
onMounted(search)
onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  listRequest?.abort()
  detailRequest?.abort()
  exportRequest?.abort()
})
</script>
<template>
  <AdminDirectoryLayout
    title="操作审计"
    count-label="条操作记录"
    selection-unit="条"
    :total="rows.total"
    :selected="0"
    :page="rows.page"
    :page-size="size"
    :page-sizes="pageSizes"
    :table-visible="!listError && !formError && (!loading || rows.rows.length > 0)"
    @update:page-size="size = $event"
    @page-size-change="refreshPage(1)"
    @page-change="refreshPage"
  >
    <template #actions>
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

    <template #filters>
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
      <div class="audit-surface">
        <AppSkeleton v-if="loading" variant="table" :rows="4" label="正在查询操作记录…" :columns="6" framed />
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
      <AppSkeleton v-if="detailLoading" variant="detail" :rows="4" label="正在读取操作详情…" />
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
      </div>
    </el-drawer>
  </AdminDirectoryLayout>
</template>
<style scoped src="./directory.css"></style>

<style scoped>
.audit-filters,
.audit-extra,
.audit-filter-summary,
.audit-heading {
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
.audit-buttons :deep(.el-button + .el-button) {
  margin-inline-start: 0;
}
.audit-buttons :deep(.el-button > span) {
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
.audit-extra label,
.audit-extra :where(span.block) {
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
.audit-detail-section h3 {
  font-size: var(--bx-text-16);
  line-height: var(--bx-leading-normal);
}
.audit-heading {
  gap: var(--bx-space-2);
  justify-content: space-between;
}
.audit-heading h2,
.audit-detail-section h3 {
  color: var(--bx-text-primary);
  font-weight: var(--bx-font-semibold);
}
.audit-heading h2 {
  font-size: var(--bx-text-18);
}
.audit-detail-summary {
  padding: var(--bx-space-3);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-th-bg);
  border: 1px solid var(--bx-border-divider);
}
.audit-detail-summary dl {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  align-items: start;
  gap: var(--bx-space-3) var(--bx-space-5);
  margin-top: var(--bx-space-4);
}
.audit-detail-summary dl > div {
  display: contents;
}
.audit-detail-summary dd {
  font-size: var(--bx-text-16);
  line-height: var(--bx-leading-normal);
}
.audit-detail-summary dt {
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-14);
  line-height: var(--bx-leading-normal);
}
.audit-detail-summary dd {
  overflow-wrap: anywhere;
}
.audit-detail-section {
  border-top: 1px solid var(--bx-border-divider);
  padding-top: var(--bx-space-3);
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
