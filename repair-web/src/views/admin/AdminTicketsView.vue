<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import phone from '@iconify-icons/ph/phone'
import cube from '@iconify-icons/ph/cube'
import { Icon } from '@iconify/vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import TicketInformation from '@/components/TicketInformation.vue'
import TicketRepairProgress from '@/components/TicketRepairProgress.vue'
import PrivateTicketImage from '@/components/PrivateTicketImage.vue'
import TicketTimeline from '@/components/TicketTimeline.vue'
import TicketReviewRecord from '@/components/TicketReviewRecord.vue'
import AdminReviewFollowups from './AdminReviewFollowups.vue'
import { useTicketReview } from '@/composables/useTicketReview'
import { formatTime, labels, tagType, titleOf } from '@/api/progress'
import { managementTicket, managementTickets, type DirectoryPage, type ManagementDetail } from '@/api/taskManagement'
import { isTicketId, ticketDirectoryQuery } from '@/router/adminTicketDirectory'
import { useNotificationStore, type NoticeOpenTarget } from '@/stores/notifications'

const route = useRoute()
const router = useRouter()
const notices = useNotificationStore()
const tabs = [
  { value: 'all', label: '全部工单' },
  { value: 'active', label: '进行中' },
  { value: 'history', label: '历史工单' },
  { value: 'exceptions', label: '异常跟踪' },
] as const
type Tab = (typeof tabs)[number]['value']
const sizes = [10, 20, 50].map((value) => ({ value, label: value + ' 条 / 页' }))
const statusOptions = [
  { value: '', label: '全部状态' },
  ...Object.entries(labels).map(([value, label]) => ({ value, label })),
]
const exceptionOptions = [
  { value: 'all', label: '所有异常' },
  { value: 'rework', label: '返工' },
  { value: 'overdue', label: '超时' },
  { value: 'overdue_all', label: '全部超时（含历史）' },
]
const read = (key: string) => (typeof route.query[key] === 'string' ? route.query[key] : '') as string
const activeTab = computed<Tab>(() =>
  read('exception')
    ? 'exceptions'
    : read('bucket') === 'history'
      ? 'history'
      : read('bucket') === 'active'
        ? 'active'
        : 'all',
)
const search = ref('')
const category = ref('')
const status = ref('')
const exception = ref('all')
const page = computed(() => (/^[1-9][0-9]{0,8}$/.test(read('page')) ? Number(read('page')) : 1))
const size = ref(10)
const categoryOptions = ref([{ value: '', label: '全部分类' }])
const results = ref<DirectoryPage['result']>()
const rows = computed(() => results.value?.items ?? [])
const total = computed(() => results.value?.total ?? 0)
const loading = ref(false)
const error = ref('')
const id = computed(() => (isTicketId(route.params.id) ? route.params.id : undefined))
const detail = ref<ManagementDetail>()
const detailLoading = ref(false)
const detailError = ref('')
const followupsOpen = ref(false)
const {
  availability,
  loading: ratingLoading,
  error: ratingError,
  reload: reloadRating,
} = useTicketReview(() =>
  detail.value?.ticket.id === id.value && detail.value?.ticket.status === 'COMPLETED' ? id.value : undefined,
)
const table = ref<HTMLElement>()
function focusDispatchEntry() {
  if (read('focus') === 'dispatch') {
    const target = document.getElementById('task-dispatch-link') || document.getElementById('task-summary-title')
    target?.focus()
  }
}
let returnId = ''
let directoryRequest: AbortController | undefined
let searchTimer: ReturnType<typeof setTimeout> | undefined
let detailRequest: AbortController | undefined
let detailNotice: NoticeOpenTarget | undefined

const slaReasons: Record<string, string> = {
  STATE_NOT_REASSIGNABLE: '工单状态不符合自动改派条件',
  POLICY_DISABLED: '当时未启用自动改派',
  BEFORE_POLICY_EFFECTIVE: '工单在策略生效前已经到期',
  POLICY_CHANGED: '策略已变更',
  TICKET_CHANGED: '工单状态或负责人已变更',
  COORDINATION_ACTIVE: '工单有险情或调度事项待协调',
  ASSIGNMENT_UNKNOWN: '无法核实当前负责人的派单时间',
  ASSIGNED_AFTER_DEADLINE: '当前负责人在到期时或到期后接手',
}
const slaOutcome = computed(() => {
  const item = detail.value?.slaEscalation
  if (!item) return ''
  if (item.decision === 'PENDING') return '待判断是否可自动改派'
  if (item.decision === 'REASSIGNED') return '系统已自动改派'
  if (item.decision === 'NO_CANDIDATE') return '没有合适人选，保留原负责人，请管理员协调'
  const reason = item.reasonCode && Object.hasOwn(slaReasons, item.reasonCode) ? slaReasons[item.reasonCode] : ''
  return reason ? '未自动改派：' + reason : '未自动改派'
})

