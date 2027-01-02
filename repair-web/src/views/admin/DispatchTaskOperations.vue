<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import shield from '@iconify-icons/ph/shield-check'
import plus from '@iconify-icons/ph/plus'
import UserAvatar from '@/components/UserAvatar.vue'
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { candidateLabel, loadColor, loadConfirmation, overloadWarning, type DispatchLoad } from '@/utils/dispatchLoad'
import type { ApiError } from '@/api/http'
import {
  approvalTarget,
  approvals,
  decideRequest,
  reassignments,
  reassignTarget,
  reassignTicket,
  type TaskAssignment,
  type RequestType,
} from '@/api/taskOperations'
import { labels } from '@/api/progress'

const props = defineProps<{
  mode: 'approval' | 'reassign'
  wide: boolean
  ticket?: string
  exactRequest?: string
  resolvePending?: boolean
  noticeKey?: number
}>()
const emit = defineEmits<{
  clearTarget: []
  approval: []
  opened: [ticket: string, request?: string]
  changed: []
  saving: [boolean]
}>()
const selected = ref('')
const page = ref(1)
const type = ref<'' | RequestType>('')
const options = [
  { value: '', label: '全部申请' },
  { value: 'TRANSFER', label: '转派' },
  { value: 'COLLABORATE', label: '协办' },
] satisfies { value: '' | RequestType; label: string }[]
const rows = ref<{ id: string; title: string; summary: string }[]>([])
const total = ref(0)
const lastPage = ref(1)
const loading = ref(false)
const listError = ref('')
const loadingDetail = ref(false)
const detailError = ref('')
const detail = ref<TaskAssignment>()
const candidate = ref('')
const reason = ref('')
type Action = 'approve' | 'reject' | 'reassign'
type ConfirmIntent = {
  action: Action
  scope: string
  ticketId: string
  ticketNo: string
  requestId?: string
  version: number
  targetId?: string
  targetName?: string
  confirmedLoad?: DispatchLoad
  collaboration: boolean
  hasPending: boolean
}
const intent = ref<ConfirmIntent>()
const dialog = computed(() => intent.value?.action)
function scopeKey() {
  return JSON.stringify([props.mode, props.ticket, props.exactRequest, props.noticeKey])
}
function closeDialog() {
  intent.value = undefined
  reason.value = ''
  writeError.value = ''
}
function sameTarget(value: ConfirmIntent) {
  const current = detail.value
  return Boolean(
    current &&
    value.scope === scopeKey() &&
    current.ticket.id === value.ticketId &&
    current.ticket.version === value.version &&
    (value.action === 'reassign'
      ? candidate.value === value.targetId
      : current.request?.id === value.requestId && current.request?.targetId === value.targetId),
  )
}
const writeError = ref('')
const saving = ref(false)
const detailHeading = ref<HTMLElement>()
const listHeading = ref<HTMLElement>()
const list = ref<HTMLElement>()
let listRequest: AbortController | undefined
let detailRequest: AbortController | undefined
const approval = computed(() => props.mode === 'approval')
const topic = computed(() => (approval.value ? '调度审批' : '工单改派'))
const narrowDetail = computed(() => !props.wide && Boolean(selected.value || props.ticket))
const pendingRequest = computed(() =>
  detail.value?.request?.status === 'PENDING_APPROVAL' ? detail.value.request : null,
)
const transfer = computed(() => detail.value?.request?.type === 'TRANSFER')
const people = computed(() => {
  const item = detail.value
  if (!item?.request) return []
  const { ticket, request, currentWorker, requestedWorker } = item
  return [
    {
      id: ticket.workerId,
      name: currentWorker?.name || ticket.workerName || '维修工',
      role: '当前负责人',
      worker: currentWorker,
    },
    {
      id: request.targetId,
      name: requestedWorker?.name || request.targetName || '维修工',
      role: request.status !== 'PENDING_APPROVAL' ? '申请目标' : transfer.value ? '拟接手' : '拟协办',
      worker: requestedWorker,
    },
  ]
})
const target = computed(() => detail.value?.candidates.find((person) => person.id === pendingRequest.value?.targetId))
const unavailableReason = computed(() => {
  const worker = detail.value?.requestedWorker
  if (worker && !worker.onDuty) return '目标维修工已离岗，暂不能通过。'
  if (worker && !worker.skillMatch) return '目标维修工技能不匹配，暂不能通过。'
  return '目标维修工已不满足当前办理条件，不能通过。'
})
const canReview = computed(() =>
  Boolean(
    pendingRequest.value &&
    detail.value &&
    pendingRequest.value.ticketVersion === detail.value.ticket.version &&
    pendingRequest.value.requesterId === detail.value.ticket.workerId &&
    ['ASSIGNED', 'PROCESSING'].includes(detail.value.ticket.status),
  ),
)
const available = computed(() =>
  (detail.value?.candidates ?? []).map((person) => ({
    value: person.id,
    label: candidateLabel(person),
  })),
)

