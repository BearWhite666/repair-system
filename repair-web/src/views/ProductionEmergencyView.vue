<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { ElMessage } from 'element-plus'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import AdminPage from '@/components/AdminPage.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import { useNotificationStore, type NoticeOpenTarget } from '@/stores/notifications'
import {
  productionIncidents,
  productionReview,
  productionAct,
  productionPhoto,
  handoverTargets,
  phaseNames,
  dutyNames,
  type ProductionIncident,
  type ProductionReview,
  type ProductionPhoto,
  type DutyWorker,
} from '@/api/productionEmergencies'
import { formatTime } from '@/api/progress'
import type { ApiError } from '@/api/http'
import { errorNotice, showBusinessErrorNotice } from '@/diagnostics/clientErrors'

const route = useRoute(),
  router = useRouter(),
  auth = useAuthStore()
const noticeStore = useNotificationStore()
const profile = useProfileStore()
const admin = computed(() => auth.user?.roles.includes('ADMIN') === true)
const phoneMedia = window.matchMedia('(max-width: 767px)')
const dutyMobile = ref(phoneMedia.matches)
const updateDutyViewport = () => {
  dutyMobile.value = phoneMedia.matches
}
onMounted(() => phoneMedia.addEventListener('change', updateDutyViewport))
onUnmounted(() => phoneMedia.removeEventListener('change', updateDutyViewport))
const page = ref(1),
  rows = ref<ProductionIncident[]>([]),
  data = ref<ProductionReview>()
const selected = computed(() => (typeof route.query.event === 'string' ? route.query.event : ''))
const current = computed(() => data.value?.incident)
const adminUnclaimed = computed(() => {
  const row = current.value
  return admin.value && row?.dutyState === 'UNCLAIMED' && activeIncident(row)
})
const workerUnclaimed = computed(
  () => !admin.value && auth.user?.roles.includes('WORKER') === true && current.value?.dutyState === 'UNCLAIMED',
)
const backupWaiting = computed(() => {
  const row = current.value
  return row?.dutyState === 'BACKUP' && activeIncident(row)
})
const error = ref(''),
  listReady = ref(false),
  loading = ref(false),
  busy = ref(false)
const activeIncident = (row: ProductionIncident) => ['ROUTING', 'REVIEW', 'ALERT'].includes(row.phase)
// 同一事件在持续轮询中不重复弹出；切换事件、恢复或离开时关闭旧提醒。
const notificationFailure = computed(() => {
  const row = current.value
  return row && activeIncident(row) && row.notificationFailed ? row.id : undefined
})
watch(notificationFailure, (id, _, onCleanup) => {
  if (!id) return
  onCleanup(showBusinessErrorNotice('通知投递异常', `险情 #${id}，请直接联系值班人员。`))
})
const canReview = (row: ProductionIncident) =>
  (row.phase === 'REVIEW' || (row.phase === 'ALERT' && !row.confirmed)) && row.actions.includes('review')
const waiting = (row: ProductionIncident) => row.phase === 'ALERT' && row.confirmed === true
const reviewRows = computed(() => rows.value.filter(canReview))
const waitingRows = computed(() => rows.value.filter(waiting))
const groups = computed(() => [
  { title: '待我核查', rows: reviewRows.value },
  { title: '其他在办险情', rows: rows.value.filter((row) => activeIncident(row) && !canReview(row) && !waiting(row)) },
  { title: '等待维修完成', rows: waitingRows.value },
])
const clock = ref(Date.now())
let request = 0,
  offset = 0,
  poll = 0,
  seconds = 0
const expanded = ref(false)
const showOriginal = ref(false)
const detailHeading = ref<HTMLElement>()
const listHeading = ref<HTMLElement>()
const photos = ref<(ProductionPhoto & { src?: string; failed?: boolean })[]>([])
const previewIndex = ref<number>()
let photoTrigger: HTMLElement | undefined
const legacyPhotoIds = computed(() => new Set(data.value?.photos?.map(({ id }) => id) ?? []))
const legacyPhotos = computed(() => photos.value.filter(({ id }) => legacyPhotoIds.value.has(id)))
const allPhotoFiles = computed(() => [
  ...(data.value?.photos ?? []),
  ...(data.value?.reports?.flatMap((report) => report.photos) ?? []),
])
const photoKey = computed(() => JSON.stringify(allPhotoFiles.value.map(({ id }) => id)))
const photoSources = computed(() => new Map(photos.value.map((photo) => [photo.id, photo])))

