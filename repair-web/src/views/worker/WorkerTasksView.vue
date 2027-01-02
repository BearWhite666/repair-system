<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AppCollapse from '@/components/AppCollapse.vue'
import { simulation } from '@/api/emergencies'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import toolboxImage from '@/assets/mobile-toolbox.svg'
import warning from '@iconify-icons/ph/warning'
import clipboard from '@iconify-icons/ph/clipboard-text'
import archive from '@iconify-icons/ph/archive'
import chatCircle from '@iconify-icons/ph/chat-circle-text'
import AdminPage from '@/components/AdminPage.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import InventoryMaterialPicker from '@/components/InventoryMaterialPicker.vue'
import { inventoryQuantity, type InventoryUseDraft } from '@/api/inventory'
import OrderRow from '@/views/user/OrderRow.vue'
import TicketInformation from '@/components/TicketInformation.vue'
import TicketTimeline from '@/components/TicketTimeline.vue'
import TicketRepairProgress from '@/components/TicketRepairProgress.vue'
import TicketChatEntry from '@/components/TicketChatEntry.vue'
import TicketChatPanel from '@/components/TicketChatPanel.vue'
import { useChatStore } from '@/stores/chat'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import {
  assignedTask,
  changeDuty,
  completeTask,
  duty,
  tasks,
  workerTimeline,
  repairUpload,
  type Duty,
} from '@/api/dispatch'
import type { ApiError } from '@/api/http'
import { labels, titleOf, formatTime, type Order, type Detail, type Event } from '@/api/progress'
import { useNotificationStore, type NoticeOpenTarget } from '@/stores/notifications'
import { useProfileStore } from '@/stores/profile'
import { finishedTicket, workerTaskRoute } from '@/router/profileRoutes'
import { taskOperationsAvailable } from '@/api/taskOperations'
import WorkerTaskOperations from './WorkerTaskOperations.vue'

const props = defineProps<{ history?: boolean }>()
const auth = useAuthStore()
const profile = useProfileStore()
const listName = computed(() => workerTaskRoute(!!props.history))
const router = useRouter()
const route = useRoute()
const current = ref<Duty>()
const notices = useNotificationStore()
const unreadTickets = computed(() => notices.assigned)
const selectedTask = computed(() => (typeof route.query.ticket === 'string' ? route.query.ticket : ''))
let taskRequest = 0
let focusedTask = ''
const rows = ref<Order[]>([])
const listReady = ref(false)
const detail = ref<Order & Partial<Detail>>()
const chat = useChatStore()
const events = ref<Event[]>([])
const timelineError = ref('')
const timelineReady = ref(false)
const chatNotice = ref<NoticeOpenTarget>()
const upgraded = computed(() => detail.value?.photographs !== undefined)
const taskOps = ref(false)
const chatOpen = computed(
  () => route.query.chat === '1' && !!selectedTask.value && chat.enabled && detail.value?.chatAvailable === true,
)
const mobileChat = computed(() => chatOpen.value && !wide.value)
watch(mobileChat, async (opened) => {
  if (opened) {
    await nextTick()
    window.scrollTo(0, 0)
  }
})
function openChat() {
  if (detail.value?.chatAvailable && chat.enabled)
    void router.push({ query: { ...route.query, ticket: detail.value.id, chat: '1' } })
}
function closeChat() {
  void router.replace({ query: { ...route.query, chat: undefined } })
}
function loadedChat(ticketId: string) {
  if (chatOpen.value && selectedTask.value === ticketId) void notices.authorizedTargetRead(chatNotice.value, ticketId)
  chatNotice.value = undefined
}
async function readTimeline(id: string, run: number) {
  timelineError.value = ''
  try {
    const result = await workerTimeline(id)
    if (run === taskRequest && detail.value?.id === id) {
      events.value = result
      timelineReady.value = true
    }
  } catch {
    if (run === taskRequest && detail.value?.id === id) {
      events.value = []
      timelineReady.value = false
      timelineError.value = '处理记录暂时无法读取，请重试。'
    }
  }
}
const detailError = ref('')
const desktop = window.matchMedia('(min-width: 1024px)')
const wide = ref(desktop.matches)
const phoneMedia = window.matchMedia('(max-width: 767px)')
const phone = ref(phoneMedia.matches)
const timelineExpanded = ref(false)
watch(selectedTask, () => {
  timelineExpanded.value = false
})
const compactDuty = computed(() => phone.value && profile.supported && !selectedTask.value && !props.history)
const mobileDetail = computed(() => !wide.value && !!selectedTask.value)
const displayRows = computed(() =>
  detail.value && selectedTask.value && !rows.value.some((row) => String(row.id) === selectedTask.value)
    ? [detail.value, ...rows.value]
    : rows.value,
)
const taskGroups = [
  { id: 'emergency', title: '险情工单', icon: warning, tone: 'text-danger-fg' },
  { id: 'active', title: '我要处理', icon: clipboard, tone: 'text-link' },
  { id: 'history', title: '历史工单', icon: archive, tone: 'text-ink-secondary' },
  { id: 'confirmation', title: '待报修人确认', icon: chatCircle, tone: 'text-link' },
] as const
function taskGroup(row: Order) {
  if (props.history) return 'history'
  if (row.emergencyPhase) return 'emergency'
  if (finishedTicket(row.status)) return 'history'
  return row.status === 'PENDING_CONFIRM' ? 'confirmation' : 'active'
}
const groupedTasks = computed(() =>
  taskGroups
    .map((group) => ({ ...group, rows: displayRows.value.filter((row) => taskGroup(row) === group.id) }))
    .filter((group) =>
      props.history ? group.id === 'history' : group.id !== 'history' || (!profile.supported && group.rows.length > 0),
    ),
)
const mobileTab = ref<'active' | 'confirmation' | 'emergency'>('active')
const mobileGroups = computed(() =>
  (['active', 'confirmation', 'emergency'] as const).map((key) => ({
    id: key,
    label: key === 'active' ? '我要处理' : key === 'confirmation' ? '待确认' : '险情',
    count: groupedTasks.value.find((group) => group.id === key)?.rows.length ?? 0,
  })),
)
const hour = new Date().getHours()
const greeting = hour < 6 || hour >= 18 ? '晚上好' : hour < 12 ? '上午好' : '下午好'
const taskMonth = (row: Order) =>
  new Intl.DateTimeFormat('zh-CN', { year: 'numeric', month: 'long' }).format(
    new Date(row.confirmedAt || row.createdAt),
  )
