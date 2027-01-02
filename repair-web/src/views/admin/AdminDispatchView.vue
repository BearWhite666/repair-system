<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { Icon } from '@iconify/vue'
import bulb from '@iconify-icons/ph/lightbulb'
import drop from '@iconify-icons/ph/drop'
import wifi from '@iconify-icons/ph/wifi-high'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import AdminPage from '@/components/AdminPage.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { getEmergencyCapability } from '@/api/productionEmergencies'
import { simulation } from '@/api/emergencies'
const formalDuty = ref(false)
import UserAvatar from '@/components/UserAvatar.vue'
import {
  assign,
  candidates,
  history,
  queue,
  queueTicket,
  reasons,
  workers,
  type Candidate,
  type DispatchDecision,
  type QueueRow,
} from '@/api/dispatch'
import { formatTime } from '@/api/progress'
import { approvals, taskOperationsAvailable } from '@/api/taskOperations'
import DispatchTaskOperations from './DispatchTaskOperations.vue'
import DispatchSlaPolicy from './DispatchSlaPolicy.vue'
import { isTicketId, ticketDirectoryQuery } from '@/router/adminTicketDirectory'
import type { ApiError } from '@/api/http'
import { useNotificationStore, type NoticeOpenTarget } from '@/stores/notifications'

const route = useRoute()
const router = useRouter()
const noticeStore = useNotificationStore()
const desktop = window.matchMedia('(min-width: 1024px)')
const wide = ref(desktop.matches)
type DispatchTab = 'queue' | 'approval' | 'reassign' | 'history'
const tab = ref<DispatchTab>('queue')
const taskOps = ref(false)
const opsResolved = ref(false)
const approvalCount = ref<number>()
const opTarget = computed(() => route.query.view === 'handling' || route.query.view === 'approval')
const exactRequest = computed(() => (isTicketId(route.query.request) ? route.query.request : undefined))
const opsMode = computed(() => (tab.value === 'approval' ? 'approval' : 'reassign'))
const operationSaving = ref(false)
const operationNoticeKey = computed(() => {
  const intent = noticeStore.openNoticeTarget
  return intent?.name === 'admin-dispatch' && intent.id === queryTicket.value ? intent.key : undefined
})
const rows = ref<QueueRow[]>([])
const total = ref(0)
const size = ref(15)
const page = ref(1)
const reason = ref('')
const category = ref('')
const categories = ref([{ value: '', label: '全部分类' }])
const reasonOptions = [
  { value: '', label: '全部结果' },
  ...Object.entries(reasons).map(([value, label]) => ({ value, label })),
]
const loading = ref(true)
const error = ref('')
const recent = ref<DispatchDecision[]>([])
const historyError = ref('')
const historyLoading = ref(false)
const expandedHistory = ref<string>()
const current = ref<QueueRow>()
const ranked = ref<Candidate[]>([])
const selected = ref('')
const version = ref(0)
const checking = ref(false)
const writing = ref(false)
const conflict = ref(false)
const candidateError = ref('')
const targetError = ref('')
const heading = ref<HTMLElement>()
const detailHeading = ref<HTMLElement>()
const queuePanel = ref<HTMLElement>()
const recommended = computed(() => ranked.value.find((item) => !item.manualOnly))
const chosen = computed(() => ranked.value.find((item) => item.workerId === selected.value))
const pageCount = computed(() => Math.max(1, Math.ceil(total.value / size.value)))
const queryTicket = computed(() => (typeof route.query.ticket === 'string' ? route.query.ticket : ''))
const mobileDetail = computed(() => !wide.value && Boolean(queryTicket.value))
// 目录来源永久独立于当前正在办理的工单目标。
const sourceTicket = computed(() =>
  route.query.from === 'tickets'
    ? isTicketId(route.query.directoryTicket)
      ? route.query.directoryTicket
      : queryTicket.value
    : '',
)
const returnToDirectory = computed(() =>
  isTicketId(sourceTicket.value)
    ? {
        name: 'admin-tickets',
        params: { id: sourceTicket.value },
        query: { ...ticketDirectoryQuery(route.query), focus: 'dispatch' },
      }
    : undefined,
)
let loadId = 0
let candidateId = 0
let returnScroll = 0
let returnTicket = ''
let pushedFromList = false

function syncViewport() {
  wide.value = desktop.matches
}
function forgetCandidate() {
  ++candidateId
  current.value = undefined
  ranked.value = []
  selected.value = ''
  checking.value = false
  candidateError.value = ''
  conflict.value = false
}

