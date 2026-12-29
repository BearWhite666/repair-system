<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import TicketInformation from '@/components/TicketInformation.vue'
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
const completionPhotos = computed(() =>
  detail.value?.timeline.some(
    (event) => event.action === 'REPAIR_COMPLETED' && event.repairEvidence?.photographs.length,
  ),
)

function replaceQuery(changes: Record<string, string | undefined>) {
  return router.replace({ name: 'admin-tickets', query: { ...directoryQuery.value, ...changes } })
}

function chooseTab(tab: Tab) {
  void replaceQuery({
    page: undefined,
    bucket: tab === 'active' || tab === 'history' ? tab : undefined,
    exception: tab === 'exceptions' ? 'all' : undefined,
  })
}

function applyFilters() {
  void replaceQuery({
    page: undefined,
    keyword: search.value.trim() || undefined,
    categoryId: category.value || undefined,
    status: status.value || undefined,
    exception: activeTab.value === 'exceptions' ? exception.value : undefined,
  })
}

function clearFilters() {
  void router.replace({ name: 'admin-tickets' })
}

async function loadDirectory() {
  directoryRequest?.abort()
  const request = new AbortController()
  directoryRequest = request
  loading.value = true
  error.value = ''
  results.value = undefined
  const sizeValue = Number(read('size'))
  size.value = sizes.some((option) => option.value === sizeValue) ? sizeValue : 10
  search.value = read('keyword').slice(0, 100)
  category.value = read('categoryId')
  status.value = read('status')
  exception.value = read('exception') || 'all'
  try {
    const response = await managementTickets(
      { ...directoryQuery.value, keyword: search.value || undefined, page: page.value, size: size.value },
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
  void router.push({ name: 'admin-tickets', params: { id: ticket }, query: directoryQuery.value })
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
    @page-size-change="replaceQuery({ size: String(size), page: undefined })"
    @page-change="replaceQuery({ page: String($event) })"
  >
    <template #segments>
      <div class="mb-2 flex justify-end">
        <el-button @click="followupsOpen = true">低分回访</el-button>
      </div>
      <div class="segments task-directory-tabs" role="group" aria-label="工单目录分类">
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
          @clear="applyFilters"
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
        <el-button native-type="submit">搜索</el-button>
      </form>
    </template>
    <template #table-status>
      <p v-if="loading" class="p-6 text-center text-ink-caption" role="status">正在读取工单…</p>
      <p v-else class="p-6 text-center text-ink-secondary" role="alert">
        {{ error }} <el-button link type="primary" @click="loadDirectory">重试</el-button>
      </p>
    </template>
    <template #table>
      <div ref="table">
        <table v-if="rows.length" aria-label="管理员工单列表">
          <thead>
            <tr>
              <th scope="col">工单</th>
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
              <td>
                <strong class="font-semibold">{{ titleOf(row) }}</strong><small>{{ row.ticketNo }}</small>
              </td>
              <td class="task-directory-detail">{{ row.building }} · {{ row.room }}</td>
              <td class="task-directory-detail">{{ row.categoryName }}</td>
              <td class="task-directory-wide">{{ row.assigneeName || '未分配' }}</td>
              <td>
                <div class="flex flex-wrap gap-1">
                  <el-tag round :type="tagType(row.status)">{{ labels[row.status] || row.status }}</el-tag>
                  <el-tag v-if="row.rework" round type="warning">曾返工</el-tag>
                  <el-tag v-if="row.overdue" round type="danger">已超时</el-tag>
                </div>
              </td>
              <td class="task-directory-wide">
                <time :datetime="row.createdAt">{{ formatTime(row.createdAt) }}</time>
              </td>
              <td>
                <div class="row-tools">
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
      width="min(640px, 92vw)"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <AdminReviewFollowups @open-ticket="openFollowupTicket" />
    </el-dialog>
    <el-drawer
      :model-value="Boolean(id)"
      append-to-body
      destroy-on-close
      direction="rtl"
      size="min(100%, 40rem)"
      title="工单详情"
      @update:model-value="!$event && closeDetail()"
      @closed="restoreFocus"
      @opened="focusDispatchEntry"
    >
      <p v-if="detailLoading" class="py-4 text-ink-caption" role="status">正在读取工单详情…</p>
      <p v-else-if="detailError" role="alert">
        {{ detailError }} <el-button link type="primary" @click="loadDetail">重试</el-button>
      </p>
      <div v-else-if="detail" class="min-w-0 space-y-5">
        <section aria-labelledby="task-summary-title">
          <h3 id="task-summary-title" tabindex="-1" class="break-words text-title font-semibold">
            {{ titleOf(detail.ticket) }}
          </h3>
          <p class="mt-1 break-words text-body-sm text-ink-caption">{{ detail.ticket.ticketNo }}</p>
          <div class="my-3 flex flex-wrap items-center gap-2">
            <el-tag round :type="tagType(detail.ticket.status)">{{
              labels[detail.ticket.status] || detail.ticket.status
            }}</el-tag>
            <el-tag v-if="detail.rework" round type="warning">曾返工</el-tag>
            <el-tag v-if="detail.overdue" round type="danger">维修超时</el-tag>
            <span class="text-body-sm text-ink-secondary">负责人：{{ detail.ticket.assigneeName || '未分配' }}</span>
          </div>
          <p v-if="detail.slaEscalation" class="mb-3 text-body-sm text-ink-secondary">
            {{ detail.overdue ? '超时处理' : '历史超时处理' }} · {{ slaOutcome }}
            <span v-if="detail.ticket.slaDeadline"> · 维修期限 {{ formatTime(detail.ticket.slaDeadline) }}</span>
          </p>
          <p v-else-if="detail.overdue && detail.ticket.slaDeadline" class="mb-3 text-body-sm text-ink-secondary">
            维修期限 {{ formatTime(detail.ticket.slaDeadline) }}
          </p>
          <TicketInformation :detail="detail.ticket" worker />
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
            class="mt-3 inline-flex min-h-touch items-center gap-2 rounded-control px-2 text-link focus-visible:shadow-focus"
          >
            <Icon icon="ph:arrow-right" aria-hidden="true" />前往调度
          </RouterLink>
        </section>
        <section class="border-t border-line pt-4" aria-labelledby="task-acceptance-title">
          <h3 id="task-acceptance-title" class="mb-2 font-semibold">验收与评价</h3>
          <p v-if="detail.ticket.confirmedAt && detail.ticket.confirmationMethod" class="text-body-sm">
            {{ detail.ticket.confirmationMethod === 'AUTO' ? '系统自动确认' : '报修人已确认' }} ·
            {{ formatTime(detail.ticket.confirmedAt) }}
          </p>
          <p v-else class="text-body-sm text-ink-caption">暂无验收记录</p>
          <p v-if="ratingLoading" role="status" class="text-body-sm text-ink-caption">正在读取评价…</p>
          <p v-else-if="ratingError" role="alert" class="text-body-sm">
            {{ ratingError }} <el-button link type="primary" @click="reloadRating">重试</el-button>
          </p>
          <TicketReviewRecord v-else-if="availability?.review" :review="availability.review" />
          <p v-else class="text-body-sm text-ink-caption">暂无评价</p>
        </section>
        <section class="border-t border-line pt-4" aria-labelledby="task-timeline-title">
          <h3 id="task-timeline-title" class="mb-2 font-semibold">处理时间轴</h3>
          <p v-if="!completionPhotos" class="text-body-sm text-ink-caption">暂无完工照片</p>
          <TicketTimeline :events="detail.timeline" labelled-by="task-timeline-title" />
        </section>
      </div>
    </el-drawer>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>
<style scoped>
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