const defaultTask = computed(
  () =>
    rows.value.find((row) => taskGroup(row) === 'emergency') ??
    rows.value.find((row) => taskGroup(row) === 'active') ??
    rows.value.find((row) => taskGroup(row) === 'confirmation') ??
    rows.value[0],
)
const linkedOutsidePage = computed(
  () => !!detail.value && !!selectedTask.value && !rows.value.some((row) => String(row.id) === selectedTask.value),
)
const taskHeading = ref<HTMLElement>()
let listReturnScroll = 0
function syncViewport() {
  wide.value = desktop.matches
  phone.value = phoneMedia.matches
  if (!selectedTask.value) {
    if (notices.chatSupported) void refresh(true)
    else detail.value = wide.value ? defaultTask.value : undefined
  }
}

const dutyError = ref('')
const listError = ref('')
const updating = ref(false)
const loading = ref(false)
const page = ref(1)
const total = ref(0)
const size = ref(10)
let timer = 0
const completion = ref<Order & Partial<Detail>>()
const repairNote = ref('')
const repairMaterials = ref<InventoryUseDraft[]>([])
const materialPickerEnabled = computed(
  () =>
    !simulation &&
    auth.user?.roles.includes('WORKER') === true &&
    !auth.user.roles.includes('ADMIN') &&
    auth.user.permissions?.includes('INVENTORY_USE') === true,
)
const canSubmitMaterials = computed(
  () =>
    !repairMaterials.value.length ||
    (materialPickerEnabled.value && repairMaterials.value.every(({ quantity }) => inventoryQuantity(quantity))),
)
interface RepairPhotoDraft {
  file: File
  url: string
  id?: string
  error?: string
  uploading: boolean
}
const repairPhotos = ref<RepairPhotoDraft[]>([])
const fileInput = ref<HTMLInputElement>()
const uploadError = ref('')
const repairConflict = ref(false)
const rechecking = ref(false)
let completionGeneration = 0
const evidenceEnabled = computed(() => completion.value?.repairEvidenceEnabled === true)
const canSubmitEvidence = computed(
  () =>
    !evidenceEnabled.value ||
    (Array.from(repairNote.value.trim()).length <= 500 &&
      repairPhotos.value.every((photo) => !!photo.id && !photo.uploading)),
)
function clearRepairDraft() {
  ++completionGeneration
  repairPhotos.value.forEach((photo) => URL.revokeObjectURL(photo.url))
  repairPhotos.value = []
  repairNote.value = ''
  repairMaterials.value = []
  uploadError.value = ''
  repairConflict.value = false
  rechecking.value = false
  completing.value = false
  if (fileInput.value) fileInput.value.value = ''
}
function removeRepairPhoto(photo: RepairPhotoDraft) {
  if (completing.value || photo.uploading) return
  URL.revokeObjectURL(photo.url)
  repairPhotos.value = repairPhotos.value.filter((item) => item !== photo)
}
async function uploadRepairPhoto(photo: RepairPhotoDraft) {
  const row = completion.value,
    generation = completionGeneration
  if (!row || row.version === undefined || !evidenceEnabled.value || photo.uploading || repairConflict.value) return
  photo.uploading = true
  photo.error = ''
  photo.id = undefined
  try {
    const result = await repairUpload(row.id, row.version, photo.file)
    if (!/^[1-9]\d*$/.test(result.id)) throw new Error('上传响应无效，请重试。')
    if (generation === completionGeneration && repairPhotos.value.includes(photo)) photo.id = result.id
  } catch (error) {
    if (generation === completionGeneration && repairPhotos.value.includes(photo)) {
      photo.error = (error as Error).message || '上传失败，请重试。'
      if ([403, 404, 409].includes((error as ApiError).status ?? 0)) {
        repairConflict.value = true
        completionError.value = '工单版本已变化，请重新加载后再提交。'
      }
    }
  } finally {
    if (generation === completionGeneration && repairPhotos.value.includes(photo)) photo.uploading = false
  }
}
function chooseRepairPhotos(event: globalThis.Event) {
  const input = event.target as HTMLInputElement
  const chosen = Array.from(input.files ?? [])
  input.value = ''
  uploadError.value = ''
  if (!evidenceEnabled.value || repairConflict.value || completing.value) return
  for (const file of chosen) {
    if (repairPhotos.value.length >= 3) {
      uploadError.value = '最多上传3张完工照片。'
      break
    }
    if (!/^image\/(jpeg|png|webp)$/.test(file.type) || !file.size || file.size > 5 * 1024 * 1024) {
      uploadError.value = '请选择不超过5 MiB的JPG、PNG或WebP图片。'
      continue
    }
    repairPhotos.value.push({ file, url: URL.createObjectURL(file), uploading: false })
    void uploadRepairPhoto(repairPhotos.value.at(-1)!)
  }
}
async function reloadCompletion() {
  const old = completion.value
  if (!old || rechecking.value) return
  const generation = ++completionGeneration
  rechecking.value = true
  // 当前轮的所有未决上传结果作废；保留本地原图，不把旧ID带给新版本。
  for (const photo of repairPhotos.value) {
    photo.id = undefined
    photo.uploading = false
    photo.error = '请重新上传。'
  }
  try {
    const latest = await assignedTask(old.id)
    if (generation !== completionGeneration) return
    if (!canComplete(latest)) {
      completionError.value = '工单已不允许完成维修，请关闭窗口查看最新状态。'
      return
    }
    completion.value = { ...latest }
    repairConflict.value = false
    completionError.value = '工单已更新，请重新核对本轮资料。'
    for (const photo of repairPhotos.value) {
      photo.id = undefined
      photo.uploading = false
      photo.error = '工单版本已变化，请重新上传。'
    }
    if (!latest.repairEvidenceEnabled) {
      repairConflict.value = true
      completionError.value = '当前服务不支持这次完工资料，关闭窗口后再操作。'
    }
  } catch (error) {
    if (generation === completionGeneration)
      completionError.value = (error as Error).message || '工单暂时无法重新加载。'
  } finally {
    if (generation === completionGeneration) rechecking.value = false
  }
}
const completing = ref(false)
const completionError = ref('')
const completionOpen = ref(false)