const directoryQuery = computed(() => ticketDirectoryQuery(route.query))
const listKey = computed(() => JSON.stringify(directoryQuery.value))
const latestCompletion = computed(
  () =>
    [...(detail.value?.timeline ?? [])]
      .reverse()
      .filter((event) => event.action === 'REPAIR_COMPLETED')
      .sort((a, b) => (Date.parse(b.createdAt) || 0) - (Date.parse(a.createdAt) || 0))[0],
)
const currentCompletion = computed(() => ['PENDING_CONFIRM', 'COMPLETED'].includes(detail.value?.ticket.status ?? ''))
const showProgress = computed(() =>
  ['ASSIGNED', 'PROCESSING', 'IN_PROGRESS', 'PENDING_CONFIRM'].includes(detail.value?.ticket.status ?? ''),
)
const hasCompletionEvidence = computed(() => {
  const event = latestCompletion.value
  return Boolean(event?.repairEvidence?.note || event?.repairEvidence?.photographs.length || event?.materials?.length)
})

async function replaceQuery(changes: Record<string, string | undefined>) {
  const previous = listKey.value
  await router.replace({ name: 'admin-tickets', query: { ...directoryQuery.value, ...changes } })
  // 恢复到相同的 URL 不触发监听；若防抖开始时已中断旧请求则补载。
  if (route.name === 'admin-tickets' && !searchTimer && previous === listKey.value && directoryRequest?.signal.aborted)
    void loadDirectory()
}

function stopScheduledSearch() {
  clearTimeout(searchTimer)
  searchTimer = undefined
}

function chooseTab(tab: Tab) {
  stopScheduledSearch()
  void replaceQuery({
    keyword: search.value.trim() || undefined,
    page: undefined,
    bucket: tab === 'active' || tab === 'history' ? tab : undefined,
    exception: tab === 'exceptions' ? 'all' : undefined,
    // 离开状态分组后不保留曾经点击的状态，避免历史与进行中互相抵消。
    status: undefined,
    metric: undefined,
  })
}

function applyFilters() {
  stopScheduledSearch()
  void replaceQuery({
    page: undefined,
    keyword: search.value.trim() || undefined,
    categoryId: category.value || undefined,
    categoryName: undefined,
    metric: undefined,
    status: status.value || undefined,
    exception: activeTab.value === 'exceptions' ? exception.value : undefined,
  })
}

// 沿用目录页的 300 毫秒防抖；Element Plus 不会在输入法合成中触发 input。
function scheduleSearch() {
  clearTimeout(searchTimer)
  directoryRequest?.abort()
  searchTimer = setTimeout(() => void applyFilters(), 300)
}

function paginate(changes: Record<string, string | undefined>) {
  if (search.value.trim() !== read('keyword') || searchTimer) {
    stopScheduledSearch()
    void replaceQuery({
      ...changes,
      keyword: search.value.trim() || undefined,
      page: undefined,
    })
    return
  }
  void replaceQuery(changes)
}

function clearFilters() {
  stopScheduledSearch()
  void router.replace({ name: 'admin-tickets' })
}