async function loadList() {
  listRequest?.abort()
  const request = new AbortController()
  listRequest = request
  listError.value = ''
  loading.value = true
  try {
    const result = approval.value
      ? await approvals(page.value, type.value || undefined, request.signal)
      : await reassignments(page.value, request.signal)
    if (request.signal.aborted) return
    total.value = result.total
    lastPage.value = Math.max(1, Math.ceil(result.total / result.size))
    if (page.value > lastPage.value) {
      page.value = lastPage.value
      return
    }
    rows.value = result.items.map((item) => ({
      id: item.id,
      title: item.title || '未命名工单',
      summary:
        'requesterId' in item
          ? item.ticketNo + ' · ' + (item.type === 'TRANSFER' ? '转派' : '协办')
          : item.ticketNo + ' · ' + (item.workerName || '维修工'),
    }))
  } catch (e) {
    if (!request.signal.aborted) {
      rows.value = []
      listError.value = (e as Error).message
    }
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

async function readTarget(id: string, navigate = false) {
  closeDialog()
  detailRequest?.abort()
  const request = new AbortController()
  detailRequest = request
  selected.value = id
  detail.value = undefined
  candidate.value = ''
  detailError.value = ''
  loadingDetail.value = !!id
  if (!id) return
  try {
    let result: TaskAssignment
    if (navigate && props.ticket) {
      if (props.exactRequest) {
        result = await approvalTarget(props.exactRequest, request.signal)
        if (result.request?.id !== props.exactRequest) throw new Error('找不到所选调度申请')
      } else {
        result = await reassignTarget(props.ticket, request.signal)
        if (props.resolvePending && result.request?.status === 'PENDING_APPROVAL') {
          if (!approval.value) {
            if (!request.signal.aborted) emit('approval')
            return
          }
          result = await approvalTarget(result.request.id, request.signal)
        }
      }
      if (result.ticket.id !== props.ticket) throw new Error('找不到所选工单')
      if (approval.value && result.request?.status !== 'PENDING_APPROVAL')
        throw new Error('原申请已处理或不再有效，请返回列表')
    } else {
      result = approval.value ? await approvalTarget(id, request.signal) : await reassignTarget(id, request.signal)
      if (approval.value ? result.request?.id !== id : result.ticket.id !== id) throw new Error('找不到所选工单')
    }
    if (request.signal.aborted) return
    selected.value = approval.value ? result.request?.id || id : result.ticket.id
    detail.value = result
    if (navigate) emit('opened', result.ticket.id, result.request?.id)
  } catch (e) {
    if (!request.signal.aborted) detailError.value = (e as Error).message
  } finally {
    if (!request.signal.aborted) {
      loadingDetail.value = false
      if (narrowDetail.value) void nextTick(() => detailHeading.value?.focus())
    }
  }
}

function choose(id: string) {
  if (saving.value) return
  if (props.ticket) emit('clearTarget')
  void readTarget(id)
}
function back() {
  closeDialog()
  const previous = selected.value
  selected.value = ''
  detail.value = undefined
  detailError.value = ''
  detailRequest?.abort()
  if (props.ticket) emit('clearTarget')
  void nextTick(() => {
    const row = [...(list.value?.querySelectorAll<HTMLButtonElement>('[data-operation-row]') ?? [])].find(
      (item) => item.dataset.operationRow === previous,
    )
    ;(row || listHeading.value)?.focus()
  })
}
function retryDetail() {
  void readTarget(props.ticket || selected.value, Boolean(props.ticket))
}

function openDialog(action: Action) {
  const current = detail.value
  if (saving.value || !current) return
  if (action === 'reassign' ? !candidate.value : !canReview.value || (action === 'approve' && !target.value)) return
  closeDialog()
  const person =
    action === 'reassign'
      ? current.candidates.find((item) => item.id === candidate.value)
      : current.candidates.find((item) => item.id === current.request?.targetId)
  intent.value = {
    action,
    scope: scopeKey(),
    ticketId: current.ticket.id,
    ticketNo: current.ticket.ticketNo,
    requestId: current.request?.id,
    version: current.ticket.version,
    targetId: action === 'reassign' ? candidate.value : current.request?.targetId,
    targetName: person?.name || current.request?.targetName || undefined,
    confirmedLoad:
      action === 'reassign' || (action === 'approve' && transfer.value) ? loadConfirmation(person) : undefined,
    collaboration: current.request?.type === 'COLLABORATE',
    hasPending: Boolean(pendingRequest.value),
  }
}
async function submit() {
  const confirmed = intent.value
  if (!confirmed || saving.value || (confirmed.action !== 'approve' && !reason.value.trim())) return
  if (!sameTarget(confirmed)) {
    closeDialog()
    ElMessage.warning('办理目标已变化，请重新确认')
    return
  }
  const submittedReason = reason.value.trim()
  saving.value = true
  emit('saving', true)
  writeError.value = ''
  try {
    if (confirmed.action === 'reassign') {
      if (!confirmed.targetId) return
      await reassignTicket(
        confirmed.ticketId,
        confirmed.version,
        confirmed.targetId,
        submittedReason,
        confirmed.confirmedLoad,
      )
    } else {
      if (!confirmed.requestId) return
      await decideRequest(
        confirmed.requestId,
        confirmed.version,
        confirmed.action === 'approve',
        submittedReason || undefined,
        confirmed.confirmedLoad,
      )
    }
    ElMessage.success(confirmed.action === 'reassign' ? '工单已改派' : '申请已处理')
    emit('changed')
    if (sameTarget(confirmed)) {
      closeDialog()
      back()
    }
    void loadList()
  } catch (e) {
    if (!sameTarget(confirmed)) return
    writeError.value = (e as Error).message
    if ((e as ApiError).code === 40901) {
      ElMessage.warning(writeError.value)
      closeDialog()
      // 冲突仅重读原确认的请求/工单，不重新猜选当前路由的其它记录。
      void readTarget(confirmed.action === 'reassign' ? confirmed.ticketId : confirmed.requestId || '')
      void loadList()
    }
  } finally {
    saving.value = false
    emit('saving', false)
  }
}
watch(candidate, () => {
  if (intent.value && !saving.value) closeDialog()
})
watch(type, () => {
  if (page.value > 1) page.value = 1
  else void loadList()
})
watch(page, loadList)
watch(
  () => [props.mode, props.ticket, props.exactRequest, props.noticeKey] as const,
  ([mode, ticket], previous) => {
    closeDialog()
    if (mode !== previous?.[0]) {
      if (page.value !== 1) page.value = 1
      else void loadList()
    }
    if (ticket) void readTarget(ticket, true)
    else if (!previous || mode !== previous[0]) back()
  },
  { immediate: true },
)
onBeforeUnmount(() => {
  emit('saving', false)
  listRequest?.abort()
  detailRequest?.abort()
})
</script>

<template>
  <div
    class="grid min-w-0 items-start gap-4"
    :class="approval ? 'lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]' : 'lg:grid-cols-[minmax(0,1.12fr)_minmax(0,1fr)]'"
  >
    <section v-show="!narrowDetail" class="min-w-0 overflow-hidden rounded-table border border-line bg-surface">
      <header class="flex flex-wrap items-center justify-between gap-3 border-b border-line p-4">
        <h2 ref="listHeading" tabindex="-1" class="text-title font-semibold">{{ topic }}</h2>
        <DirectorySelect v-if="approval" v-model="type" label="申请类型" :options="options" :disabled="saving" />
      </header>
      <AppSkeleton v-if="loading" variant="list" :rows="4" label="正在读取…" />
      <AdminEmptyState v-else-if="listError" error icon="ph:cloud-slash" :title="listError" class="p-4">
        <el-button round @click="loadList">重试</el-button>
      </AdminEmptyState>
      <AdminEmptyState
        v-else-if="!rows.length"
        class="p-4"
        icon="ph:clipboard-text"
        :title="approval ? '暂无待审批申请' : '暂无可改派工单'"
      />
      <ul v-else ref="list" class="divide-y divide-line" :aria-label="topic">
        <li v-for="row in rows" :key="row.id">
          <button
            :data-operation-row="row.id"
            type="button"
            class="flex min-h-touch w-full items-center justify-between gap-3 border-s-4 p-4 text-left focus-visible:shadow-focus"
            :class="row.id === selected ? 'border-primary bg-row-selected' : 'border-transparent hover:bg-row-hover'"
            :aria-current="row.id === selected ? 'true' : undefined"
            :disabled="saving"
            @click="choose(row.id)"
          >
            <span class="min-w-0 break-words"
              ><strong class="block text-title-sm font-semibold">{{ row.title }}</strong
              ><small class="mt-1 block text-body text-ink-caption">{{ row.summary }}</small></span
            >
            <Icon icon="ph:caret-right" class="shrink-0" aria-hidden="true" />
          </button>
        </li>
      </ul>
      <footer
        v-if="total"
        class="flex flex-wrap items-center justify-between gap-2 border-t border-line p-4 text-body-sm text-ink-caption"
      >
        <span>共 {{ total }} 条</span>
        <span v-if="lastPage > 1" class="flex items-center gap-2">
          <el-button :disabled="saving || page === 1 || loading" @click="page--">上一页</el-button>
          {{ page }} / {{ lastPage }}
          <el-button :disabled="saving || page >= lastPage || loading" @click="page++">下一页</el-button>
        </span>
      </footer>
    </section>
    <section v-if="wide || narrowDetail" class="min-w-0 rounded-table border border-line bg-surface">
      <header class="p-4" :class="approval ? 'space-y-1 pb-0' : 'space-y-2 border-b border-line'">
        <el-button v-if="narrowDetail" text :disabled="saving" @click="back"
          ><Icon icon="ph:arrow-left" aria-hidden="true" />返回{{ topic }}</el-button
        >
        <h2
          ref="detailHeading"
          tabindex="-1"
          class="flex flex-wrap items-center gap-x-3 gap-y-1 break-words text-title font-semibold"
        >
          {{ detail?.ticket.title || topic + '详情' }}
          <span
            v-if="approval && detail?.request"
            class="inline-block rounded-pill bg-primary-subtle px-3 py-1 text-caption text-link"
            >{{ transfer ? '转派' : '协办' }}申请</span
          >
        </h2>
        <p v-if="detail" class="break-words text-body-sm text-ink-caption">
          {{ detail.ticket.ticketNo }} · {{ detail.ticket.building }} · {{ detail.ticket.categoryName }}
          <span v-if="approval"> · {{ labels[detail.ticket.status] || detail.ticket.status }}</span>
        </p>
      </header>
      <AppSkeleton v-if="loadingDetail" variant="detail" :rows="4" label="正在读取办理资料…" class="p-4" />
      <AdminEmptyState v-else-if="detailError" error icon="ph:cloud-slash" :title="detailError" class="p-4">
        <el-button round @click="retryDetail">重试</el-button>
      </AdminEmptyState>
      <div v-else-if="detail" class="space-y-3 p-4">
        <p v-if="!approval || !detail.request" class="text-body-sm text-ink-secondary">
          当前负责人：{{ detail.ticket.workerName || '维修工' }} ·
          {{ labels[detail.ticket.status] || detail.ticket.status }}
        </p>
        <template v-if="approval && detail.request">
          <div
            class="relative grid grid-cols-2 rounded-table border border-line bg-gradient-to-r from-primary-subtle via-surface to-success-bg py-4"
            role="group"
            aria-label="人员资格对照"
          >
            <div
              class="pointer-events-none absolute left-1/4 top-4 flex h-16 w-1/2 items-center justify-center md:h-20"
              aria-hidden="true"
            >
              <svg viewBox="0 0 400 20" preserveAspectRatio="none" class="absolute h-4 w-full text-primary">
                <path
                  class="relation-wave"
                  d="M0 10 q50 -10 100 0 t100 0 100 0 100 0"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.6"
                  stroke-dasharray="5 6"
                  stroke-linecap="round"
                  vector-effect="non-scaling-stroke"
                />
              </svg>
              <span
                class="relative grid size-8 place-items-center rounded-full border border-line bg-surface text-title text-primary md:size-10"
              >
                <Icon :icon="transfer ? 'ph:arrow-right' : plus" />
              </span>
            </div>
            <div
              v-for="(person, index) in people"
              :key="index"
              class="relative flex min-w-0 flex-col items-center px-1 text-center"
            >
              <div class="relative flex">
                <UserAvatar :identity="person.id" :name="person.name" large />
                <span
                  v-if="person.worker?.onDuty"
                  aria-hidden="true"
                  class="absolute right-0 top-1 size-3 rounded-full border-2 border-surface bg-success"
                />
              </div>
              <span
                class="relative -mt-2 inline-flex items-center gap-1 rounded-pill px-3 py-1 text-caption font-semibold"
                :class="index ? 'bg-success-fg text-surface' : 'bg-primary text-primary-on'"
                ><Icon :icon="index ? 'ph:user-plus' : shield" aria-hidden="true" />{{ person.role }}</span
              >
              <strong class="mt-2 max-w-full break-all text-title-sm">{{ person.name }}</strong>
              <div
                v-if="person.worker"
                class="mt-2 flex flex-wrap items-center justify-center gap-x-3 gap-y-1 text-caption text-ink-secondary"
              >
                <span :class="person.worker.onDuty ? 'text-success-fg' : 'text-danger-fg'">{{
                  person.worker.onDuty ? '在岗' : '离岗'
                }}</span>
                <span class="inline-flex items-center gap-1"
                  ><Icon
                    :icon="person.worker.skillMatch ? 'ph:check-circle' : 'ph:x-circle'"
                    :class="person.worker.skillMatch ? 'text-success' : 'text-danger'"
                    aria-hidden="true"
                  />{{ person.worker.skillMatch ? '技能匹配' : '技能不匹配' }}</span
                >
                <span class="inline-flex items-center gap-1 tabular-nums" :class="loadColor(person.worker)">
                  <svg
                    v-if="person.worker.maxLoad > 0"
                    viewBox="0 0 100 1"
                    preserveAspectRatio="none"
                    class="h-2 w-12 rounded-pill bg-soft"
                    aria-hidden="true"
                  >
                    <rect
                      height="1"
                      :width="Math.min(100, (100 * person.worker.load) / person.worker.maxLoad)"
                      fill="currentColor"
                    />
                  </svg>
                  在办 {{ person.worker.load }}/{{ person.worker.maxLoad }}</span
                >
              </div>
              <p v-else class="mt-2 text-caption text-ink-caption">暂无资格信息</p>
            </div>
          </div>
          <p v-if="detail.request.requesterId !== detail.ticket.workerId" class="text-body-sm text-ink-secondary">
            申请人：{{ detail.request.requesterName || '维修工' }}
          </p>
          <div class="flex items-start gap-3 rounded-control bg-surface-sunken px-4 py-3 text-body-sm">
            <strong class="shrink-0 border-r border-line pr-3">申请原因</strong>
            <span class="min-w-0 whitespace-pre-wrap break-words">{{ detail.request.reason }}</span>
          </div>
          <p
            v-if="!target && canReview"
            role="status"
            class="flex items-center gap-2 rounded-control bg-warning-bg px-4 py-3 text-body-sm font-medium text-warning-fg"
          >
            <Icon icon="ph:warning" class="size-5 shrink-0" aria-hidden="true" />{{ unavailableReason }}
          </p>
          <p v-if="!canReview" class="text-body-sm text-ink-caption">
            {{ detail.request.decisionReason || '申请已处理或工单已变化。' }}
          </p>
          <div v-if="canReview" class="flex flex-wrap justify-end gap-3 pt-1">
            <el-button round class="!border-0 !bg-soft !px-5" :disabled="saving" @click="openDialog('reject')"
              >驳回</el-button
            >
            <el-button
              round
              class="!ml-0 !px-5"
              type="primary"
              :disabled="!target || saving"
              @click="openDialog('approve')"
              >通过</el-button
            >
          </div>
        </template>
        <template v-else>
          <p v-if="pendingRequest" class="rounded-control bg-primary-subtle p-3 text-body-sm">
            该工单有待审批申请，直接改派将使原申请失效。
          </p>
          <AdminEmptyState v-if="!available.length" icon="ph:users" title="暂无合规候选维修工" />
          <DirectorySelect v-else v-model="candidate" label="选择新负责人" :options="available" :disabled="saving" />
          <div class="flex justify-end">
            <el-button type="primary" :disabled="!candidate || saving" @click="openDialog('reassign')"
              >确认改派</el-button
            >
          </div>
        </template>
      </div>
      <AdminEmptyState
        v-else
        class="p-4"
        icon="ph:clipboard-text"
        :title="approval ? '请选择调度申请' : '请选择在办工单'"
      />
    </section>
    <el-dialog
      :model-value="Boolean(dialog)"
      :title="dialog === 'approve' ? '通过调度申请' : dialog === 'reject' ? '驳回调度申请' : '确认改派工单'"
      append-to-body
      align-center
      width="min(92vw, 32rem)"
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
      @update:model-value="!$event && !saving && closeDialog()"
    >
      <p v-if="intent" class="mb-3 text-body-sm text-ink-secondary">
        工单 {{ intent.ticketNo }}<span v-if="intent.targetName"> · {{ intent.targetName }}</span>
      </p>
      <p v-if="intent?.confirmedLoad" class="mb-3 text-body-sm text-warning-fg" role="status">
        <template v-if="detail?.currentWorker && detail.currentWorker.load > 0">
          {{ detail.ticket.workerName || '原负责人' }}的在办工单将从 {{ detail.currentWorker.load }} 单减至
          {{ detail.currentWorker.load - 1 }} 单。
        </template>
        {{ intent.targetName }}的{{ overloadWarning(intent.confirmedLoad) }}
      </p>
      <p v-if="dialog === 'approve'" class="text-body-sm">
        {{ intent?.collaboration ? '通过后加入协办，当前负责人不变。' : '通过后更换负责人，并收回原工作组权限。' }}
      </p>
      <template v-else>
        <p v-if="dialog === 'reassign' && intent?.hasPending" class="mb-3 text-body-sm">此操作会使原待审申请失效。</p>
        <el-input
          v-model="reason"
          type="textarea"
          :rows="3"
          maxlength="500"
          show-word-limit
          :disabled="saving"
          aria-label="办理原因"
          placeholder="请填写原因"
        />
      </template>
      <p v-if="writeError" role="alert" class="mt-3 text-body-sm text-danger-fg">{{ writeError }}</p>
      <template #footer>
        <el-button :disabled="saving" @click="closeDialog">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="dialog !== 'approve' && !reason.trim()" @click="submit"
          >确认</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 两端位置固定，仅改变虚线的曲率。 */
@media (prefers-reduced-motion: no-preference) {
  .relation-wave {
    animation: dispatch-wave 4s ease-in-out infinite;
  }
}
@keyframes dispatch-wave {
  0%,
  100% {
    d: path('M0 10 Q50 0 100 10 Q150 20 200 10 Q250 0 300 10 Q350 20 400 10');
  }
  50% {
    d: path('M0 10 Q50 20 100 10 Q150 0 200 10 Q250 20 300 10 Q350 0 400 10');
  }
}
</style>