function canComplete(row: Order) {
  return (
    !props.history &&
    !simulation &&
    !auth.user?.roles.includes('ADMIN') &&
    !row.collaborator &&
    row.version !== undefined &&
    ['ASSIGNED', 'PROCESSING', 'IN_PROGRESS'].includes(row.status)
  )
}

function openCompletion(row: Order & Partial<Detail>) {
  clearRepairDraft()
  completion.value = { ...row }
  completionError.value = ''
  completionOpen.value = true
}

async function finishTask() {
  const row = completion.value,
    generation = completionGeneration
  if (
    !row ||
    row.version === undefined ||
    completing.value ||
    repairConflict.value ||
    !canSubmitEvidence.value ||
    !canSubmitMaterials.value
  )
    return
  completing.value = true
  completionError.value = ''
  try {
    await completeTask(row.id, {
      version: row.version,
      ...(evidenceEnabled.value
        ? {
            repairNote: repairNote.value.trim(),
            photoIds: repairPhotos.value.map((photo) => photo.id!),
          }
        : {}),
      // 新版有领用权限时显式提交空列表，避免丢失响应后删光材料被旧客户端兼容逻辑接受。
      ...(materialPickerEnabled.value
        ? {
            materials: repairMaterials.value.map(({ option, quantity }) => ({
              itemId: option.id,
              quantity: quantity!,
            })),
          }
        : {}),
    })
    if (generation !== completionGeneration) return
    completionOpen.value = false
    await refresh()
  } catch (error) {
    if (generation !== completionGeneration) return
    completionError.value = (error as Error).message || '暂无法确认完成结果，请刷新或使用原请求重试。'
    if ([403, 404, 409].includes((error as ApiError).status ?? 0) && evidenceEnabled.value) repairConflict.value = true
    if (evidenceEnabled.value && (error as ApiError).reason === 'REPAIR_PHOTO_INVALID') {
      // 服务端未给具体图片ID时安全清空本轮所有上传ID；保留原图，不自动重复发请求。
      for (const photo of repairPhotos.value) {
        photo.id = undefined
        photo.error = '照片已失效，请重新上传。'
        photo.uploading = false
      }
    }
    await refresh()
  } finally {
    if (generation === completionGeneration) completing.value = false
  }
}

watch(completionOpen, (open) => {
  if (!open) {
    clearRepairDraft()
    completion.value = undefined
  }
})
watch([selectedTask, () => auth.token], () => {
  if (completionOpen.value) {
    completionOpen.value = false
    clearRepairDraft()
    completion.value = undefined
  }
})
onUnmounted(clearRepairDraft)