async function loadDirectory() {
  const legacyMetric = read('metric')
  if (legacyMetric) {
    const legacyStatuses: Record<string, string> = {
      pending: 'NEEDS_DISPATCH',
      processing: 'PROCESSING',
      confirming: 'PENDING_CONFIRM',
    }
    const legacyStatus = legacyStatuses[legacyMetric]
    if (legacyStatus || legacyMetric === 'overdue') {
      void replaceQuery({
        metric: undefined,
        bucket: legacyStatus ? 'active' : undefined,
        status: legacyStatus || undefined,
        exception: legacyMetric === 'overdue' ? 'overdue_all' : undefined,
      })
      return
    }
  }
  directoryRequest?.abort()
  const request = new AbortController()
  directoryRequest = request
  loading.value = true
  error.value = ''
  results.value = undefined
  const sizeValue = Number(read('size'))
  size.value = sizes.some((option) => option.value === sizeValue) ? sizeValue : 10
  const routeKeyword = read('keyword').slice(0, 100)
  if (!searchTimer) search.value = routeKeyword
  category.value = read('categoryId')
  status.value = read('status')
  exception.value = read('exception') || 'all'
  if (searchTimer && search.value.trim() !== routeKeyword) {
    // 路由切换期间用户仍可能继续打字；仅等待最新的筛选，不发旧请求。
    request.abort()
    return
  }
  try {
    const response = await managementTickets(
      { ...directoryQuery.value, keyword: routeKeyword || undefined, page: page.value, size: size.value },
      request.signal,
    )
    if (request.signal.aborted) return
    const last = Math.max(1, Math.ceil(response.result.total / response.result.size))
    if (response.result.page > last) {
      void replaceQuery({ page: last === 1 ? undefined : String(last) })
      return
    }
    results.value = response.result
    categoryOptions.value = [
      { value: '', label: '全部分类' },
      ...response.categories.map(({ id: value, name: label }) => ({ value, label })),
    ]
    const categoryName = read('categoryName')
    if (categoryName) {
      const match = categoryOptions.value.find((option) => option.label === categoryName)
      if (match?.value) {
        void replaceQuery({ categoryId: match.value, categoryName: undefined })
      }
    }
  } catch (e) {
    if (!request.signal.aborted) error.value = (e as Error).message
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

async function loadDetail() {
  detailRequest?.abort()
  const intent = detailNotice
  detail.value = undefined
  detailError.value = ''
  detailLoading.value = false
  const ticket = id.value
  if (!ticket) return
  const request = new AbortController()
  detailRequest = request
  detailLoading.value = true
  try {
    const response = await managementTicket(ticket, request.signal)
    if (response.ticket.id !== ticket) throw new Error('工单详情与请求编号不符')
    if (request.signal.aborted || id.value !== ticket || route.name !== 'admin-tickets') return
    detail.value = response
    if (intent?.id === ticket && intent === detailNotice) {
      detailNotice = undefined
      void notices.authorizedTargetRead(intent, ticket)
    }
  } catch (e) {
    if (!request.signal.aborted) detailError.value = (e as Error).message
  } finally {
    if (!request.signal.aborted) detailLoading.value = false
  }
}

function openDetail(ticket: string) {
  returnId = ticket
  const pending = searchTimer !== undefined
  stopScheduledSearch()
  void router
    .push({
      name: 'admin-tickets',
      params: { id: ticket },
      query: pending
        ? { ...directoryQuery.value, keyword: search.value.trim() || undefined, page: undefined }
        : directoryQuery.value,
    })
    .then(() => {
      if (route.name === 'admin-tickets' && !searchTimer && directoryRequest?.signal.aborted) void loadDirectory()
    })
}

function openFollowupTicket(ticket: string) {
  followupsOpen.value = false
  openDetail(ticket)
}

function closeDetail() {
  returnId = id.value || returnId
  void router.replace({ name: 'admin-tickets', params: { id: undefined }, query: directoryQuery.value })
}

async function restoreFocus() {
  await nextTick()
  if (id.value || route.name !== 'admin-tickets') return
  const button = [...(table.value?.querySelectorAll<HTMLButtonElement>('[data-catalog-ticket]') ?? [])].find(
    (item) => item.dataset.catalogTicket === returnId,
  )
  if (button) button.focus()
  else {
    const heading = document.querySelector<HTMLElement>('h1[aria-label="工单管理"]')
    heading?.setAttribute('tabindex', '-1')
    heading?.focus()
  }
}

watch(listKey, loadDirectory, { immediate: true })
watch(
  id,
  () => {
    detailNotice = undefined
    void loadDetail()
  },
  { immediate: true },
)
watch(
  () => notices.openNoticeTarget,
  (target) => {
    if (route.name !== 'admin-tickets' || target?.name !== 'admin-tickets' || target.id !== id.value) return
    detailNotice = target
    void loadDetail()
  },
)
watch(
  () => [read('focus'), detail.value?.ticket.id] as const,
  ([focus, ticket]) => {
    if (focus === 'dispatch' && ticket) {
      void nextTick(focusDispatchEntry)
    }
  },
)
onBeforeUnmount(() => {
  stopScheduledSearch()
  directoryRequest?.abort()
  detailRequest?.abort()
})
</script>

<template>
  <AdminDirectoryLayout
    title="工单管理"
    count-label="条工单"
    selection-unit="条"
    :total="total"
    :selected="0"
    :page="page"
    :page-size="size"
    :page-sizes="sizes"
    :table-visible="!loading && !error"
    @update:page-size="size = $event"
    @page-size-change="paginate({ size: String(size), page: undefined })"
    @page-change="paginate({ page: String($event) })"
  >
    <template #actions
      ><el-button type="primary" @click="followupsOpen = true"
        ><Icon :icon="phone" aria-hidden="true" />低分回访</el-button
      ></template
    ><template #segments>
      <div v-sliding-selection class="segments task-directory-tabs" role="group" aria-label="工单目录分类">
        <button
          v-for="tab in tabs"
          :key="tab.value"
          :aria-pressed="activeTab === tab.value"
          type="button"
          @click="chooseTab(tab.value)"
        >
          {{ tab.label }}
        </button>
      </div>
    </template>
    <template #filters>
      <form class="tools" aria-label="筛选工单" @submit.prevent="applyFilters">
        <el-input
          v-model="search"
          aria-label="搜索工单号、标题、地点或负责人"
          placeholder="工单号、标题、地点或负责人"
          maxlength="100"
          clearable
          @input="scheduleSearch"
        >
          <template #prefix><Icon icon="ph:magnifying-glass" aria-hidden="true" /></template>
        </el-input>
        <DirectorySelect v-model="category" label="故障分类" :options="categoryOptions" @change="applyFilters" />
        <DirectorySelect v-model="status" label="工单状态" :options="statusOptions" @change="applyFilters" />
        <DirectorySelect
          v-if="activeTab === 'exceptions'"
          v-model="exception"
          label="异常类型"
          :options="exceptionOptions"
          @change="applyFilters"
        />
        <el-button
          v-if="read('from') || read('to') || read('buildingCode') || read('workerId')"
          text
          @click="clearFilters"
        >
          重置筛选
        </el-button>
      </form>
    </template>
    <template #table-status>
      <AppSkeleton v-if="loading" variant="table" :rows="4" label="正在读取工单…" :columns="7" framed />
      <AdminEmptyState v-else error icon="ph:cloud-slash" :title="error" class="p-4">
        <el-button round @click="loadDirectory">重试</el-button>
      </AdminEmptyState>
    </template>
    <template #table>
      <div ref="table">
        <table v-if="rows.length" aria-label="管理员工单列表">
          <thead>
            <tr>
              <th scope="col" class="!pl-4">工单</th>
              <th scope="col" class="task-directory-detail">地点</th>
              <th scope="col" class="task-directory-detail">分类</th>
              <th scope="col" class="task-directory-wide">负责人</th>
              <th scope="col">状态</th>
              <th scope="col" class="task-directory-wide">报修时间</th>
              <th scope="col" class="text-right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in rows" :key="row.id" :class="{ 'bg-row-selected': id === row.id }">
              <td class="!pl-4 !py-3">
                <strong class="block text-title-sm font-bold text-ink">{{ titleOf(row) }}</strong><small
                  class="mt-1 tabular-nums"
                  >{{ row.ticketNo }}</small
                >
              </td>
              <td class="task-directory-detail">{{ row.building }} · {{ row.room }}</td>
              <td class="task-directory-detail">{{ row.categoryName }}</td>
              <td class="task-directory-wide">{{ row.assigneeName || '未分配' }}</td>
              <td>
                <div class="flex flex-wrap gap-2">
                  <el-tag class="ticket-state" round :type="tagType(row.status)">{{
                    labels[row.status] || row.status
                  }}</el-tag>
                  <el-tag v-if="row.rework" round type="warning">曾返工</el-tag>
                  <el-tag v-if="row.overdue" round type="danger">已超时</el-tag>
                </div>
              </td>
              <td class="task-directory-wide">
                <time :datetime="row.createdAt">{{ formatTime(row.createdAt) }}</time>
              </td>
              <td>
                <div class="row-tools !bg-primary-subtle !text-link">
                  <button type="button" :data-catalog-ticket="row.id" @click="openDetail(row.id)">
                    <Icon icon="ph:eye" aria-hidden="true" />查看详情
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <AdminEmptyState v-else class="p-4" icon="ph:clipboard-text" title="没有符合条件的工单">
          <el-button v-if="Object.keys(directoryQuery).length" text @click="clearFilters">重置筛选</el-button>
        </AdminEmptyState>
      </div>
    </template>
    <el-dialog
      v-model="followupsOpen"
      title="低分回访"
      width="min(52rem, 94vw)"
      align-center
      class="[scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <template #header="{ titleId }"
        ><h2 :id="titleId" class="flex items-center gap-3 text-display font-bold">
          <Icon :icon="phone" class="text-primary" aria-hidden="true" />低分回访
        </h2></template
      >
      <AdminReviewFollowups @open-ticket="openFollowupTicket" />
    </el-dialog>
    <el-drawer
      :model-value="Boolean(id)"
      append-to-body
      destroy-on-close
      direction="rtl"
      size="min(100%, 44rem)"
      header-class="!mb-0 !px-6 !pt-4 !text-ink"
      body-class="!px-6 !pt-6 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      title="工单详情"
      @update:model-value="!$event && closeDetail()"
      @closed="restoreFocus"
      @opened="focusDispatchEntry"
    >
      <template #header="{ titleId }"><h2 :id="titleId" class="text-title font-bold text-ink">工单详情</h2></template>
      <AppSkeleton v-if="detailLoading" variant="detail" :rows="4" label="正在读取工单详情…" />
      <AdminEmptyState v-else-if="detailError" error icon="ph:cloud-slash" :title="detailError">
        <el-button round @click="loadDetail">重试</el-button>
      </AdminEmptyState>
      <div v-else-if="detail" class="min-w-0 space-y-4">
        <section aria-labelledby="task-summary-title" class="space-y-4">
          <div class="min-w-0">
            <div class="flex flex-wrap items-center gap-2">
              <h3 id="task-summary-title" tabindex="-1" class="min-w-0 break-words text-display font-bold">
                {{ titleOf(detail.ticket) }}
              </h3>
              <el-tag class="ticket-state" round :type="tagType(detail.ticket.status)">
                {{ labels[detail.ticket.status] || detail.ticket.status }} </el-tag><el-tag
                v-if="detail.ticket.priority === 'HIGH'"
                round
                type="danger"
                >紧急报修</el-tag
              >
              <el-tag v-if="detail.rework" round type="warning">返工中</el-tag>
              <el-tag v-if="detail.overdue" round type="danger">维修超时</el-tag>
            </div>
            <p class="mt-1 break-all text-body-sm text-ink-caption">
              {{ detail.ticket.ticketNo
              }}<span v-if="detail.ticket.categoryName"> · {{ detail.ticket.categoryName }}</span>
            </p>
          </div>
          <section class="report-content space-y-2 pt-1" aria-labelledby="task-report-title">
            <h3 id="task-report-title" class="text-title font-semibold">报修内容</h3>
            <TicketInformation :detail="detail.ticket" content-only />
          </section>
          <div
            class="grid grid-cols-2 gap-y-3 rounded-control task-detail-neutral py-3 text-body sm:grid-cols-4 sm:divide-x sm:divide-line [&>div]:px-3"
          >
            <div>
              <p class="text-body-sm text-ink-caption">报修位置</p>
              <p class="mt-1 break-words font-semibold">{{ detail.ticket.building }} · {{ detail.ticket.room }}</p>
            </div>
            <div>
              <p class="text-body-sm text-ink-caption">当前负责人</p>
              <p class="mt-1 break-words font-semibold">{{ detail.ticket.assigneeName || '未分配' }}</p>
            </div>
            <div v-if="detail.ticket.reporterName">
              <p class="text-body-sm text-ink-caption">报修人</p>
              <p class="mt-1 break-words">{{ detail.ticket.reporterName }}</p>
            </div>
            <div>
              <p class="text-body-sm text-ink-caption">提交时间</p>
              <time class="mt-1 block" :datetime="detail.ticket.createdAt">{{
                formatTime(detail.ticket.createdAt)
              }}</time>
            </div>
          </div>

          <div v-if="showProgress" class="space-y-2">
            <h4 class="text-title-sm font-semibold">维修进度</h4>
            <TicketRepairProgress :status="detail.ticket.status" />
          </div>
          <div
            v-if="detail.slaEscalation || (detail.overdue && detail.ticket.slaDeadline)"
            class="rounded-control p-3"
            :class="detail.overdue ? 'bg-warning-bg text-warning-fg' : 'task-detail-neutral text-ink-secondary'"
          >
            <p class="text-body font-semibold">{{ detail.overdue ? '超时处理' : '历史超时处理' }}</p>
            <p v-if="slaOutcome" class="mt-1 text-body-sm">{{ slaOutcome }}</p>
            <p v-if="detail.ticket.slaDeadline" class="mt-1 text-body-sm">
              维修截止 {{ formatTime(detail.ticket.slaDeadline) }}
            </p>
          </div>
          <div
            v-if="detail.ticket.emergencyPhase"
            class="flex flex-wrap items-center justify-between gap-2 rounded-control bg-warning-bg p-3 text-warning-fg"
          >
            <p class="font-semibold">{{ detail.ticket.emergencyPhase === 'ALERT' ? '险情尚未解除' : '险情待核查' }}</p>
            <RouterLink
              v-if="detail.ticket.emergencyCaseId"
              :to="{ name: 'admin-emergencies', query: { event: detail.ticket.emergencyCaseId } }"
              class="inline-flex min-h-touch items-center gap-1 rounded-control px-2 text-link no-underline hover:bg-primary-subtle focus-visible:shadow-focus"
            >
              查看险情 <Icon icon="ph:arrow-right" aria-hidden="true" />
            </RouterLink>
          </div>
          <RouterLink
            v-if="detail.dispatchable || detail.reassignable"
            id="task-dispatch-link"
            :to="{
              name: 'admin-dispatch',
              query: {
                ...directoryQuery,
                from: 'tickets',
                directoryTicket: detail.ticket.id,
                ticket: detail.ticket.id,
                view: detail.reassignable ? 'handling' : undefined,
              },
            }"
            class="inline-flex min-h-touch items-center gap-2 rounded-control bg-primary-subtle px-3 font-semibold text-link no-underline focus-visible:shadow-focus"
          >
            {{ detail.reassignable ? '前往调度改派' : '前往调度派单' }}
            <Icon icon="ph:arrow-right" aria-hidden="true" />
          </RouterLink>
        </section>

        <section v-if="currentCompletion || latestCompletion" class="space-y-3" aria-labelledby="task-acceptance-title">
          <h3 id="task-acceptance-title" class="text-title font-semibold">
            {{ currentCompletion ? '维修结果' : '上次完工记录' }}
          </h3>
          <div class="space-y-4">
            <div class="flex flex-wrap items-center gap-3">
              <Icon icon="ph:check" class="h-6 w-6 rounded-full bg-success p-1 text-primary-on" aria-hidden="true" />
              <h4 class="rounded-pill bg-success-bg px-3 py-1 text-body font-semibold text-success-fg">
                {{ currentCompletion ? '已完工' : '历史完工结果' }}
              </h4>
              <time
                v-if="latestCompletion"
                class="text-body text-ink-secondary"
                :datetime="latestCompletion.createdAt"
                >{{ formatTime(latestCompletion.createdAt) }}</time
              >
              <span
                v-if="latestCompletion?.actorName && latestCompletion.actorName !== detail.ticket.assigneeName"
                class="text-body-sm text-ink-secondary"
                >维修工 · {{ latestCompletion.actorName }}</span
              >
            </div>
            <div
              v-if="latestCompletion?.materials?.length"
              class="flex flex-wrap items-center gap-x-5 gap-y-2 rounded-control border border-line bg-primary-subtle px-4 py-3"
            >
              <h5 class="font-semibold">实际领用备件</h5>
              <ul aria-label="实际领用备件" class="min-w-0 flex-1 basis-48 space-y-2 border-l border-line pl-4">
                <li v-for="(material, index) in latestCompletion.materials" :key="index" class="flex items-start gap-2">
                  <Icon :icon="cube" class="h-5 w-5 shrink-0 text-primary" aria-hidden="true" />
                  <span class="min-w-0 break-words"
                    >{{ [material.name, material.spec].filter(Boolean).join(' · ') }}
                    <span class="inline-block whitespace-nowrap font-medium tabular-nums"
                      >× {{ material.quantity }} {{ material.unit }}</span
                    ></span
                  >
                </li>
              </ul>
            </div>
            <div v-if="latestCompletion?.repairEvidence?.note" class="flex gap-4 text-body">
              <h5 class="shrink-0 font-medium text-ink-secondary">处理说明</h5>
              <p class="min-w-0 whitespace-pre-wrap break-words">{{ latestCompletion.repairEvidence.note }}</p>
            </div>
            <div v-if="latestCompletion?.repairEvidence?.photographs.length" class="space-y-2">
              <h5 class="font-semibold">完工照片</h5>
              <div class="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
                <PrivateTicketImage
                  v-for="photo in latestCompletion.repairEvidence.photographs"
                  :key="photo.id"
                  :photo="photo"
                />
              </div>
            </div>
          </div>

          <details v-if="currentCompletion" class="space-y-2 rounded-control border border-line p-3">
            <summary class="flex cursor-pointer list-none items-center justify-between text-title-sm font-semibold">
              验收与评价<Icon icon="ph:caret-down" aria-hidden="true" class="h-5 w-5" />
            </summary>
            <p v-if="detail.ticket.confirmedAt && detail.ticket.confirmationMethod" class="text-body-sm">
              {{ detail.ticket.confirmationMethod === 'AUTO' ? '系统自动确认' : '报修人确认' }} ·
              {{ formatTime(detail.ticket.confirmedAt) }}
            </p>
            <p v-else-if="detail.ticket.status === 'PENDING_CONFIRM'" class="text-body-sm text-ink-secondary">
              等待报修人确认
            </p>
            <AppSkeleton v-if="ratingLoading" variant="text" :rows="2" label="正在读取评价…" />
            <p v-else-if="ratingError" role="alert" class="text-body-sm">
              {{ ratingError }} <el-button link type="primary" @click="reloadRating">重试</el-button>
            </p>
            <TicketReviewRecord
              v-else-if="availability?.review"
              :review="availability.review"
              :confirmation-time="detail.ticket.confirmationMethod ? (detail.ticket.confirmedAt ?? null) : null"
            />
            <p v-else-if="detail.ticket.status === 'COMPLETED'" class="text-body-sm text-ink-caption">暂无评价</p>
          </details>
        </section>
        <details class="space-y-3 rounded-control border border-line p-3">
          <summary
            id="task-timeline-title"
            class="flex cursor-pointer list-none items-center justify-between text-title-sm font-semibold"
          >
            处理记录<Icon icon="ph:caret-down" aria-hidden="true" class="h-5 w-5" />
          </summary>
          <TicketTimeline
            :events="detail.timeline"
            labelled-by="task-timeline-title"
            :featured-event="hasCompletionEvidence ? latestCompletion : undefined"
          />
        </details>
      </div>
    </el-drawer>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>
<style scoped>
details[open] > summary svg {
  transform: rotate(180deg);
}
.report-content :deep(button[aria-label] img) {
  width: 100%;
  height: auto;
  aspect-ratio: 16/9;
  object-fit: cover;
}
.report-content :deep(button[aria-label]) {
  width: 100%;
}
.ticket-state {
  border-color: transparent;
  font-weight: var(--bx-font-semibold);
}
.ticket-state::before {
  content: '';
  width: var(--bx-space-2);
  height: var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  margin-right: var(--bx-space-1);
  background: currentColor;
}
.task-detail-neutral {
  background: var(--bx-color-th-bg);
  border: 1px solid var(--bx-border-divider);
}
@media (width < 1024px) {
  .task-directory-wide {
    display: none;
  }
}
@media (width < 768px) {
  .task-directory-detail {
    display: none;
  }
  .task-directory-tabs {
    display: flex;
    flex-wrap: wrap;
  }
  .task-directory-tabs button,
  .row-tools button {
    min-height: var(--bx-size-touch);
    padding-inline: var(--bx-space-2);
  }
  .row-tools button {
    white-space: nowrap;
  }
}
</style>