watch(photoKey, (_, __, onCleanup) => {
  const files = allPhotoFiles.value
  const urls: string[] = []
  let active = true
  onCleanup(() => {
    active = false
    urls.forEach((url) => URL.revokeObjectURL(url))
  })
  photos.value = files.map((file) => ({ ...file }))
  files.forEach(async (file, index) => {
    try {
      const blob = await productionPhoto(file.id)
      if (!active) return
      const src = URL.createObjectURL(blob)
      urls.push(src)
      photos.value[index] = { ...file, src }
    } catch {
      if (active) photos.value[index] = { ...file, failed: true }
    }
  })
})
const previewPhotos = computed(() => photos.value.flatMap((photo) => (photo.src ? [photo.src] : [])))
watch(
  () => current.value?.id,
  () => {
    expanded.value = false
    showOriginal.value = false
    previewIndex.value = undefined
  },
)
function openPhoto(src: string, event: MouseEvent) {
  photoTrigger = event.currentTarget as HTMLElement
  previewIndex.value = previewPhotos.value.indexOf(src)
}
function openReportPhoto(id: string, event: MouseEvent) {
  const src = photoSources.value.get(id)?.src
  if (src) openPhoto(src, event)
}
function closePhoto() {
  previewIndex.value = undefined
  photoTrigger?.focus({ preventScroll: true })
  photoTrigger = undefined
}
function verdict(row: ProductionIncident) {
  if (waiting(row)) return '已确认险情'
  if (canReview(row)) return '待核查'
  return phaseNames[row.phase]
}
function locationOf(building?: string | null, room?: string | null) {
  return [building, room].filter(Boolean).join(' · ')
}
const detailLocation = computed(() => locationOf(data.value?.ticket.building, data.value?.ticket.room))
function rowTitle(row: ProductionIncident) {
  return locationOf(row.building, row.room) || `事件 #${row.id}`
}
function shortTime(value?: string | null) {
  if (!value || !Number.isFinite(Date.parse(value))) return ''
  const formatted = formatTime(value)
  return formatted.startsWith('今天 ') ? formatted.slice(3) : formatted
}
const actionLabels: Record<string, string> = {
  REGISTER: '紧急登记',
  ASSIGNED: '已派单',
  CLASSIFY: '分流结果',
  UNDETERMINED: '转人工核查',
  SUPPLEMENT: '现场新增信息',
  CLAIM: '接管事件',
  ESCALATE: '主岗转备岗',
  UNCLAIMED: '无人接管',
  SHIFT_CHANGE: '换班转接',
  CLAIMANT_INVALID: '接管人员资格失效',
  REMIND: '持续提醒',
  HANDOVER: '明确交接',
  CORRECT: '纠正误判',
  CLEAR: '已排除险情',
  CONFIRM: '已确认险情',
  RESOLVE: '手动解除告警',
  REPAIR_RESOLVE: '维修完成，现场危险已消除',
  REPAIR_FOLLOWUP: '维修完成，险情仍未解除',
  CLOSE_WITH_REPAIR: '随工单完工关闭',
  RECONCILE_REPAIR_CLOSED: '随工单完工关闭',
}
const records = computed(() => {
  const result = data.value
  if (!result) return []
  const list = result.history.map((entry) => ({ ...entry, key: String(entry.version), actorName: '', repeatCount: 1 }))
  if (waiting(result.incident) && result.ticket.assignedAt) {
    list.push({
      key: 'assigned',
      version: 0,
      action: 'ASSIGNED',
      at: result.ticket.assignedAt,
      reason: '',
      actor: null,
      actorName: result.ticket.assigneeName ? '维修工 ' + result.ticket.assigneeName : '',
      repeatCount: 1,
    })
  }
  list.sort((a, b) => Date.parse(b.at) - Date.parse(a.at) || b.version - a.version)
  // 同一段自动提醒仅展示最近一条及总次数；不改变后台审计或实际通知。
  return list.reduce<typeof list>((merged, entry) => {
    const previous = merged[merged.length - 1]
    if (
      entry.action === 'REMIND' &&
      previous?.action === 'REMIND' &&
      entry.reason === previous.reason &&
      entry.actor === previous.actor
    ) {
      previous.repeatCount++
    } else {
      merged.push(entry)
    }
    return merged
  }, [])
})
const choices = {
  NORMAL: ['排除险情', '排除后，工单将按原提交时间进入普通派单队列，并从险情列表移除。'],
  HAZARD: ['确认险情', '确认后，工单将优先排队，并移至「等待维修完成」。'],
  CORRECT: ['纠正误判', '撤回尚未执行的优先资格并转人工核查，已派负责人不变。'],
  RESOLVED: ['手动解除告警', '仅在独立确认现场危险已消除时使用，维修状态保持不变。'],
  HANDOVER: ['明确交接', '将责任交给另一名启用维修工，由对方明确确认接管。'],
}
type Choice = keyof typeof choices
const pending = ref<{ id: string; version: number; choice: Choice }>()
const optionalRemark = (choice: Choice) => choice === 'NORMAL' || choice === 'HAZARD'
const reviewDialog = computed(() => pending.value && optionalRemark(pending.value.choice))
const decisionHint = computed(() => {
  const choice = pending.value?.choice
  if (!choice) return ''
  if (data.value?.ticket.status && data.value.ticket.status !== 'PENDING') {
    if (choice === 'NORMAL') return '排除后，险情将从列表移除，工单保留当前维修进度。'
    if (choice === 'HAZARD') return '确认后，险情将移至「等待维修完成」，工单保留当前维修进度。'
  }
  return choices[choice][1]
})
const reason = ref(''),
  receiver = ref(''),
  dialogError = ref(''),
  targets = ref<DutyWorker[]>([])
const targetLoading = ref(false),
  dialogAlert = ref<HTMLElement>()