async function readDuty() {
  dutyError.value = ''
  try {
    current.value = await duty()
  } catch (e) {
    current.value = undefined
    dutyError.value = (e as Error).message
  }
}
async function setDuty() {
  if (!current.value || updating.value) return
  updating.value = true
  dutyError.value = ''
  try {
    current.value = await changeDuty(!current.value.onDuty)
  } catch (e) {
    dutyError.value = (e as Error).message
  } finally {
    updating.value = false
  }
}
/** 未升级的 V10 只能在本人任务分页中精确匹配，绝不退到第一条。 */
async function exactTask(id: string, run: number) {
  if (!/^[1-9]\d*$/.test(id)) throw new Error('无效工单')
  try {
    const row = await assignedTask(id)
    if (String(row?.id) !== id) throw new Error('工单不匹配')
    return row
  } catch (e) {
    const failure = e as ApiError
    if (profile.supported || failure.status !== 404 || failure.reason) throw e
    for (let index = 1; index <= 20 && run === taskRequest; index++) {
      const result = await tasks(index, 50)
      const row = result.items.find((item) => String(item.id) === id)
      if (row) return row
      if (index * result.size >= result.total || !result.items.length) break
    }
    // 旧接口分页也确认目标不在本人可见任务中。
    const missing = new Error('没有匹配的任务') as ApiError
    missing.status = 404
    throw missing
  }
}
async function refresh(force = false, noticeIntent?: NoticeOpenTarget) {
  if (loading.value && !force) return
  const run = ++taskRequest
  const target = selectedTask.value
  listError.value = ''
  detailError.value = ''
  loading.value = true
  try {
    if (props.history && !profile.supported) {
      listError.value = '历史工单暂不可用。'
      return
    }
    // 列表与精确详情独立；通知目标不在当前页时也不能丢弃原列表或改选首项。
    try {
      const response = await tasks(
        page.value,
        undefined,
        profile.supported ? (props.history ? 'history' : 'active') : undefined,
      )
      if (run !== taskRequest) return
      if (!response.items.length && page.value > 1 && response.total <= (page.value - 1) * response.size) {
        page.value = Math.max(1, Math.ceil(response.total / response.size))
        await refresh(true, noticeIntent)
        return
      }
      rows.value = response.items
      listReady.value = true
      total.value = response.total
      size.value = response.size
    } catch (e) {
      if (run !== taskRequest) return
      listError.value = (e as Error).message
      listReady.value = false
      rows.value = []
    }
    const exact = target || (notices.chatSupported && wide.value ? defaultTask.value?.id : '')
    if (exact) {
      try {
        const row = await exactTask(exact, run)
        if (run !== taskRequest || selectedTask.value !== target) return
        if (target && profile.supported && finishedTicket(row.status) !== !!props.history) {
          await router.replace({
            name: workerTaskRoute(finishedTicket(row.status)),
            query: { ticket: target, ...(route.query.chat === '1' ? { chat: '1' } : {}) },
          })
          return
        }
        // 精确授权结果比先返回的列表更新；同页项目只替换内容，不重排或改分页。
        rows.value = rows.value.map((item) => (String(item.id) === exact ? row : item))
        if (detail.value?.id !== row.id) {
          events.value = []
          timelineReady.value = false
        }
        detail.value = row
        if (row && 'photographs' in row) void readTimeline(exact, run)
        if (String(row.id) === target && !noticeIntent?.chat) void notices.authorizedTargetRead(noticeIntent, target)
        if (target && focusedTask !== target && route.query.chat !== '1') {
          focusedTask = target
          await nextTick()
          if (run === taskRequest) taskHeading.value?.focus({ preventScroll: true })
        }
      } catch (e) {
        if (run !== taskRequest) return
        detail.value = undefined
        const denied = [403, 404].includes((e as ApiError).status ?? 0)
        if (denied) rows.value = rows.value.filter((item) => String(item.id) !== exact)
        events.value = []
        timelineReady.value = false
        detailError.value = denied ? '当前无权查看该工单，或工单已不再分配给你。' : '工单详情暂时无法读取，请重试。'
      }
    } else {
      detail.value = wide.value ? defaultTask.value : undefined
    }
  } finally {
    if (run === taskRequest) loading.value = false
  }
}
function returnToTasks() {
  const query = { ...route.query }
  delete query.ticket
  delete query.chat
  void router.replace({ query })
}
function refreshSelectedTask(noticeIntent?: NoticeOpenTarget) {
  detail.value = undefined
  events.value = []
  timelineReady.value = false
  focusedTask = ''
  void refresh(true, noticeIntent)
}
watch([selectedTask, () => route.query.chat], ([id, view]) => {
  if (view !== '1' || chatNotice.value?.id !== id) chatNotice.value = undefined
})
watch(selectedTask, (value, prior) => {
  if (!wide.value && value && !prior) {
    listReturnScroll = window.scrollY
    window.scrollTo(0, 0)
  } else if (!wide.value && !value && prior) void nextTick(() => window.scrollTo(0, listReturnScroll))
  refreshSelectedTask()
})
watch(
  () => notices.openNoticeTarget,
  (target) => {
    if (target?.name === listName.value && target.id === selectedTask.value) {
      if (target.chat) chatNotice.value = target
      else chatNotice.value = undefined
      refreshSelectedTask(target)
    }
  },
)
watch(
  () => notices.chatSupported,
  (enabled) => {
    if (enabled) void refresh(true)
  },
)
function paginate(next: number) {
  page.value = next
  void refresh()
}
onMounted(() => {
  desktop.addEventListener('change', syncViewport)
  phoneMedia.addEventListener('change', syncViewport)
  if (!props.history) {
    void readDuty()
    if (!simulation) void taskOperationsAvailable('worker').then((enabled) => (taskOps.value = enabled))
  }
  void refresh()
  timer = window.setInterval(() => {
    if (!document.hidden) {
      void refresh()
    }
  }, 10000)
})
onUnmounted(() => {
  desktop.removeEventListener('change', syncViewport)
  phoneMedia.removeEventListener('change', syncViewport)
  ++taskRequest
  window.clearInterval(timer)
})
</script>