async function refresh(noticeIntent?: NoticeOpenTarget) {
  const request = ++loadId
  loading.value = true
  error.value = ''
  targetError.value = ''
  try {
    const result = await queue({
      page: page.value,
      reason: reason.value || undefined,
      categoryId: category.value || undefined,
    })
    if (request !== loadId) return
    rows.value = result.items
    total.value = result.total
    size.value = result.size
    if (!rows.value.length && page.value > pageCount.value) {
      page.value = pageCount.value
      await refresh(noticeIntent)
      return
    }
    const desired = queryTicket.value
    const match = rows.value.find((row) => row.id === (desired || current.value?.id))
    if (desired) {
      if (!match) {
        forgetCandidate()
        try {
          if (!/^[1-9]\d*$/.test(desired)) throw new Error('工单编号无效')
          let row: QueueRow | undefined
          try {
            row = await queueTicket(desired)
          } catch (e) {
            const failure = e as ApiError
            if (failure.status !== 404 || failure.reason) throw e
            // V10 无精确入口，仍只能按已授权的待派队列定位。
            for (let index = 1; index <= 20 && index * size.value <= total.value && request === loadId; index++) {
              const found = await queue({ page: index })
              row = found.items.find((item) => String(item.id) === desired)
              if (row || index * found.size >= found.total) break
            }
          }
          if (request !== loadId) return
          if (!row || String(row.id) !== desired) throw new Error('工单不匹配')
          void examine(row)
          if (queryTicket.value === desired) void noticeStore.authorizedTargetRead(noticeIntent, desired)
        } catch {
          if (request === loadId) targetError.value = '该工单已不可查看或不在待派队列。'
        }
      } else if (match) {
        if (current.value?.id !== match.id) void examine(match)
        if (queryTicket.value === desired) void noticeStore.authorizedTargetRead(noticeIntent, desired)
      }
    } else if (wide.value && tab.value === 'queue') {
      if (!match && rows.value[0]) void examine(rows.value[0])
      else if (match) current.value = match
      else forgetCandidate()
    }
  } catch (e) {
    if (request === loadId) error.value = (e as Error).message
  } finally {
    if (request === loadId) loading.value = false
  }
}

async function loadHistory() {
  if (historyLoading.value) return
  historyLoading.value = true
  historyError.value = ''
  expandedHistory.value = undefined
  try {
    recent.value = await history()
  } catch (e) {
    historyError.value = (e as Error).message
  } finally {
    historyLoading.value = false
  }
}
function historyKey(row: DispatchDecision, index: number) {
  return row.ticketId + ':' + row.createdAt + ':' + index
}

function toggleHistory(row: DispatchDecision, index: number) {
  const key = historyKey(row, index)
  expandedHistory.value = expandedHistory.value === key ? undefined : key
}