const drafts = new Map<string, { reason: string; receiver: string }>()
const targetOptions = computed(() => targets.value.map((person) => ({ value: person.id, label: person.name })))
function owner(row: ProductionIncident) {
  if (!row.owner) return '暂无负责人'
  return row.ownerName || '账号 ' + row.owner
}
function claimStateLabel(row: ProductionIncident) {
  if (row.dutyState === 'PRIMARY' && row.deadline && Date.parse(row.deadline) <= clock.value) return '主岗等待已超时'
  return dutyNames[row.dutyState]
}
function claimableLabel(row: ProductionIncident) {
  if (row.claimableCount === 0) return '暂无可接管值班人员'
  if (row.claimableCount === 1) return '当前有 1 名有效值班人员可接管'
  if (row.claimableCount === 2) return '当班主岗和备岗均可接管'
  return '接管资格以当前值班安排为准'
}
function remaining(row: ProductionIncident) {
  if (!row.deadline) return dutyNames[row.dutyState]
  const delta = Math.ceil((Date.parse(row.deadline) - clock.value) / 1000)
  const n = Math.abs(delta)
  return (
    (delta <= 0 ? '已逾期 ' : '') + String(Math.floor(n / 60)).padStart(2, '0') + ':' + String(n % 60).padStart(2, '0')
  )
}
function repairStatus(status?: string | null, jobState?: string | null) {
  if (status === 'PENDING_CONFIRM' || status === 'COMPLETED') return '维修已完成'
  if (status === 'PROCESSING' || status === 'IN_PROGRESS') return '维修中'
  if (status === 'ASSIGNED') return '已派单'
  if (jobState === 'FAILED') return '派单失败'
  return '优先排队中'
}
const original = computed(() => data.value?.ticket.description?.trim() || data.value?.descriptions[0] || '')
const supplements = computed(() => {
  const reports =
    data.value?.reports ??
    (data.value?.descriptions ?? []).map((description) => ({
      description,
      createdAt: '',
      photos: [],
    }))
  const first = reports[0]
  return first?.description.trim() === original.value.trim() && !first.photos.length ? reports.slice(1) : reports
})
const moreActions = computed(
  () =>
    current.value?.actions.filter(
      (action) =>
        action === 'correct' || action === 'handover' || (action === 'review' && current.value?.phase === 'ALERT'),
    ) ?? [],
)
const repairActive = computed(() =>
  ['ASSIGNED', 'PROCESSING', 'IN_PROGRESS', 'PENDING_CONFIRM', 'COMPLETED'].includes(data.value?.ticket.status ?? ''),
)
const repairStepLabel = computed(() => {
  const status = data.value?.ticket.status
  if (status === 'ASSIGNED') return '已派单'
  if (status === 'PENDING_CONFIRM' || status === 'COMPLETED') return '维修已完成'
  return repairActive.value ? '维修中' : '待维修'
})
async function refresh(noticeIntent?: NoticeOpenTarget) {
  const run = ++request
  loading.value = true
  let listLoaded = false
  try {
    const list = await productionIncidents(page.value, !admin.value)
    if (run !== request) return
    rows.value = list
    listReady.value = true
    listLoaded = true
    const first = reviewRows.value[0] || groups.value[1].rows[0] || waitingRows.value[0]
    const id = selected.value || list.find((row) => row.id === current.value?.id)?.id || first?.id
    if (!id) {
      data.value = undefined
      error.value = ''
      return
    }
    const result = await productionReview(id)
    if (run !== request) return
    data.value = result
    offset = Date.parse(result.serverTime) - Date.now()
    clock.value = Date.now() + offset
    error.value = ''
    if (String(result.incident.id) === id && selected.value === id)
      void noticeStore.authorizedTargetRead(noticeIntent, id)
  } catch (e) {
    if (run !== request) return
    data.value = undefined
    if (!listLoaded) {
      rows.value = []
      listReady.value = false
    }
    error.value =
      (e as ApiError).code === 40301 ? '当前无权查看该事件。可能已换班或结案，请返回事件列表。' : (e as Error).message
  } finally {
    if (run === request) loading.value = false
  }
}
let selecting = false
async function select(id?: string) {
  selecting = true
  try {
    ++request
    data.value = undefined
    await router.replace({ query: id ? { event: id } : {} })
    await refresh()
  } finally {
    selecting = false
  }
  await nextTick()
  if (id) detailHeading.value?.focus({ preventScroll: true })
  else if (window.matchMedia('(max-width: 1023px)').matches) listHeading.value?.focus({ preventScroll: true })
}
function paginate(delta: number) {
  page.value += delta
  void select()
}
watch(selected, () => {
  if (selecting) return
  if (data.value?.incident.id === selected.value) return
  data.value = undefined
  if (!busy.value) void refresh()
})
watch(
  () => noticeStore.openNoticeTarget,
  (target) => {
    if (target?.name !== route.name || target?.id !== selected.value || busy.value) return
    data.value = undefined
    void refresh(target)
  },
)
async function openDecision(choice: Choice) {
  if (!current.value) return
  const { id, version } = current.value
  pending.value = { id, version, choice }
  const draft = drafts.get(id + choice)
  reason.value = draft?.reason || ''
  receiver.value = draft?.receiver || ''
  dialogError.value = ''
  if (choice === 'HANDOVER') {
    targetLoading.value = true
    targets.value = []
    try {
      targets.value = await handoverTargets(id)
    } catch (e) {
      dialogError.value = (e as Error).message
    } finally {
      targetLoading.value = false
    }
  }
}
function closeDecision() {
  if (pending.value)
    drafts.set(pending.value.id + pending.value.choice, { reason: reason.value, receiver: receiver.value })
  pending.value = undefined
}
async function perform(claim = false) {
  if (busy.value || !current.value) return
  const task = pending.value
  if (
    !claim &&
    (!task || (!optionalRemark(task.choice) && !reason.value.trim()) || (task.choice === 'HANDOVER' && !receiver.value))
  )
    return
  busy.value = true
  dialogError.value = ''
  let navigated = false
  try {
    if (claim) {
      await productionAct(current.value.id, current.value.version, 'claim')
      ElMessage.success('已接管险情，此操作不代表维修接单。')
    } else if (task) {
      const action = task.choice === 'CORRECT' ? 'correct' : task.choice === 'HANDOVER' ? 'handover' : 'review'
      await productionAct(task.id, task.version, action, reason.value.trim(), task.choice, receiver.value)
      ElMessage.success(
        task.choice === 'HAZARD' ? '已确认险情' : task.choice === 'NORMAL' ? '已排除险情' : '处理结果已记录',
      )
      drafts.delete(task.id + task.choice)
      pending.value = undefined
      if (optionalRemark(task.choice)) {
        const next = reviewRows.value.find((row) => row.id !== task.id)
        navigated = true
        await select(next?.id ?? (task.choice === 'HAZARD' ? task.id : undefined))
        return
      }
    }
  } catch (e) {
    if ((e as ApiError).code === 40901 || (e as ApiError).code === 40301) {
      closeDecision()
      data.value = undefined
      showBusinessErrorNotice('操作未提交', '事件已变化或责任已转移，请核对最新状态。')
    } else if (task) {
      dialogError.value = (e as Error).message
      await nextTick()
      dialogAlert.value?.focus()
    } else if (!errorNotice.value) showBusinessErrorNotice('操作未完成', (e as Error).message)
  } finally {
    if (!navigated) await refresh()
    busy.value = false
  }
}
onMounted(() => {
  void refresh()
  poll = window.setInterval(() => {
    if (!busy.value && !document.hidden) void refresh()
  }, 4000)
  seconds = window.setInterval(() => {
    clock.value = Date.now() + offset
  }, 1000)
})
onUnmounted(() => {
  ++request
  window.clearInterval(poll)
  window.clearInterval(seconds)
})
</script>