<template>
  <AdminPage
    :count="listReady ? total : undefined"
    :count-label="history ? '历史工单总数' : '分配给我的工单总数'"
    :title="history ? '历史工单' : '我的任务'"
    :embedded="mobileChat"
    class="worker-page"
    :class="[mobileChat ? 'p-2' : '', { 'mobile-task-detail': mobileDetail, 'mobile-task-history': history }]"
  >
    <template v-if="!history" #actions>
      <div v-if="compactDuty" class="mobile-duty-header-control">
        <el-dropdown v-if="current" trigger="click" @command="setDuty">
          <button
            type="button"
            class="mobile-duty-toggle"
            :disabled="updating || !!dutyError || (!current.configured && !current.onDuty)"
            :aria-label="current.onDuty ? '在岗，点击更改状态' : '离岗，点击更改状态'"
          >
            <span
              class="worker-dot"
              :class="current.onDuty ? 'text-success-fg' : 'text-ink-caption'"
              aria-hidden="true"
            ></span>
            {{ current.onDuty ? '在岗' : '离岗' }}<Icon icon="ph:caret-down" aria-hidden="true" />
          </button>
          <template #dropdown
            ><el-dropdown-menu
              ><el-dropdown-item>{{ current.onDuty ? '设为离岗' : '签到上岗' }}</el-dropdown-item></el-dropdown-menu
            ></template
          >
        </el-dropdown>
      </div>
      <div v-else class="mobile-duty-control flex flex-wrap items-center gap-2" aria-label="在岗状态">
        <span v-if="current" class="worker-badge" :class="{ 'worker-duty-active': current.onDuty }">
          <span class="worker-dot" aria-hidden="true"></span>{{ current.onDuty ? '在岗' : '离岗' }}
        </span>
        <AppSkeleton v-else-if="!dutyError" variant="inline" :rows="1" label="正在读取在岗状态…" />
        <el-button
          v-if="current"
          plain
          :disabled="!!dutyError || (!current.configured && !current.onDuty)"
          :loading="updating"
          @click="setDuty"
        >
          {{ current.onDuty ? '设为离岗' : '签到上岗' }}
        </el-button>
      </div>
    </template>
    <div class="space-y-4">
      <RouterLink
        v-if="history && !mobileDetail"
        :to="{ name: 'worker-me' }"
        class="flex min-h-touch w-fit items-center gap-2 text-body-sm text-link md:hidden"
      >
        <Icon icon="ph:arrow-left" aria-hidden="true" />返回个人中心
      </RouterLink>
      <p
        v-if="!mobileChat && route.query.denied === 'admin'"
        role="alert"
        class="rounded-control bg-primary-subtle p-3"
      >
        无权访问管理后台，已返回我的任务。
      </p>
      <p v-if="!mobileChat && dutyError" role="alert" class="rounded-control bg-danger-bg p-3 text-danger-fg">
        {{ dutyError }} <el-button text @click="readDuty">刷新状态</el-button>
      </p>
      <p
        v-if="!mobileChat && current && !current.configured"
        class="rounded-control bg-primary-subtle p-3 text-body-sm text-ink-secondary"
      >
        请联系管理员配置维修技能后签到。
      </p>
      <p v-else-if="!mobileChat && current && !current.onDuty" class="text-body-sm text-ink-secondary">
        不接收新派单，已有任务仍保留
      </p>
      <RouterLink
        v-if="!history && !mobileChat && simulation && auth.user?.permissions.includes('emergency:handle')"
        to="/duty/emergencies"
        class="text-link text-body-sm"
        >值班接管</RouterLink
      >
      <div v-if="!history && !mobileDetail" class="mobile-task-hero hidden">
        <div>
          <h2>{{ auth.user?.displayName }}，{{ greeting }}</h2>
          <p>
            有 <strong>{{ mobileGroups[0]?.count ?? 0 }}</strong> 项任务待处理
          </p>
        </div>
        <img :src="toolboxImage" alt="" />
      </div>
      <div
        v-if="!history && !mobileDetail"
        class="mobile-task-tabs hidden"
        v-sliding-selection="'orders'"
        role="group"
        aria-label="任务状态"
      >
        <button
          v-for="tab in mobileGroups"
          :key="tab.id"
          type="button"
          :aria-pressed="mobileTab === tab.id"
          @click="mobileTab = tab.id"
        >
          {{ tab.label }} {{ tab.count }}
        </button>
      </div>
      <div class="grid min-w-0 items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,0.94fr)]">
        <section
          v-show="!mobileDetail"
          class="mobile-task-list min-w-0 overflow-hidden rounded-table border border-line bg-surface"
          :aria-label="history ? '历史工单记录' : '分配给我的工单'"
        >
          <p v-if="linkedOutsidePage" class="px-4 pt-4 text-body-sm text-ink-caption">已定位到其他页工单</p>
          <p v-if="listError && displayRows.length" role="alert" class="p-3 text-body-sm text-ink-secondary">
            {{ listError }} <el-button text @click="refresh()">重试</el-button>
          </p>
          <div v-if="displayRows.length" class="divide-y divide-line px-2">
            <section
              v-for="group in groupedTasks"
              :key="group.id"
              :aria-labelledby="'worker-task-group-' + group.id"
              class="mobile-task-group py-3"
              :class="{ 'mobile-task-group-inactive': !history && group.id !== mobileTab && group.id !== 'history' }"
            >
              <header class="flex min-w-0 flex-wrap items-center gap-3 px-3 py-2">
                <Icon :icon="group.icon" :class="group.tone" class="size-6 shrink-0" aria-hidden="true" />
                <h2 :id="'worker-task-group-' + group.id" class="text-title font-semibold">{{ group.title }}</h2>
                <span class="worker-badge" :aria-label="'当前列表 ' + group.rows.length + ' 单'">
                  {{ group.rows.length }}
                </span>
              </header>
              <ul v-if="group.rows.length" class="mt-1 min-w-0 divide-y divide-line">
                <li v-for="(row, index) in group.rows" :key="row.id">
                  <h3
                    v-if="history && (index === 0 || taskMonth(row) !== taskMonth(group.rows[index - 1]!))"
                    class="mobile-task-month hidden"
                  >
                    {{ taskMonth(row) }}
                  </h3>
                  <OrderRow
                    :row="row"
                    worker
                    :history="history"
                    :selected="String(detail?.id) === String(row.id)"
                    :unread="unreadTickets.includes(row.id)"
                    :chat-unread="chat.unreadFor(row.id)"
                    :destination="{ name: listName, query: { ...route.query, ticket: row.id, chat: undefined } }"
                    :data-worker-ticket="row.id"
                  />
                </li>
              </ul>
              <p v-else class="mobile-task-group-empty hidden">暂无{{ group.title }}工单</p>
            </section>
          </div>
          <AppSkeleton v-else-if="loading && !listError" variant="list" :rows="4" label="正在读取任务…" />
          <AdminEmptyState v-else-if="listError" error icon="ph:cloud-slash" :title="listError" class="p-4">
            <el-button round @click="refresh()">重试</el-button>
          </AdminEmptyState>
          <AdminEmptyState
            v-else
            icon="ph:clipboard-text"
            :title="history ? '暂无历史工单' : '暂无分配给你的工单'"
            class="p-4"
          />
          <footer
            v-if="listReady && total > size"
            class="flex flex-wrap items-center justify-between gap-2 border-t border-line p-4 text-body-sm text-ink-caption"
          >
            <span>共 {{ total }} 条工单</span>
            <div class="flex flex-wrap items-center gap-2">
              <el-button :disabled="page <= 1 || loading" @click="paginate(page - 1)">上一页</el-button>
              <el-button :disabled="page * size >= total || loading" @click="paginate(page + 1)">下一页</el-button>
            </div>
          </footer>
        </section>
        <section
          :class="!selectedTask ? 'hidden lg:block' : ''"
          class="mobile-worker-detail min-w-0 overflow-hidden rounded-table border border-line bg-surface"
          aria-label="工单详情"
        >
          <header
            v-if="!chatOpen"
            class="mobile-worker-detail-heading flex flex-col gap-2 border-b border-line p-4 sm:flex-row sm:flex-wrap sm:items-start sm:justify-between"
          >
            <div class="w-full min-w-0 sm:w-auto sm:flex-1">
              <p class="text-body-sm text-ink-caption">工单详情</p>
              <h2
                v-if="detail"
                ref="taskHeading"
                id="notification-selected-task"
                tabindex="-1"
                class="mt-1 break-words text-title font-semibold"
              >
                {{ titleOf(detail) }}
              </h2>
              <p
                v-if="!wide && detail?.emergencyPhase"
                class="mt-1 text-caption font-semibold"
                :class="detail.emergencyPhase === 'ALERT' ? 'text-danger-fg' : 'text-ink-caption'"
              >
                {{ detail.emergencyPhase === 'ALERT' ? '险情仍未解除' : '紧急情况待核查' }}
              </p>
            </div>
            <div class="flex w-full flex-wrap items-center gap-2 sm:w-auto">
              <el-tag v-if="detail" class="mobile-detail-status-repeat" round type="info">{{
                labels[detail.status] || detail.status
              }}</el-tag>
              <el-tag v-if="detail?.collaborator" round type="info">协办</el-tag>
              <el-button v-if="selectedTask && !wide" text @click="returnToTasks">{{
                history ? '返回历史工单' : '返回任务列表'
              }}</el-button>
            </div>
          </header>
          <AdminEmptyState v-if="detailError" error icon="ph:cloud-slash" :title="detailError" class="p-4">
            <el-button round @click="refresh(true)">重试</el-button>
          </AdminEmptyState>
          <TicketChatPanel
            v-else-if="detail && chatOpen"
            :key="detail.id"
            class="p-4"
            :ticket-id="detail.id"
            :title="titleOf(detail)"
            :person="detail.reporterName"
            :location="[detail.building, detail.room].filter(Boolean).join(' · ')"
            :category="detail.categoryName"
            :mobile="phone"
            role="worker"
            @back="closeChat"
            @loaded="loadedChat"
          />
          <template v-else-if="detail">
            <div v-if="upgraded" class="mobile-worker-detail-body space-y-4 p-4">
              <TicketInformation
                :detail="detail"
                worker
                :compact="phone && profile.supported"
                :contact-shown="chat.enabled && detail.chatAvailable"
                class="mobile-worker-information"
              />
              <section class="mobile-worker-progress border-t border-line pt-4" aria-label="维修进度">
                <h3 class="mb-2 font-semibold">
                  <span class="mobile-progress-desktop">维修进度</span
                  ><span class="mobile-progress-title hidden">{{ labels[detail.status] || detail.status }}</span>
                </h3>
                <TicketRepairProgress :status="detail.status">
                  <p class="rounded-control bg-primary-subtle p-3 font-semibold">
                    {{ labels[detail.status] || detail.status }}
                  </p>
                </TicketRepairProgress>
                <p
                  v-if="detail.status === 'PENDING_CONFIRM' && detail.repairCompletedAt"
                  class="mt-2 text-body-sm text-ink-caption"
                >
                  完成于 {{ formatTime(detail.repairCompletedAt) }}
                </p>
                <div class="mobile-worker-actions mt-3 flex flex-wrap justify-end gap-2">
                  <WorkerTaskOperations
                    v-if="
                      taskOps &&
                      !history &&
                      detail.version !== undefined &&
                      ['ASSIGNED', 'PROCESSING'].includes(detail.status)
                    "
                    :key="detail.id"
                    :ticket="detail"
                    @changed="refresh(true)"
                    @returned="selectedTask ? returnToTasks() : refresh(true)"
                  />
                  <el-button v-if="canComplete(detail)" type="primary" round @click="openCompletion(detail)"
                    >完成维修</el-button
                  >
                </div>
              </section>
              <TicketChatEntry
                v-if="chat.enabled && detail.chatAvailable"
                label="联系报修人"
                :person="detail.reporterName"
                :unread="chat.unreadFor(detail.id)"
                @open="openChat"
              />
              <section class="mobile-worker-timeline border-t border-line pt-4" aria-labelledby="worker-history-title">
                <h3 id="worker-history-title" class="mobile-timeline-heading mb-2 font-semibold">
                  <span class="mobile-timeline-desktop">处理记录</span>
                  <button
                    class="mobile-timeline-toggle hidden"
                    type="button"
                    :aria-expanded="timelineExpanded"
                    @click="timelineExpanded = !timelineExpanded"
                  >
                    处理记录<Icon :icon="timelineExpanded ? 'ph:caret-down' : 'ph:caret-right'" aria-hidden="true" />
                  </button>
                </h3>
                <AppCollapse :open="!phone || timelineExpanded">
                  <p v-if="timelineError" role="alert" class="text-body-sm">
                    {{ timelineError }} <el-button text @click="readTimeline(detail.id, taskRequest)">重试</el-button>
                  </p>
                  <TicketTimeline v-else-if="timelineReady" :events="events" labelled-by="worker-history-title" />
                  <AppSkeleton v-else variant="list" :rows="3" label="正在读取处理记录…" />
                </AppCollapse>
              </section>
            </div>
            <div v-else class="space-y-4 p-4">
              <dl class="grid grid-cols-[auto_minmax(0,1fr)] items-start gap-x-4 gap-y-3 text-body-sm">
                <dt class="text-ink-caption">报修位置</dt>
                <dd class="break-words">{{ detail.building }} · {{ detail.room }}</dd>
              </dl>
              <section class="border-t border-line pt-4" aria-label="维修进度">
                <h3 class="mb-2 font-semibold">维修进度</h3>
                <TicketRepairProgress :status="detail.status">
                  <p class="rounded-control bg-primary-subtle p-3 font-semibold">
                    {{ labels[detail.status] || detail.status }}
                  </p>
                </TicketRepairProgress>
              </section>
            </div>
            <footer v-if="!upgraded" class="flex flex-wrap items-center justify-between gap-2 border-t border-line p-4">
              <span class="text-body-sm text-ink-caption">当前任务</span>
              <el-button v-if="canComplete(detail)" type="primary" round @click="openCompletion(detail)"
                >完成维修</el-button
              >
            </footer>
          </template>
          <AppSkeleton v-else-if="loading" variant="detail" :rows="4" label="正在读取工单详情…" class="p-4" />
          <AdminEmptyState
            v-else
            icon="ph:clipboard-text"
            :title="rows.length ? '选择工单查看详情' : '暂无工单详情'"
            class="p-4"
          />
        </section>
      </div>
    </div>
    <el-dialog
      v-model="completionOpen"
      title="完成维修"
      align-center
      width="min(460px,92vw)"
      class="mobile-operation-sheet mobile-completion-sheet [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      :show-close="!completing"
      :close-on-click-modal="false"
      :close-on-press-escape="!completing"
    >
      <div
        class="space-y-4 max-h-[calc(100dvh-240px)] overflow-y-auto p-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
      >
        <p v-if="!evidenceEnabled" class="text-body-sm">
          确认已完成「{{ completion && titleOf(completion) }}」的维修？
        </p>
        <template v-if="evidenceEnabled">
          <div>
            <label for="repair-note" class="mobile-sheet-label mb-2 block text-body-sm font-semibold"
              >维修说明 <span class="font-normal text-ink-caption">（选填）</span></label
            >
            <el-input
              id="repair-note"
              v-model="repairNote"
              type="textarea"
              :rows="3"
              maxlength="500"
              show-word-limit
              placeholder="简述处理结果"
              :disabled="completing"
            />
          </div>
          <div class="mobile-complete-evidence space-y-2">
            <p class="mobile-sheet-label text-body-sm font-semibold">
              完工现场照片 <span class="font-normal text-ink-caption">（选填，最多3张）</span>
            </p>
            <input
              ref="fileInput"
              type="file"
              class="hidden"
              accept="image/jpeg,image/png,image/webp"
              multiple
              @change="chooseRepairPhotos"
            />
            <el-button
              v-if="repairPhotos.length < 3"
              class="mobile-add-repair-photo"
              aria-label="添加照片"
              :disabled="completing || repairConflict"
              @click="fileInput?.click()"
              ><Icon icon="ph:plus" class="mobile-add-photo-icon hidden" aria-hidden="true" /><span
                class="mobile-add-photo-label"
                >添加照片</span
              ></el-button
            >
            <p v-if="uploadError" role="alert" class="text-caption text-danger-fg">{{ uploadError }}</p>
            <ul v-if="repairPhotos.length" class="mobile-repair-photo-list space-y-2" aria-label="待提交完工照片">
              <li
                v-for="photo in repairPhotos"
                :key="photo.url"
                class="mobile-repair-photo-card flex min-w-0 items-center gap-2 rounded-control border border-line p-2"
                :data-uploaded="!!photo.id && !photo.error && !photo.uploading"
              >
                <img
                  :src="photo.url"
                  :alt="photo.file.name + '预览'"
                  class="size-12 shrink-0 rounded-control object-cover"
                />
                <div class="min-w-0 flex-1">
                  <p class="break-words text-caption">{{ photo.file.name }}</p>
                  <p v-if="photo.uploading" role="status" class="text-caption text-ink-caption">正在上传…</p>
                  <p v-else-if="photo.error" role="alert" class="break-words text-caption text-danger-fg">
                    {{ photo.error }}
                  </p>
                  <p v-else-if="photo.id" class="text-caption text-success-fg">已上传</p>
                </div>
                <div class="flex shrink-0 flex-col items-end gap-1">
                  <el-button
                    v-if="photo.error"
                    text
                    :disabled="completing || repairConflict"
                    @click="uploadRepairPhoto(photo)"
                    >重试上传</el-button
                  ><el-button
                    class="mobile-repair-photo-remove"
                    text
                    :aria-label="'移除 ' + photo.file.name"
                    :disabled="completing || photo.uploading"
                    @click="removeRepairPhoto(photo)"
                    ><span>移除</span
                    ><Icon icon="ph:x-circle" aria-hidden="true" class="mobile-repair-remove-icon hidden"
                  /></el-button>
                </div>
              </li>
            </ul>
          </div>
        </template>
        <InventoryMaterialPicker
          v-if="completionOpen && completion && materialPickerEnabled"
          v-model="repairMaterials"
          :ticket-id="completion.id"
          :disabled="completing || repairConflict"
        />
        <p v-if="completionError" role="alert" class="mt-3 text-danger-fg">{{ completionError }}</p>
        <el-button v-if="repairConflict" text :loading="rechecking" @click="reloadCompletion">重新加载工单</el-button>
      </div>
      <template #footer>
        <el-button class="mobile-completion-cancel" :disabled="completing" @click="completionOpen = false"
          >取消</el-button
        >
        <el-button
          type="primary"
          :loading="completing"
          :disabled="repairConflict || !canSubmitEvidence || !canSubmitMaterials"
          @click="finishTask"
          >确认完成</el-button
        >
      </template>
    </el-dialog>
  </AdminPage>
</template>

<style scoped>
/* 非交互标题保留程序聚焦，避免展示操作控件的焦点边框。 */
#notification-selected-task:focus {
  outline: none;
}
.worker-badge {
  display: inline-flex;
  align-items: center;
  gap: var(--bx-space-1);
  padding: var(--bx-space-1) var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-soft);
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-12);
  white-space: nowrap;
}
.worker-duty-active {
  background: var(--bx-color-success-bg);
  color: var(--bx-color-success-fg);
}
.worker-dot {
  inline-size: var(--bx-space-2);
  block-size: var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: currentColor;
}
</style>