function historyReasons(row: DispatchDecision) {
  return row.reason
    .split(/[；;]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function selectTab(next: DispatchTab) {
  if (operationSaving.value) return
  if (tab.value !== next && opTarget.value) clearOperationTarget()
  if (tab.value !== next) expandedHistory.value = undefined
  tab.value = next
  if (next === 'history') void loadHistory()
  else if (next === 'queue' && wide.value && !current.value && rows.value[0]) void examine(rows.value[0])
}
function tabKeys(event: KeyboardEvent) {
  if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return
  event.preventDefault()
  const tabs: DispatchTab[] = taskOps.value ? ['queue', 'approval', 'reassign', 'history'] : ['queue', 'history']
  const offset = event.key === 'ArrowLeft' ? -1 : 1
  const next =
    event.key === 'Home'
      ? tabs[0]!
      : event.key === 'End'
        ? tabs[tabs.length - 1]!
        : tabs[(tabs.indexOf(tab.value) + tabs.length + offset) % tabs.length]!
  selectTab(next)
  document.getElementById('dispatch-tab-' + next)?.focus()
}
function clearOperationTarget() {
  const origin = sourceTicket.value
  const query = isTicketId(origin)
    ? { ...ticketDirectoryQuery(route.query), from: 'tickets', directoryTicket: origin }
    : {}
  void router.replace({ name: 'admin-dispatch', query })
}
async function refreshApprovalCount() {
  if (!taskOps.value) return
  try {
    approvalCount.value = (await approvals(1)).total
  } catch {
    approvalCount.value = undefined
  }
}
function operationOpened(ticket: string, request?: string) {
  const intent = noticeStore.openNoticeTarget
  if (
    route.query.view === 'approval' &&
    exactRequest.value &&
    request === exactRequest.value &&
    ticket === queryTicket.value &&
    intent?.name === 'admin-dispatch'
  ) {
    void noticeStore.authorizedTargetRead(intent, ticket)
  }
}
function filters() {
  page.value = 1
  void refresh()
}
function clearFilters() {
  reason.value = ''
  category.value = ''
  filters()
}
function changePage(value: number) {
  page.value = value
  void refresh()
}
async function examine(row: QueueRow) {
  const request = ++candidateId
  current.value = row
  ranked.value = []
  selected.value = ''
  candidateError.value = ''
  conflict.value = false
  checking.value = true
  try {
    const result = await candidates(row.id)
    if (request !== candidateId) return
    version.value = result.version
    ranked.value = result.items
    selected.value = result.items.find((item) => !item.manualOnly)?.workerId || ''
  } catch (e) {
    if (request !== candidateId) return
    conflict.value = (e as ApiError).code === 40901
    candidateError.value = (e as Error).message
  } finally {
    if (request === candidateId) checking.value = false
  }
}
function openRow(row: QueueRow) {
  if (writing.value) return
  if (wide.value) {
    void examine(row)
    return
  }
  returnScroll = window.scrollY
  returnTicket = row.id
  pushedFromList = true
  current.value = row
  void router.push({ query: { ...route.query, ticket: row.id } })
  void examine(row)
}
function backToList() {
  if (!mobileDetail.value) return
  if (pushedFromList) {
    router.back()
  } else {
    const query = { ...route.query }
    delete query.ticket
    void router.replace({ query })
  }
}
watch(mobileDetail, async (open, wasOpen) => {
  await nextTick()
  if (open) {
    window.scrollTo(0, 0)
    detailHeading.value?.focus({ preventScroll: true })
  } else if (wasOpen) {
    pushedFromList = false
    window.scrollTo(0, returnScroll)
    const row = Array.from(queuePanel.value?.querySelectorAll<HTMLButtonElement>('[data-dispatch-ticket]') ?? []).find(
      (button) => button.dataset.dispatchTicket === returnTicket,
    )
    ;(row ?? heading.value)?.focus({ preventScroll: true })
  }
})
watch(wide, (value) => {
  if (value && !queryTicket.value && !current.value && rows.value[0] && tab.value === 'queue')
    void examine(rows.value[0])
})
watch([queryTicket, () => route.query.view], ([id]) => {
  if (opTarget.value) {
    forgetCandidate()
    tab.value = route.query.view === 'approval' ? 'approval' : 'reassign'
    return
  }
  if (id) {
    tab.value = 'queue'
    if (current.value?.id !== id) forgetCandidate()
  }
  void refresh()
})
watch(
  () => noticeStore.openNoticeTarget,
  (target) => {
    if (opTarget.value || target?.name !== 'admin-dispatch' || target.id !== queryTicket.value) return
    tab.value = 'queue'
    forgetCandidate()
    void refresh(target)
  },
)
async function submit(workerId?: string) {
  if (writing.value || !current.value) return
  const row = current.value
  writing.value = true
  candidateError.value = ''
  try {
    const result = await assign(row.id, version.value, workerId)
    if (result.status === 'ASSIGNED') {
      ElMessage.success('已派给 ' + (result.workerName ?? '维修工'))
      if (mobileDetail.value) backToList()
      forgetCandidate()
      await refresh()
    } else {
      await refresh()
      await examine(rows.value.find((item) => item.id === row.id) ?? row)
    }
  } catch (e) {
    conflict.value = (e as ApiError).code === 40901
    candidateError.value = (e as Error).message
  } finally {
    writing.value = false
  }
}
function ticketIcon(category: string) {
  return /照明|灯/.test(category) ? bulb : /水|管道/.test(category) ? drop : /网络/.test(category) ? wifi : 'ph:wrench'
}
function status(row: QueueRow) {
  if (row.reason === 'NO_CANDIDATE') return '无人匹配'
  if (row.reason === 'FAILED') return '派单失败'
  return row.priority === 'HIGH' ? '紧急' : '等待派单'
}
function urgent(row: QueueRow) {
  return row.priority === 'HIGH' || ['NO_CANDIDATE', 'FAILED'].includes(row.reason)
}
onMounted(() => {
  if (!simulation)
    void getEmergencyCapability().then((capability) => {
      formalDuty.value = !!capability?.canManage
    })
  desktop.addEventListener('change', syncViewport)
  if (opTarget.value) tab.value = route.query.view === 'approval' ? 'approval' : 'reassign'
  else void refresh()
  if (!simulation) {
    void taskOperationsAvailable('admin').then((enabled) => {
      opsResolved.value = true
      taskOps.value = enabled
      if (enabled) void refreshApprovalCount()
    })
  } else opsResolved.value = true
  void workers(1)
    .then((result) => {
      categories.value.push(...result.categories.map((item) => ({ value: item.id, label: item.label })))
    })
    .catch(() => undefined)
})
onUnmounted(() => {
  ++loadId
  ++candidateId
  desktop.removeEventListener('change', syncViewport)
})
</script>

<template>
  <AdminPage :count="total" count-label="当前筛选条件下的待派单总数" title="调度安排" :embedded="mobileDetail">
    <template #actions>
      <DispatchSlaPolicy v-if="!simulation" />
      <el-button v-if="formalDuty" :tag="RouterLink" to="/admin/dispatch/duty" class="dispatch-action"
        ><template #icon><Icon icon="ph:calendar-blank" /></template>值班安排</el-button
      >
      <el-button :tag="RouterLink" to="/admin/dispatch/workers" class="dispatch-action">
        <template #icon><Icon icon="ph:sliders-horizontal" /></template>维修工配置
      </el-button>
    </template>
    <div class="space-y-4" :class="{ 'p-4': mobileDetail }">
      <RouterLink
        v-if="returnToDirectory"
        :to="returnToDirectory"
        class="inline-flex min-h-touch items-center gap-2 rounded-control px-2 text-body-sm text-link focus-visible:shadow-focus"
      >
        <Icon icon="ph:arrow-left" aria-hidden="true" />返回原工单
      </RouterLink>
      <div
        v-show="!mobileDetail"
        class="flex flex-wrap items-center justify-between gap-3 rounded-table border border-line bg-surface p-3"
      >
        <div
          role="tablist"
          aria-label="调度视图"
          class="segments dispatch-segments"
          :class="{ 'dispatch-segments-expanded': taskOps }"
          @keydown="tabKeys"
        >
          <button
            id="dispatch-tab-queue"
            type="button"
            role="tab"
            aria-controls="dispatch-view-queue"
            :aria-selected="tab === 'queue'"
            :tabindex="tab === 'queue' ? 0 : -1"
            :disabled="operationSaving"
            @click="selectTab('queue')"
          >
            待派单 <span class="tab-count" aria-hidden="true">{{ total }}</span><span class="sr-only"
              >，共 {{ total }} 单</span
            >
          </button>
          <button
            v-if="taskOps"
            id="dispatch-tab-approval"
            type="button"
            role="tab"
            aria-controls="dispatch-view-approval"
            :aria-selected="tab === 'approval'"
            :tabindex="tab === 'approval' ? 0 : -1"
            :disabled="operationSaving"
            @click="selectTab('approval')"
          >
            调度审批 <span v-if="approvalCount !== undefined" class="tab-count">{{ approvalCount }}</span>
          </button>
          <button
            v-if="taskOps"
            id="dispatch-tab-reassign"
            type="button"
            role="tab"
            aria-controls="dispatch-view-reassign"
            :aria-selected="tab === 'reassign'"
            :tabindex="tab === 'reassign' ? 0 : -1"
            :disabled="operationSaving"
            @click="selectTab('reassign')"
          >
            工单改派
          </button>
          <button
            id="dispatch-tab-history"
            type="button"
            role="tab"
            aria-controls="dispatch-view-history"
            :aria-selected="tab === 'history'"
            :tabindex="tab === 'history' ? 0 : -1"
            :disabled="operationSaving"
            @click="selectTab('history')"
          >
            派单记录
          </button>
        </div>
        <div v-show="tab === 'queue'" class="flex min-w-0 max-w-full flex-wrap items-center gap-2">
          <DirectorySelect v-model="category" label="故障分类" :options="categories" @change="filters" />
          <DirectorySelect v-model="reason" label="派单结果" :options="reasonOptions" @change="filters" />
          <el-button circle class="dispatch-icon" aria-label="刷新工单" :disabled="loading" @click="refresh()">
            <template #icon><Icon icon="ph:arrow-counter-clockwise" /></template>
          </el-button>
        </div>
      </div>
      <div
        v-show="tab === 'queue'"
        id="dispatch-view-queue"
        role="tabpanel"
        aria-labelledby="dispatch-tab-queue"
        class="dispatch-grid"
        :class="{ 'dispatch-grid-empty': !rows.length && !current && !loading && !error && !mobileDetail }"
      >
        <section
          v-show="!mobileDetail"
          ref="queuePanel"
          class="dispatch-card min-w-0 overflow-hidden"
          aria-label="待派单工单"
        >
          <header class="flex items-center justify-between gap-2 border-b border-line p-4">
            <div>
              <h2 ref="heading" tabindex="-1" class="text-title font-semibold">待派单</h2>
              <p class="text-body-sm text-ink-caption">按优先级排序</p>
            </div>
            <el-tag v-if="rows.some(urgent)" round type="warning" disable-transitions
              >{{ rows.filter(urgent).length }} 单需处理</el-tag
            >
          </header>
          <p v-if="error && rows.length" role="alert" class="p-3 text-body-sm text-ink-secondary">
            {{ error }} <el-button text @click="refresh()">重试</el-button>
          </p>
          <ul v-if="rows.length" class="divide-y divide-line" aria-label="待派工单">
            <li v-for="row in rows" :key="row.id">
              <button
                type="button"
                class="dispatch-row"
                :data-dispatch-ticket="row.id"
                :aria-current="current?.id === row.id ? 'true' : undefined"
                :disabled="writing"
                @click="openRow(row)"
              >
                <Icon
                  :icon="ticketIcon(row.category)"
                  class="dispatch-ticket-icon h-6 w-6 shrink-0 text-ink-secondary"
                  aria-hidden="true"
                />
                <span class="min-w-0 flex-1"
                  ><strong class="block break-words">{{ row.title }}</strong
                  ><span class="block break-words text-body-sm text-ink-caption"
                    >{{ row.building }} · {{ row.category }}</span
                  ></span
                >
                <el-tag round :type="urgent(row) ? 'warning' : 'info'" disable-transitions>{{ status(row) }}</el-tag>
                <Icon class="shrink-0" icon="ph:caret-right" aria-hidden="true" />
              </button>
            </li>
          </ul>
          <p v-else-if="loading" role="status" class="p-8 text-center">正在读取工单…</p>
          <AdminEmptyState v-else-if="error" error icon="ph:cloud-slash" :title="error" class="p-4">
            <el-button round @click="refresh()">重试</el-button>
          </AdminEmptyState>
          <AdminEmptyState
            v-else
            class="p-4"
            icon="ph:tray"
            :title="reason || category ? '没有符合条件的工单' : '暂无待派单工单'"
          >
            <el-button v-if="reason || category" text @click="clearFilters">清空筛选</el-button>
          </AdminEmptyState>
          <footer
            v-if="total"
            class="flex flex-wrap items-center justify-between gap-2 border-t border-line p-4 text-body-sm text-ink-caption"
          >
            <span>共 {{ total }} 条待派工单</span>
            <div v-if="pageCount > 1" class="flex items-center gap-2">
              <el-button :disabled="page <= 1 || loading" @click="changePage(page - 1)">上一页</el-button
              ><span>{{ page }} / {{ pageCount }}</span
              ><el-button :disabled="page >= pageCount || loading" @click="changePage(page + 1)">下一页</el-button>
            </div>
          </footer>
        </section>
        <section
          v-if="wide || mobileDetail"
          class="min-w-0"
          :class="{ 'dispatch-card': !mobileDetail }"
          aria-label="派单详情"
        >
          <div v-if="mobileDetail" class="mb-4">
            <button type="button" class="dispatch-back" :disabled="writing" @click="backToList">
              <Icon class="rotate-180" icon="ph:caret-right" aria-hidden="true" />返回待派单
            </button>
            <p v-if="current" class="text-body-sm text-ink-caption">{{ current.ticketNo }}</p>
            <h1 ref="detailHeading" tabindex="-1" class="text-page-title font-bold">派单给维修工</h1>
          </div>
          <template v-if="current">
            <header
              class="flex items-center justify-between gap-3 p-4"
              :class="mobileDetail ? 'dispatch-card' : 'border-b border-line'"
            >
              <div class="min-w-0">
                <p v-if="!mobileDetail" class="break-words text-body-sm text-ink-caption">
                  {{ current.ticketNo }} · {{ current.building }}
                </p>
                <h2 class="break-words text-title font-semibold">{{ current.title }}</h2>
                <p v-if="mobileDetail" class="break-words text-body-sm text-ink-caption">
                  {{ current.building }} · {{ current.category }}
                </p>
              </div>
              <el-tag v-if="urgent(current)" round type="warning" disable-transitions>{{ status(current) }}</el-tag>
            </header>
            <div class="space-y-3" :class="mobileDetail ? 'py-4' : 'p-4'">
              <p v-if="checking" role="status">正在核对候选…</p>
              <p v-else-if="candidateError" role="alert">
                {{ candidateError }}
                <el-button v-if="!writing && !conflict" text @click="examine(current)">刷新候选</el-button>
                <el-button v-if="conflict" text @click="refresh()">刷新工单</el-button>
              </p>
              <template v-else-if="ranked.length">
                <div>
                  <h3 class="text-title font-semibold">选择维修工</h3>
                  <p class="text-body-sm text-ink-caption">{{ ranked.length }} 位符合派单条件</p>
                  <p v-if="!recommended" class="text-body-sm text-ink-caption">暂无自动推荐人选；可明确手动指定。</p>
                </div>
                <fieldset class="min-w-0 space-y-3" :disabled="writing">
                  <legend class="sr-only">合格候选，按推荐顺序</legend>
                  <label
                    v-for="item in ranked"
                    :key="item.workerId"
                    class="dispatch-candidate"
                    :class="{ 'is-chosen': selected === item.workerId }"
                  >
                    <UserAvatar class="shrink-0" :name="item.name" :identity="item.workerId" />
                    <span class="min-w-0 flex-1"
                      ><span class="flex flex-wrap items-center gap-2"
                        ><strong>{{ item.name }}</strong
                        ><el-tag
                          v-if="recommended?.workerId === item.workerId && !item.manualOnly"
                          round
                          size="small"
                          type="primary"
                          disable-transitions
                          >推荐</el-tag
                        >
                        <el-tag v-else-if="item.manualOnly" round size="small" type="info" disable-transitions
                          >本轮已退回，仅可手动指定</el-tag
                        ></span
                      >
                      <span class="block break-words text-body-sm text-ink-secondary"
                        >{{ item.buildingMatch ? '负责该楼栋' : '跨楼栋支援' }} · 在岗 · {{ item.load }} /
                        {{ item.maxLoad }} 单</span
                      ></span
                    >
                    <input
                      v-model="selected"
                      type="radio"
                      name="dispatch-worker"
                      :value="item.workerId"
                      class="dispatch-radio accent-primary"
                    />
                  </label>
                </fieldset>
                <details class="dispatch-matches text-body-sm" :key="current.id">
                  <summary class="dispatch-summary rounded-control text-link focus-visible:shadow-focus">
                    <Icon icon="ph:caret-right" aria-hidden="true" />查看匹配依据
                  </summary>
                  <ul class="space-y-2 rounded-control bg-soft p-3 text-ink-secondary">
                    <li v-for="item in ranked" :key="item.workerId">
                      <strong>{{ item.name }} · {{ item.score }} 分</strong><br />余量 {{ item.capacityPoints }} 分 ·
                      {{ item.historicalRating ? '历史评分 ' + item.historicalRating : '暂无评分' }}（{{
                        item.ratingPoints
                      }}
                      分）
                    </li>
                  </ul>
                </details>
              </template>
              <AdminEmptyState v-else icon="ph:users" title="暂无合适维修工" />
            </div>
            <footer
              v-if="!checking && !candidateError"
              class="dispatch-footer"
              :class="{ 'dispatch-mobile-footer': mobileDetail }"
            >
              <span v-if="chosen && !mobileDetail" class="mr-auto text-body-sm text-ink-caption"
                >选中 {{ chosen.name }}</span
              >
              <el-button
                v-if="chosen"
                type="primary"
                class="dispatch-action"
                :loading="writing"
                @click="submit(chosen.workerId)"
                >派给{{ chosen.name }}</el-button
              >
              <el-button v-else type="primary" class="dispatch-action" :loading="writing" @click="submit()"
                >重试自动派单</el-button
              >
            </footer>
          </template>
          <p v-else-if="loading" role="status" class="p-6 text-center text-ink-secondary">正在读取工单…</p>
          <p v-else-if="targetError" role="alert" class="p-6 text-center text-ink-secondary">{{ targetError }}</p>
          <AdminEmptyState
            v-else-if="error"
            error
            icon="ph:cloud-slash"
            :title="mobileDetail ? error : '待派工单暂无法读取'"
            class="p-4"
          >
            <el-button v-if="mobileDetail" round @click="refresh()">重试</el-button>
          </AdminEmptyState>
          <AdminEmptyState
            v-else
            class="p-4"
            icon="ph:clipboard-text"
            :title="mobileDetail ? '该工单已不在当前待派队列' : '请选择待派工单'"
          />
        </section>
      </div>
      <section
        v-if="tab === 'approval' || tab === 'reassign'"
        :id="'dispatch-view-' + opsMode"
        role="tabpanel"
        :aria-labelledby="'dispatch-tab-' + opsMode"
      >
        <DispatchTaskOperations
          v-if="taskOps"
          :mode="opsMode"
          :wide="wide"
          :ticket="opTarget && isTicketId(queryTicket) ? queryTicket : undefined"
          :exact-request="exactRequest"
          :resolve-pending="route.query.view === 'handling'"
          :notice-key="operationNoticeKey"
          @approval="tab = 'approval'"
          @clear-target="clearOperationTarget"
          @opened="operationOpened"
          @changed="refreshApprovalCount"
          @saving="operationSaving = $event"
        />
        <p v-else class="p-4 text-ink-caption" :role="opsResolved ? 'alert' : 'status'">
          {{ opsResolved ? '当前服务不支持调度审批或改派。' : '正在检查调度能力…' }}
        </p>
      </section>
      <section
        v-show="tab === 'history' && !mobileDetail"
        id="dispatch-view-history"
        role="tabpanel"
        aria-labelledby="dispatch-tab-history"
        class="dispatch-card overflow-hidden"
      >
        <header class="border-b border-line p-4">
          <h2 class="text-title font-semibold">最近派单记录</h2>
        </header>
        <p v-if="historyError" role="alert" class="p-4">
          {{ historyError }} <el-button text @click="loadHistory">重试</el-button>
        </p>
        <p v-else-if="historyLoading" role="status" class="p-4 text-center text-ink-caption">正在读取记录…</p>
        <AdminEmptyState v-else-if="!recent.length" icon="ph:clipboard-text" title="暂无已派单记录" class="p-4" />
        <table v-else class="dispatch-history-table" aria-label="最近派单记录" role="table">
          <colgroup>
            <col class="history-col-ticket" />
            <col class="history-col-worker" />
            <col class="history-col-mode" />
            <col class="history-col-time" />
            <col class="history-col-action" />
          </colgroup>
          <thead role="rowgroup">
            <tr role="row">
              <th scope="col" role="columnheader">工单</th>
              <th scope="col" role="columnheader">维修工</th>
              <th scope="col" role="columnheader">派单方式</th>
              <th scope="col" role="columnheader">派单时间</th>
              <th scope="col" role="columnheader" class="text-right">操作</th>
            </tr>
          </thead>
          <tbody role="rowgroup">
            <template v-for="(row, index) in recent" :key="historyKey(row, index)">
              <tr class="history-record" role="row">
                <td class="history-ticket" role="cell">
                  <strong class="break-words font-semibold">{{ row.title }}</strong>
                </td>
                <td class="history-worker" role="cell">
                  <div class="flex min-w-0 items-center gap-2">
                    <UserAvatar class="dispatch-history-avatar" :name="row.workerName" :identity="row.workerName" />
                    <span class="min-w-0 break-words">{{ row.workerName }}</span>
                  </div>
                </td>
                <td class="history-mode" role="cell">
                  <el-tag round disable-transitions :type="row.mode === 'AUTO' ? 'info' : 'primary'">
                    {{
                      row.source === 'SLA_REASSIGNMENT' ? '超时自动改派' : row.mode === 'AUTO' ? '自动派单' : '手动派单'
                    }}
                  </el-tag>
                </td>
                <td class="history-time text-body-sm text-ink-caption" role="cell">
                  <time :datetime="row.createdAt">{{ formatTime(row.createdAt) }}</time>
                </td>
                <td class="history-action" role="cell">
                  <button
                    type="button"
                    class="history-expand text-link"
                    :aria-expanded="expandedHistory === historyKey(row, index)"
                    :aria-controls="'dispatch-history-detail-' + index"
                    :aria-label="
                      (expandedHistory === historyKey(row, index) ? '收起详情' : '查看详情') + '：' + row.title
                    "
                    @click="toggleHistory(row, index)"
                  >
                    {{ expandedHistory === historyKey(row, index) ? '收起详情' : '查看详情' }}
                    <Icon
                      icon="ph:caret-right"
                      :class="{ 'rotate-90': expandedHistory === historyKey(row, index) }"
                      aria-hidden="true"
                    />
                  </button>
                </td>
              </tr>
              <tr
                v-if="expandedHistory === historyKey(row, index)"
                :id="'dispatch-history-detail-' + index"
                class="history-detail-row"
                role="row"
              >
                <td colspan="5" role="cell">
                  <div class="history-detail">
                    <div class="history-score">
                      <h3>匹配依据</h3>
                      <strong class="text-link">{{ row.score }} 分</strong>
                    </div>
                    <ul v-if="historyReasons(row).length" class="history-reasons text-body-sm text-ink-secondary">
                      <li
                        v-for="(reason, reasonIndex) in historyReasons(row)"
                        :key="reasonIndex"
                        class="history-reason"
                      >
                        {{ reason }}
                      </li>
                    </ul>
                    <p v-else class="text-body-sm text-ink-caption">暂无匹配依据</p>
                  </div>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </section>
    </div>
  </AdminPage>
</template>

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>
<style scoped>
.dispatch-grid {
  display: grid;
  gap: var(--bx-space-4);
  align-items: start;
}
@media (width >= 1024px) {
  .dispatch-grid {
    grid-template-columns: minmax(0, 1.12fr) minmax(0, 1fr);
  }
}
.dispatch-grid-empty {
  align-items: stretch;
}
.dispatch-grid-empty > section {
  display: flex;
  flex-direction: column;
}
.dispatch-card {
  background: var(--bx-color-surface);
  border: 1px solid var(--bx-border-default);
  border-radius: var(--bx-radius-table);
}
/* Reuse the directory table header, dividers and row hover; history rows are denser. */
.dispatch-history-table {
  table-layout: fixed;
}
.history-col-ticket {
  width: 31%;
}
.history-col-worker {
  width: 22%;
}
.history-col-mode {
  width: 14%;
}
.history-col-time {
  width: 20%;
}
.history-col-action {
  width: 13%;
}
.dispatch-history-table th:first-child,
.history-ticket {
  padding-inline-start: var(--bx-space-4);
}
.dispatch-history-table th,
.dispatch-history-table td {
  padding-block: var(--bx-space-2);
}
.dispatch-history-table .history-record td {
  height: var(--bx-size-tool);
}
.dispatch-history-avatar {
  width: var(--bx-space-8);
  height: var(--bx-space-8);
  font-size: var(--bx-text-13);
}
.history-action {
  text-align: right;
}
.history-expand {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--bx-space-1);
  min-height: var(--bx-size-control);
  white-space: nowrap;
  font-size: var(--bx-text-13);
}
.history-expand:focus-visible {
  border-radius: var(--bx-radius-control);
  box-shadow: var(--bx-shadow-focus);
}
.history-detail-row td {
  height: auto;
  padding: var(--bx-space-2) var(--bx-space-4);
  background: var(--bx-color-row-hover);
}
.history-detail {
  display: grid;
  grid-template-columns: minmax(0, 9rem) minmax(0, 1fr);
  align-items: center;
  gap: var(--bx-space-4);
}
.history-score {
  display: grid;
  gap: var(--bx-space-1);
}
.history-score h3 {
  color: var(--bx-text-caption);
  font-size: var(--bx-text-13);
  font-weight: var(--bx-font-regular);
}
.history-score strong {
  font-size: var(--bx-text-18);
  font-weight: var(--bx-font-semibold);
  white-space: nowrap;
}
.history-reasons {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 8.125rem), 8.125rem));
  align-items: center;
  gap: var(--bx-space-2) var(--bx-space-8);
  max-width: 44rem;
  min-width: 0;
}
.history-reason {
  display: inline-flex;
  align-items: center;
  min-block-size: var(--bx-space-8);
  max-width: 100%;
  padding: var(--bx-space-1) var(--bx-space-3);
  border: 1px solid var(--bx-border-default);
  border-radius: var(--bx-radius-md);
  background: var(--bx-color-surface);
  overflow-wrap: anywhere;
}
@media (width >= 1024px) {
  .history-reason {
    min-block-size: 2.125rem;
    justify-content: center;
    text-align: center;
  }
}
@media (width < 1024px) {
  .dispatch-history-table,
  .dispatch-history-table tbody {
    display: block;
  }
  .dispatch-history-table colgroup {
    display: none;
  }
  .dispatch-history-table thead {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
    white-space: nowrap;
  }
  .history-record {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    grid-template-areas: 'ticket action' 'worker mode' 'time time';
    align-items: center;
    gap: var(--bx-space-1) var(--bx-space-3);
    padding: var(--bx-space-3) var(--bx-space-4);
    border-top: 1px solid var(--bx-border-divider);
  }
  .dispatch-history-table .history-record td {
    min-width: 0;
    height: auto;
    padding: 0;
    border: 0;
  }
  .history-ticket {
    grid-area: ticket;
  }
  .history-worker {
    grid-area: worker;
  }
  .history-mode {
    grid-area: mode;
    justify-self: end;
  }
  .history-time {
    grid-area: time;
  }
  .history-action {
    grid-area: action;
  }
  .history-expand {
    min-height: var(--bx-size-touch);
  }
  .history-detail-row,
  .history-detail-row td {
    display: block;
  }
  .history-detail-row td {
    border: 0;
  }
  .history-detail {
    grid-template-columns: minmax(0, 4.75rem) minmax(0, 1fr);
    align-items: start;
    gap: var(--bx-space-2);
  }
  .history-reasons {
    display: flex;
    flex-wrap: wrap;
    gap: var(--bx-space-2);
  }
  .history-reason {
    padding-inline: var(--bx-space-2);
  }
}
.dispatch-action {
  min-block-size: var(--bx-size-control);
}
.dispatch-row:focus-visible,
.dispatch-back:focus-visible {
  box-shadow: var(--bx-shadow-focus);
}
.dispatch-icon {
  inline-size: var(--bx-size-control);
  block-size: var(--bx-size-control);
  padding: 0;
}
.segments.dispatch-segments {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.segments.dispatch-segments-expanded {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
@media (width < 480px) {
  .segments.dispatch-segments-expanded {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
.dispatch-segments button {
  white-space: nowrap;
}
.dispatch-segments button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.tab-count {
  display: inline-block;
  min-inline-size: 3ch;
  text-align: center;
  font-variant-numeric: tabular-nums;
}
.dispatch-row {
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
  width: 100%;
  min-block-size: var(--bx-size-touch);
  text-align: start;
  padding: var(--bx-space-3);
  border-inline-start: var(--bx-space-1) solid transparent;
}
.dispatch-row:hover {
  background: var(--bx-color-row-hover);
}
.dispatch-row[aria-current='true'] {
  border-inline-start-color: var(--bx-color-primary);
  background: var(--bx-color-row-selected);
}
.dispatch-candidate {
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
  padding: var(--bx-space-3);
  cursor: pointer;
  border: 1px solid var(--bx-border-default);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
}
.dispatch-candidate:focus-within {
  box-shadow: var(--bx-shadow-focus);
}
.dispatch-candidate.is-chosen {
  border-color: var(--bx-color-primary);
  background: var(--bx-color-row-selected);
}
.dispatch-radio {
  flex: none;
  inline-size: var(--bx-space-4);
  block-size: var(--bx-space-4);
}
.dispatch-summary {
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
  min-block-size: var(--bx-size-control);
  width: fit-content;
  cursor: pointer;
  list-style: none;
}
.dispatch-summary::-webkit-details-marker {
  display: none;
}
.dispatch-matches[open] .dispatch-summary svg {
  transform: rotate(90deg);
}
.dispatch-back {
  display: inline-flex;
  align-items: center;
  gap: var(--bx-space-1);
  min-block-size: var(--bx-size-touch);
  color: var(--bx-color-link);
}
.dispatch-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--bx-space-2);
  padding: var(--bx-space-3) var(--bx-space-4);
  border-top: 1px solid var(--bx-border-default);
}
.dispatch-mobile-footer {
  position: sticky;
  inset-block-end: env(safe-area-inset-bottom);
  background: var(--bx-color-bg);
  padding-inline: 0;
  padding-bottom: var(--bx-space-3);
}
.dispatch-mobile-footer :deep(.el-button) {
  inline-size: 100%;
  min-block-size: var(--bx-size-touch);
}
@media (width < 768px) {
  .dispatch-icon {
    inline-size: var(--bx-size-touch);
  }
  .dispatch-segments button {
    min-block-size: var(--bx-size-touch);
  }
  .dispatch-row > svg:last-child {
    display: none;
  }
}
</style>