<template>
  <AdminPage
    :count="listReady ? rows.length : undefined"
    count-label="本页险情"
    :title="admin ? '险情处理' : '险情值班'"
    class="emergency-page"
    :class="{ 'decision-open': pending }"
  >
    <template #actions>
      <div v-if="dutyMobile && !admin && profile.supported" class="mobile-duty-header-refresh">
        <button class="mobile-duty-refresh" type="button" :disabled="busy" @click="refresh()">
          <Icon icon="ph:arrow-counter-clockwise" aria-hidden="true" />刷新
        </button>
      </div>
      <el-button v-else round type="primary" :disabled="busy" @click="refresh()">
        <Icon icon="ph:arrow-counter-clockwise" aria-hidden="true" />刷新
      </el-button>
    </template>
    <div class="emergency-workspace grid gap-4 lg:grid-cols-[minmax(0,35.5%)_minmax(0,1fr)] lg:gap-5">
      <section
        aria-label="险情列表"
        class="min-w-0 flex-col rounded-table border border-line bg-surface p-2 md:p-3"
        :class="selected ? 'hidden lg:flex' : 'flex'"
      >
        <template v-for="(group, index) in groups" :key="group.title">
          <div
            v-if="index !== 1 || group.rows.length || !admin"
            class="emergency-group flex flex-col py-4 lg:py-6"
            :class="{ 'border-t border-line': index > 0, grow: !group.rows.length }"
          >
            <h2
              :ref="index === 0 ? (el) => (listHeading = el as HTMLElement) : undefined"
              tabindex="-1"
              class="mb-3 flex items-center gap-3 px-3 text-title font-semibold"
            >
              {{ group.title }} <span>{{ group.rows.length }}</span>
            </h2>
            <button
              v-for="row in group.rows"
              :key="row.id"
              type="button"
              :data-group="index"
              class="emergency-row grid w-full grid-cols-[auto_minmax(0,1fr)_auto] items-start gap-3 rounded-lg border-l-4 px-3 py-3 text-left lg:gap-4 lg:px-4 lg:py-4"
              :class="
                current?.id === row.id ? 'border-l-primary bg-primary-subtle' : 'border-transparent hover:bg-row-hover'
              "
              :aria-label="locationOf(row.building, row.room) ? rowTitle(row) + ' · 事件 #' + row.id : rowTitle(row)"
              :aria-pressed="current?.id === row.id"
              :disabled="busy"
              @click="select(row.id)"
            >
              <Icon
                :icon="
                  waiting(row)
                    ? dutyMobile && !admin && profile.supported
                      ? 'ph:wrench'
                      : 'ph:check-circle'
                    : canReview(row) && dutyMobile && !admin && profile.supported
                      ? 'ph:warning'
                      : row.phase === 'ALERT' && !canReview(row)
                        ? 'ph:warning-circle'
                        : 'ph:clock'
                "
                aria-hidden="true"
                class="mobile-emergency-icon size-5"
                :class="waiting(row) ? 'text-success-fg' : 'text-warning-fg'"
              />
              <span class="mobile-emergency-copy min-w-0">
                <strong class="block break-words text-body font-semibold">{{ rowTitle(row) }}</strong>
                <span v-if="waiting(row)" class="mobile-emergency-wait-state text-body text-ink-secondary">
                  <span class="mobile-emergency-confirmed text-success-fg">已确认险情</span
                  ><span class="mobile-emergency-confirmed"> · </span>
                  {{ repairStatus(row.ticketStatus, row.jobState) }}
                </span>
                <span v-else class="line-clamp-1 text-body-sm text-ink-secondary">
                  {{ row.descriptionExcerpt || row.aiSummary || verdict(row) }}
                </span>
                <span v-if="canReview(row)" class="mobile-emergency-review-hint hidden">待核查</span>
                <span
                  v-if="row.dutyState === 'UNCLAIMED' || row.actions.includes('claim') || row.notificationFailed"
                  class="mobile-emergency-claim-state block text-body-sm text-danger-fg"
                >
                  {{
                    row.dutyState === 'UNCLAIMED' || row.actions.includes('claim')
                      ? claimStateLabel(row)
                      : '通知投递异常'
                  }}
                </span>
              </span>
              <time
                v-if="row.createdAt"
                :datetime="row.createdAt"
                class="mobile-emergency-time pt-1 text-body-sm text-ink-secondary"
              >
                {{ shortTime(row.createdAt) }}
              </time>
              <span class="mobile-emergency-details hidden"
                ><span v-if="index === 0">查看详情</span><Icon v-else icon="ph:caret-right" aria-hidden="true"
              /></span>
            </button>
            <AdminEmptyState
              v-if="
                !group.rows.length &&
                listReady &&
                !error &&
                (admin || !dutyMobile || !profile.supported || !rows.length)
              "
              class="mobile-emergency-empty"
              :icon="index === 0 ? 'ph:clipboard-text' : 'ph:tray'"
              :title="index === 0 ? '暂无待核查险情' : '暂无等待维修完成的险情'"
            />
            <p v-else-if="!group.rows.length && listReady && !error" class="mobile-emergency-empty-note">
              {{ index === 0 ? '暂无待核查险情' : index === 1 ? '暂无其他在办险情' : '暂无等待维修完成的险情' }}
            </p>
            <AppSkeleton v-else-if="!group.rows.length && loading" variant="list" :rows="2" label="正在加载…" />
          </div>
        </template>
        <AdminEmptyState
          v-if="error && !selected && !rows.length"
          error
          icon="ph:cloud-slash"
          :title="error"
          class="p-4"
        >
          <el-button round @click="refresh()">重试</el-button>
        </AdminEmptyState>
        <p v-else-if="error && !selected" role="alert" class="p-3 text-body-sm text-ink-secondary">
          {{ error }} <el-button text @click="refresh()">重试</el-button>
        </p>
        <div v-if="page > 1 || rows.length === 50" class="flex items-center justify-between border-t border-line py-3">
          <el-button :disabled="busy || page === 1" @click="paginate(-1)">上一页</el-button>{{ page }}
          <el-button :disabled="busy || rows.length < 50" @click="paginate(1)">下一页</el-button>
        </div>
      </section>

      <section
        aria-label="险情详情"
        class="min-w-0 flex-col rounded-table border border-line bg-surface p-4 md:p-6"
        :class="{ 'hidden lg:flex': !selected, flex: selected && !data && !error }"
      >
        <button
          v-if="selected"
          type="button"
          class="mb-3 min-h-touch text-link lg:hidden"
          :disabled="busy"
          @click="select()"
        >
          返回事件列表
        </button>
        <AdminEmptyState v-if="error" error icon="ph:cloud-slash" :title="error">
          <el-button round @click="refresh()">重试</el-button>
          <el-button v-if="selected" text @click="select()">返回列表</el-button>
        </AdminEmptyState>
        <template v-else-if="data && current">
          <div class="mb-4 lg:mb-5">
            <div class="flex flex-wrap items-center gap-3">
              <h2 ref="detailHeading" tabindex="-1" class="min-w-0 break-words text-title font-semibold">
                {{ detailLocation || '事件 #' + current.id }}
              </h2>
              <span
                class="inline-flex items-center gap-1 rounded-lg px-2 py-1 text-body-sm font-semibold"
                :class="
                  waiting(current)
                    ? 'bg-success-bg text-success-fg'
                    : activeIncident(current)
                      ? 'bg-warning-bg text-warning-fg'
                      : 'bg-surface-sunken text-ink-secondary'
                "
              >
                <Icon v-if="waiting(current)" icon="ph:check-circle" aria-hidden="true" class="size-5" />
                {{ verdict(current) }}
              </span>
              <el-tooltip v-if="adminUnclaimed" :trigger="['hover', 'focus']" placement="bottom-start">
                <template #content>
                  <p>
                    当前提醒对象：{{ owner(current) }}<span v-if="current.deadline"> · {{ remaining(current) }}</span>
                  </p>
                  <p>{{ claimableLabel(current) }} · 持续提醒管理员</p>
                  <p v-if="current.actions.includes('claim')">接管告警不等于维修接单，不占用派单容量。</p>
                </template>
                <span
                  tabindex="0"
                  class="inline-flex items-center gap-1 rounded-lg bg-danger-bg px-2 py-1 text-body-sm font-semibold text-danger-fg focus-visible:shadow-focus"
                >
                  {{ claimStateLabel(current) }}<Icon icon="ph:info" aria-hidden="true" />
                </span>
              </el-tooltip>
              <el-button
                v-if="(adminUnclaimed || workerUnclaimed || backupWaiting) && current.actions.includes('claim')"
                class="ml-auto shrink-0"
                round
                type="primary"
                :disabled="busy"
                @click="perform(true)"
              >
                接管事件
              </el-button>
            </div>
            <p class="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-body-sm text-ink-secondary">
              <span>{{ data.ticket.category }}</span><span aria-hidden="true">/</span>
              <span>工单 {{ data.ticket.ticketNo }}</span
              ><span aria-hidden="true">/</span>
              <time :datetime="data.ticket.createdAt">{{ formatTime(data.ticket.createdAt) }}</time>
            </p>
          </div>

          <div v-if="waiting(current)" class="mb-4 rounded-xl bg-primary-subtle p-4 lg:mb-5 lg:p-5">
            <h3 class="flex items-center gap-2 text-title font-semibold text-link">
              <Icon icon="ph:wrench" aria-hidden="true" class="size-6 shrink-0" />等待维修完成
            </h3>
            <p class="mt-1 text-body text-ink-secondary">
              <template v-if="data.ticket.assigneeName">维修工 {{ data.ticket.assigneeName }} · </template>
              {{
                data.ticket.assignedAt
                  ? shortTime(data.ticket.assignedAt) + ' 已派单'
                  : repairStatus(data.ticket.status, data.ticket.jobState)
              }}
            </p>
            <ol class="emergency-steps my-3 grid grid-cols-3 text-center text-body-sm font-semibold">
              <li class="emergency-step complete">
                <span class="step-marker bg-success text-primary-on">
                  <Icon icon="ph:check" aria-hidden="true" class="size-4" />
                </span>
                险情已确认
              </li>
              <li
                class="emergency-step"
                :class="{ active: repairActive }"
                :aria-current="repairActive ? 'step' : undefined"
              >
                <span
                  class="step-marker"
                  :class="repairActive ? 'border-primary bg-primary text-primary-on' : 'border-line-strong bg-surface'"
                >
                  <span v-if="repairActive" class="size-2 rounded-full bg-current"></span>
                </span>
                {{ repairStepLabel }}
              </li>
              <li class="emergency-step text-ink-secondary">
                <span class="step-marker border-line-strong bg-surface"></span>
                险情关闭
              </li>
            </ol>
          </div>
          <div
            v-else
            class="mb-4 rounded-xl bg-primary-subtle p-4 lg:mb-5 lg:p-5"
            :class="{ 'border-l-4 border-primary': admin }"
          >
            <h3 class="flex flex-wrap items-center gap-2 text-title font-semibold text-link">
              <Icon icon="ph:sparkle-fill" aria-hidden="true" class="size-5" />AI 概述
              <span v-if="current.aiSummary && current.aiSummaryStale" class="text-body-sm font-medium text-warning-fg">
                生成后有补报，请核对最新现场信息
              </span>
            </h3>
            <p
              v-if="current.aiSummary"
              class="mt-2 whitespace-pre-wrap break-words font-semibold"
              :class="admin ? 'text-title' : 'text-title-sm'"
            >
              {{ current.aiSummary }}
            </p>
            <p v-else class="mt-1 text-body text-ink-secondary">暂无 AI 概述，请核对报修原文。</p>
          </div>

          <div
            v-if="
              activeIncident(current) &&
              !workerUnclaimed &&
              !adminUnclaimed &&
              !backupWaiting &&
              (current.actions.includes('claim') ||
                current.dutyState === 'UNCLAIMED' ||
                current.dutyState === 'BACKUP' ||
                (!canReview(current) && !waiting(current)))
            "
            class="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-lg p-3"
            :class="current.dutyState === 'UNCLAIMED' ? 'bg-danger-bg text-danger-fg' : 'bg-warning-bg text-warning-fg'"
          >
            <div>
              <strong>{{ claimStateLabel(current) }}</strong>
              <p class="text-body-sm">
                {{ current.claimant ? '接管人' : '当前提醒对象' }}：{{ owner(current)
                }}<span v-if="current.deadline"> · {{ remaining(current) }} </span>
              </p>
              <p v-if="current.dutyState === 'UNCLAIMED' || current.dutyState === 'BACKUP'" class="text-body-sm">
                {{ claimableLabel(current) }}<span v-if="current.dutyState === 'UNCLAIMED'"> · 持续提醒管理员</span>
              </p>
              <p v-if="current.actions.includes('claim')" class="text-body-sm">
                接管告警不等于维修接单，不占用派单容量。
              </p>
            </div>
            <el-button
              v-if="current.actions.includes('claim')"
              round
              type="primary"
              :disabled="busy"
              @click="perform(true)"
            >
              接管事件
            </el-button>
          </div>
          <div v-if="waiting(current)" class="mb-3">
            <div class="flex flex-wrap items-center justify-between gap-1">
              <h3 class="text-title font-semibold">险情概述</h3>
              <el-button text type="primary" :aria-expanded="showOriginal" @click="showOriginal = !showOriginal">
                {{ showOriginal ? '收起报修原文' : '查看报修原文' }}
                <Icon :icon="showOriginal ? 'ph:caret-up' : 'ph:caret-down'" aria-hidden="true" />
              </el-button>
            </div>
            <p class="whitespace-pre-wrap break-words text-body">
              {{
                (!current.aiSummaryStale && current.aiSummary) ||
                current.descriptionExcerpt ||
                original ||
                '暂无险情概述'
              }}
            </p>
          </div>
          <div v-if="!waiting(current) || showOriginal" class="mb-4 grid gap-3 lg:mb-5 lg:gap-5">
            <div>
              <h3 class="mb-1 text-body font-semibold text-ink-secondary">报修原文</h3>
              <p class="whitespace-pre-wrap break-words" :class="admin ? 'text-title-sm leading-relaxed' : 'text-body'">
                {{ original || '暂无报修原文' }}
              </p>
            </div>
            <div v-for="(report, index) in supplements" :key="index">
              <div class="mb-1 flex flex-wrap items-baseline gap-2">
                <h3 class="text-body font-semibold text-ink-secondary">现场补充</h3>
                <time v-if="report.createdAt" :datetime="report.createdAt" class="text-caption text-ink-caption">
                  {{ formatTime(report.createdAt) }}
                </time>
              </div>
              <p class="whitespace-pre-wrap break-words text-body">{{ report.description }}</p>
              <div v-if="report.photos.length" class="mt-2 grid grid-cols-2 gap-2" aria-label="本次现场照片">
                <div
                  v-for="photo in report.photos"
                  :key="photo.id"
                  class="aspect-[1.85] overflow-hidden rounded-lg bg-surface-sunken"
                >
                  <button
                    v-if="photoSources.get(photo.id)?.src"
                    type="button"
                    class="size-full"
                    :aria-label="'查看' + photo.name"
                    @click="openReportPhoto(photo.id, $event)"
                  >
                    <el-image :src="photoSources.get(photo.id)?.src" :alt="photo.name" fit="cover" class="size-full" />
                  </button>
                  <p
                    v-else-if="photoSources.get(photo.id)?.failed"
                    class="grid h-full place-items-center p-2 text-body-sm text-ink-caption"
                  >
                    图片加载失败
                  </p>
                  <AppSkeleton v-else class="h-full" variant="image" label="图片加载中…" />
                </div>
              </div>
            </div>
            <div v-if="legacyPhotos.length" class="grid grid-cols-2 gap-2" aria-label="现场图片">
              <div
                v-for="(photo, index) in legacyPhotos"
                :key="photo.id"
                class="aspect-[1.85] overflow-hidden rounded-lg bg-surface-sunken"
              >
                <button
                  v-if="photo.src"
                  type="button"
                  class="size-full"
                  :aria-label="'查看' + (photo.name || '现场图片 ' + (index + 1))"
                  @click="openPhoto(photo.src, $event)"
                >
                  <el-image
                    :src="photo.src"
                    :alt="photo.name || '现场图片 ' + (index + 1)"
                    fit="cover"
                    class="size-full"
                  />
                </button>
                <p v-else-if="photo.failed" class="grid h-full place-items-center p-2 text-body-sm text-ink-caption">
                  图片加载失败
                </p>
                <AppSkeleton v-else class="h-full" variant="image" label="图片加载中…" />
              </div>
            </div>
          </div>
          <el-image-viewer
            v-if="previewIndex !== undefined"
            :url-list="previewPhotos"
            :initial-index="previewIndex"
            teleported
            @close="closePhoto"
          />

          <section v-if="!canReview(current)" class="border-t border-line pb-3 pt-3">
            <h3 class="mb-2 text-title font-semibold">处理记录</h3>
            <p v-if="!records.length" class="text-body-sm text-ink-caption">暂无处理记录</p>
            <ol class="history-timeline">
              <li v-for="h in expanded ? records : records.slice(0, 3)" :key="h.key" class="history-row">
                <time :datetime="h.at">{{ shortTime(h.at) }}</time>
                <span class="history-dot" :class="{ 'bg-success': h.action === 'CONFIRM' }" aria-hidden="true"></span>
                <div class="history-content min-w-0 break-words">
                  <strong :class="{ 'text-success-fg': h.action === 'CONFIRM' }">{{
                    (actionLabels[h.action] || h.action) + (h.repeatCount > 1 ? '（' + h.repeatCount + '次）' : '')
                  }}</strong>
                  <span class="ml-3 text-ink-secondary">{{
                    h.actorName ||
                    (h.action === 'CONFIRM' && h.actor && String(h.actor) === String(auth.user?.id)
                      ? '由你确认'
                      : h.actor
                        ? '账号 ' + h.actor
                        : '系统')
                  }}</span>
                  <p v-if="h.reason" class="mt-1 whitespace-pre-wrap break-words text-ink-secondary">{{ h.reason }}</p>
                </div>
              </li>
            </ol>
            <el-button
              v-if="records.length > 3"
              class="mt-2"
              text
              type="primary"
              :aria-expanded="expanded"
              @click="expanded = !expanded"
              >{{ expanded ? '收起记录' : '查看更早记录（' + (records.length - 3) + '）' }}</el-button
            >
          </section>

          <div
            v-if="canReview(current) || moreActions.length || reviewRows.length"
            class="emergency-footer flex flex-wrap items-center gap-3 border-t border-line pt-4"
          >
            <p v-if="canReview(current)" class="mr-auto text-body text-ink-secondary">确认险情后，工单将优先排队</p>
            <div class="ml-auto flex flex-wrap items-center justify-end gap-2">
              <el-dropdown v-if="moreActions.length" trigger="click" :disabled="busy">
                <el-button round text class="text-ink-secondary"
                  >更多操作 <Icon icon="ph:caret-down" aria-hidden="true"
                /></el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item v-if="moreActions.includes('correct')" @click="openDecision('CORRECT')"
                      >纠正误判</el-dropdown-item
                    >
                    <el-dropdown-item v-if="moreActions.includes('handover')" @click="openDecision('HANDOVER')"
                      >明确交接</el-dropdown-item
                    >
                    <el-dropdown-item v-if="moreActions.includes('review')" @click="openDecision('RESOLVED')"
                      >手动解除告警</el-dropdown-item
                    >
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <template v-if="canReview(current)">
                <el-button round :disabled="busy" @click="openDecision('NORMAL')">排除险情</el-button>
                <el-button round type="primary" :disabled="busy" @click="openDecision('HAZARD')">确认险情</el-button>
              </template>
              <el-button
                v-else-if="reviewRows.length"
                round
                type="primary"
                :disabled="busy"
                @click="select(reviewRows[0].id)"
              >
                核查下一条 <Icon icon="ph:arrow-right" aria-hidden="true" />
              </el-button>
            </div>
          </div>
        </template>
        <AppSkeleton v-else-if="loading" variant="detail" :rows="4" label="正在加载…" class="p-4" />
        <AdminEmptyState v-else icon="ph:clipboard-text" title="请选择事件查看详情" />
      </section>
    </div>

    <el-dialog
      :model-value="!!pending"
      :title="pending ? choices[pending.choice][0] : ''"
      class="reference-dialog emergency-dialog"
      modal-class="emergency-overlay"
      align-center
      :show-close="!busy"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      @close="closeDecision"
    >
      <template #header="{ titleId }">
        <AdminDialogHeading
          :id="titleId"
          :title="pending ? choices[pending.choice][0] : ''"
          :icon="pending?.choice === 'NORMAL' ? 'ph:shield' : 'ph:warning'"
          :danger="pending?.choice === 'NORMAL'"
          :subtitle="
            reviewDialog ? [detailLocation, data?.ticket.category].filter(Boolean).join(' / ') : '提交前请核对现场情况'
          "
        />
      </template>
      <div v-if="pending" class="grid gap-4">
        <p class="text-body text-ink">{{ decisionHint }}</p>
        <DirectorySelect
          v-if="pending.choice === 'HANDOVER'"
          v-model="receiver"
          form
          label="选择接管人员"
          :options="targetOptions"
          search-placeholder="搜索维修工"
          :busy="targetLoading"
        />
        <div>
          <label for="emergency-decision-remark" class="mb-2 block text-body font-semibold">
            {{ reviewDialog ? '核查备注（选填）' : '处理依据' }}
          </label>
          <el-input
            id="emergency-decision-remark"
            v-model="reason"
            :aria-required="!reviewDialog"
            type="textarea"
            :rows="4"
            maxlength="300"
            show-word-limit
            :placeholder="reviewDialog ? '如有补充说明，请在此填写' : '请填写处理依据（必填）'"
            :disabled="busy"
          />
        </div>
        <p v-if="dialogError" ref="dialogAlert" tabindex="-1" role="alert" class="text-danger-fg">{{ dialogError }}</p>
      </div>
      <template #footer>
        <el-button round :disabled="busy" @click="closeDecision">取消</el-button>
        <el-button
          round
          :type="pending?.choice === 'NORMAL' ? 'danger' : 'primary'"
          :loading="busy"
          :disabled="
            (!reviewDialog && !reason.trim()) || (pending?.choice === 'HANDOVER' && (!receiver || targetLoading))
          "
          @click="perform()"
          >{{
            pending?.choice === 'NORMAL' ? '确认排除' : pending?.choice === 'HAZARD' ? '确认险情' : '确认提交'
          }}</el-button
        >
      </template>
    </el-dialog>
  </AdminPage>
</template>

<style scoped>
.emergency-row + .emergency-row {
  margin-top: var(--bx-space-1);
}
.emergency-steps {
  align-items: start;
}
.emergency-step {
  position: relative;
  display: grid;
  justify-items: center;
  gap: var(--bx-space-1);
}
.emergency-step:not(:last-child)::after {
  position: absolute;
  top: 14px;
  left: 50%;
  width: 100%;
  border-top: 2px solid var(--bx-border-strong);
  content: '';
}
.emergency-step.complete::after {
  border-color: var(--bx-color-success);
}
.step-marker {
  z-index: 1;
  display: grid;
  width: 30px;
  height: 30px;
  place-items: center;
  border-radius: var(--bx-radius-pill);
  border-width: 2px;
}
.step-marker.bg-success {
  border-color: var(--bx-color-success);
}
.history-row {
  display: grid;
  grid-column: 1 / -1;
  grid-template-columns: subgrid;
  align-items: start;
  column-gap: var(--bx-space-3);
}
.history-timeline {
  display: grid;
  grid-template-columns: clamp(4em, 29%, 9em) 10px minmax(0, 1fr);
  column-gap: var(--bx-space-3);
  row-gap: var(--bx-space-3);
  font-size: var(--bx-text-14);
}
.history-row time {
  min-width: 0;
  color: var(--bx-text-secondary);
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.history-dot {
  position: relative;
  align-self: stretch;
  width: 10px;
}
.history-dot::before {
  position: absolute;
  inset-inline-start: 0;
  top: 6px;
  z-index: 1;
  width: 10px;
  height: 10px;
  border: 5px solid var(--bx-border-strong);
  border-radius: var(--bx-radius-pill);
  content: '';
}
.history-dot.bg-success {
  background: transparent;
}
.history-dot.bg-success::before {
  border-color: var(--bx-color-success);
}
.history-row:not(:last-child) .history-dot::after {
  position: absolute;
  top: 10px;
  bottom: calc(-1 * var(--bx-space-3) - 6px);
  left: 50%;
  border-left: 1px solid var(--bx-border-default);
  content: '';
}
.emergency-footer :deep(.el-button) {
  min-height: var(--bx-space-10);
  margin-inline-start: 0;
}
.emergency-footer :deep(.el-button > span) {
  gap: var(--bx-space-1);
}
@media (min-width: 1024px) {
  .emergency-workspace > section {
    min-height: max(29rem, calc(100dvh - var(--bx-header-height) - 9.75rem));
  }
  .emergency-workspace > section:last-child {
    display: flex;
    flex-direction: column;
  }
  .emergency-footer {
    margin-top: auto;
  }
}
</style>

<style>
html:has(#admin-sidebar):has(.emergency-page.decision-open) {
  scrollbar-gutter: auto;
}
.emergency-overlay.el-overlay:has(.emergency-dialog) {
  width: 100vw;
  background: transparent;
  backdrop-filter: none;
}
.emergency-overlay.el-overlay::before {
  position: absolute;
  inset: 0;
  background: var(--bx-mask-strong);
  opacity: 0.8;
  content: '';
  pointer-events: none;
}
.reference-dialog.emergency-dialog {
  background: var(--bx-color-surface);
  border-color: var(--bx-border-default);
}
.emergency-dialog .admin-dialog-symbol {
  border-radius: var(--bx-radius-pill);
}
.emergency-dialog .admin-dialog-symbol--danger {
  color: var(--bx-color-warning-fg);
  background: var(--bx-color-warning-bg);
}
.emergency-dialog .el-dialog__footer .el-button {
  min-height: var(--bx-space-10);
}
.el-dialog.emergency-dialog .el-dialog__footer .el-button.is-round {
  border-radius: var(--bx-radius-pill);
}
.emergency-dialog .el-dialog__footer .el-button:not(.el-button--primary, .el-button--danger),
.emergency-footer .el-button:not(.el-button--primary, .is-text) {
  background: var(--bx-color-surface);
  border-color: var(--bx-border-default);
}
</style>
