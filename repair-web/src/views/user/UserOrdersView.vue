<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AppCollapse from '@/components/AppCollapse.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { registerEmergency, simulation, uploadEmergencyPhoto } from '@/api/emergencies'
import { getEmergencyCapability } from '@/api/productionEmergencies'
import { computed, ref, watch, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import {
  orders,
  orderDetail,
  orderDetails,
  confirmOrder,
  reworkOrder,
  uploadReworkPhoto,
  tagType,
  labels,
  pendingReviewStatus,
  reporterOrderStatus,
  dateRange,
  titleOf,
  type Page,
  type Detail,
  type Event,
} from '@/api/progress'
import type { ApiError } from '@/api/http'
import { useNotificationStore, type NoticeOpenTarget } from '@/stores/notifications'
import OrderRow from './OrderRow.vue'
import TicketReviewRecord from '@/components/TicketReviewRecord.vue'
import { useTicketReview } from '@/composables/useTicketReview'
import { getTicketReview, submitTicketReview } from '@/api/ticketReviews'
import TicketInformation from '@/components/TicketInformation.vue'
import TicketTimeline from '@/components/TicketTimeline.vue'
import TicketRepairProgress from '@/components/TicketRepairProgress.vue'
import TicketChatEntry from '@/components/TicketChatEntry.vue'
import TicketChatPanel from '@/components/TicketChatPanel.vue'
import { useChatStore } from '@/stores/chat'
import { useProfileStore } from '@/stores/profile'
import { finishedTicket, reporterOrderInHistory, userOrderRoute } from '@/router/profileRoutes'

const props = defineProps<{ history?: boolean }>()
const route = useRoute(),
  router = useRouter()
const profile = useProfileStore()
const listName = computed(() => userOrderRoute(!!props.history))
const listQuery = computed(() => ({ ...route.query, chat: undefined, review: undefined }))
const media = window.matchMedia('(min-width:901px)')
const wide = ref(media.matches)
const phoneMedia = window.matchMedia('(max-width: 820px)')
const phone = ref(phoneMedia.matches)
const timelineExpanded = ref(false)
watch(
  () => route.params.id,
  () => {
    timelineExpanded.value = false
  },
)
const syncPhone = () => {
  phone.value = phoneMedia.matches
}
phoneMedia.addEventListener('change', syncPhone)
onUnmounted(() => phoneMedia.removeEventListener('change', syncPhone))
function resize() {
  wide.value = media.matches
}
media.addEventListener('change', resize)
onUnmounted(() => media.removeEventListener('change', resize))
const tabs = computed(() =>
  props.history
    ? ['', 'COMPLETED', 'CANCELLED', 'REJECTED']
    : ['', 'PENDING', 'PROCESSING', 'PENDING_CONFIRM', profile.supported ? pendingReviewStatus : 'COMPLETED'],
)
const status = computed(() => {
  const value = String(route.query.status || '')
  if (props.history) return finishedTicket(value) ? value : ''
  if (value === pendingReviewStatus) return profile.supported ? value : ''
  return profile.supported && finishedTicket(value) ? '' : value
})
const category = computed(() => String(route.query.categoryId || ''))
const date = computed(() => String(route.query.date || ''))
const page = computed(() => Number(route.query.page || 1))
const filtered = computed(() => !!(status.value || category.value || date.value || page.value !== 1))
const data = ref<Page>()
const historyReviewable = ref<string[]>([])
watch(
  [data, phone, () => props.history],
  ([loaded, mobile, history], _, cleanup) => {
    historyReviewable.value = []
    if (!loaded || !mobile || !history) return
    const controller = new AbortController()
    cleanup(() => controller.abort())
    // Only the server may grant late-review eligibility after the 72-hour window.
    void Promise.allSettled(
      loaded.result.items
        .filter((row) => row.status === 'COMPLETED')
        .map(async (row) => {
          const value = await getTicketReview(row.id, controller.signal)
          if (!controller.signal.aborted && value.canReview && !value.review)
            historyReviewable.value = [...historyReviewable.value, row.id]
        }),
    )
  },
  { immediate: true },
)

const failed = ref(false)
const reviewFilterUnavailable = ref(false)
const retry = ref(0)
const quietRefresh = ref(0)
let loadingList = false
const listCriteria = computed(
  () => [status.value, category.value, date.value, page.value, profile.supported, props.history] as const,
)
function change(key: string, value?: string) {
  const query = { ...route.query, chat: undefined, page: undefined, [key]: value || undefined }
  void router.replace({ name: listName.value, params: { id: undefined }, query })
  window.scrollTo(0, 0)
}
watch(
  [listCriteria, retry, quietRefresh],
  async ([criteria, attempt], [previousCriteria, previousAttempt], cleanup) => {
    const [pickedStatus, pickedCategory, pickedDate, pickedPage, supportsBuckets, history] = criteria
    const quiet = criteria === previousCriteria && attempt === previousAttempt
    let current = true
    cleanup(() => {
      current = false
    })
    if (!quiet) {
      data.value = undefined
      failed.value = false
      reviewFilterUnavailable.value = false
    }
    loadingList = false
    if (!supportsBuckets && history) return
    loadingList = true
    try {
      const result = await orders({
        bucket: supportsBuckets ? (history ? 'history' : 'active') : undefined,
        page: pickedPage,
        status: pickedStatus || undefined,
        categoryId: pickedCategory || undefined,
        ...dateRange(pickedDate),
      })
      if (!current) return
      failed.value = false
      reviewFilterUnavailable.value = false
      if (
        !result.result.items.length &&
        pickedPage > 1 &&
        result.result.total <= (pickedPage - 1) * result.result.size
      ) {
        // 条目迁出后回到有效页，不改变查看中的工单或其工作区。
        void router.replace({
          name: listName.value,
          params: route.params,
          query: { ...route.query, page: Math.max(1, Math.ceil(result.result.total / result.result.size)).toString() },
        })
        return
      }
      data.value = result
    } catch (failure) {
      if (!current) return
      const invalidFilter =
        pickedStatus === pendingReviewStatus &&
        (failure as ApiError).status === 400 &&
        (failure as ApiError).reason === 'INVALID_QUERY'
      if (invalidFilter) {
        // 同一前端暂时连接旧后端时，不把不支持筛选说成“没有待评价”。
        data.value = undefined
        reviewFilterUnavailable.value = true
      } else if (!quiet) failed.value = true
    } finally {
      if (current) loadingList = false
    }
  },
  { immediate: true },
)
let retainedTicket = ''
watch(
  () => route.params.id,
  (key) => {
    if (key !== retainedTicket) retainedTicket = ''
  },
)
const id = computed(() => String(route.params.id || (wide.value ? data.value?.result.items[0]?.id : '') || ''))
const detail = ref<Detail>()
const events = ref<Event[]>([])
const error = ref('')
const reload = ref(0)
const noticeStore = useNotificationStore()
const chat = useChatStore()
const chatOpen = computed(
  () => route.query.chat === '1' && !!route.params.id && chat.enabled && detail.value?.chatAvailable === true,
)
watch(chatOpen, async (opened) => {
  if (opened && !wide.value) {
    await nextTick()
    window.scrollTo(0, 0)
  }
})
const chatNotice = ref<NoticeOpenTarget>()
function openChat() {
  if (detail.value?.chatAvailable && chat.enabled)
    void router.push({ name: listName.value, params: { id: detail.value.id }, query: { ...route.query, chat: '1' } })
}
function closeChat() {
  void router.replace({ query: { ...route.query, chat: undefined } })
}
function loadedChat(ticketId: string) {
  if (chatOpen.value && id.value === ticketId) void noticeStore.authorizedTargetRead(chatNotice.value, ticketId)
  chatNotice.value = undefined
}
let pendingNoticeRead: NoticeOpenTarget | undefined
watch(
  () => noticeStore.openNoticeTarget,
  (target) => {
    if (target?.name === listName.value && target.id === id.value) {
      retainedTicket = ''
      if (target.chat) chatNotice.value = target
      else {
        chatNotice.value = undefined
        pendingNoticeRead = target
      }
      // 更新真实工单状态的列表投影，同时保留原路由筛选及选中项。
      retry.value++
      reload.value++
    }
  },
)
watch([id, () => route.query.chat], ([key, view]) => {
  if (view !== '1' || chatNotice.value?.id !== key) chatNotice.value = undefined
})
const panel = ref<HTMLElement>()
let scroll = 0
watch(
  [id, () => route.params.id, reload, () => profile.supported, () => props.history],
  async ([key], [previous], cleanup) => {
    const noticeIntent = pendingNoticeRead
    pendingNoticeRead = undefined
    let current = true
    cleanup(() => {
      current = false
    })
    detail.value = undefined
    events.value = []
    error.value = ''
    if (!key || (props.history && !profile.supported)) {
      if (!wide.value) {
        await nextTick()
        if (current) window.scrollTo(0, scroll)
      }
      return
    }
    if (route.params.id) {
      if (!wide.value && !previous) {
        scroll = window.scrollY
        window.scrollTo(0, 0)
      }
      await nextTick()
      if (!current) return
      panel.value?.focus({ preventScroll: true })
    }
    try {
      if (!/^[1-9]\d*$/.test(key)) throw new Error('工单编号无效')
      const [row, history] = await orderDetails(key)
      if (current) {
        if (String(row.id) !== key) throw new Error('工单不匹配')
        const inHistory = reporterOrderInHistory(row)
        if (profile.supported && route.params.id && key !== retainedTicket && inHistory !== !!props.history) {
          await router.replace({
            name: userOrderRoute(inHistory),
            params: { id: key },
            query: route.query.chat === '1' ? { chat: '1' } : {},
          })
          return
        }
        detail.value = row
        events.value = history
        if (!noticeIntent?.chat && String(row.id) === key && route.params.id === key)
          void noticeStore.authorizedTargetRead(noticeIntent, key)
      }
    } catch (e) {
      if (current) error.value = e instanceof Error ? e.message : '工单加载失败'
    }
  },
  { immediate: true },
)
const currentStatuses: Record<string, { title: string; description: string }> = {
  PENDING: { title: '等待分配维修工', description: '报修已收到，分配后会在这里更新。' },
  NEEDS_DISPATCH: { title: '等待分配维修工', description: '报修已收到，分配后会在这里更新。' },
  PENDING_APPROVAL: { title: '等待审核', description: '审核结果会在这里更新。' },
  ASSIGNED: { title: '', description: '等待维修工开始处理。' },
  PROCESSING: { title: '', description: '维修记录会在这里更新。' },
  IN_PROGRESS: { title: '', description: '维修记录会在这里更新。' },
  PENDING_CONFIRM: { title: '', description: '维修结果等待确认。' },
  COMPLETED: { title: '', description: '这张工单已结束。' },
  REJECTED: { title: '工单已驳回', description: '如有说明，可在处理记录中查看。' },
  CANCELLED: { title: '工单已取消', description: '这张工单已结束。' },
}
const currentProgress = computed(() => {
  const row = detail.value
  if (row?.status === 'COMPLETED' && row.confirmationMethod) {
    return {
      ...currentStatuses.COMPLETED,
      title: row.confirmationMethod === 'AUTO' ? '系统自动确认' : '报修人已确认',
    }
  }
  if (row && row.status === 'PENDING' && row.assigneeName) {
    return { title: labels.PENDING, description: '' }
  }
  return (
    (row && Object.hasOwn(currentStatuses, row.status) && currentStatuses[row.status]) || {
      title: '状态待更新',
      description: '可先查看下方处理记录。',
    }
  )
})
const {
  availability,
  loading: ratingLoading,
  error: ratingError,
  reload: reloadRating,
} = useTicketReview(
  () =>
    detail.value?.id === id.value && ['PENDING_CONFIRM', 'COMPLETED'].includes(detail.value?.status ?? '')
      ? detail.value?.id
      : undefined,
  () => detail.value?.status,
)
type ReviewAction = 'confirm' | 'rework' | 'rate'
const reviewAction = ref<ReviewAction>()
const reviewSubmitting = ref(false)
const reviewReason = ref('')
const stars = ref(0)
const ratingComment = ref('')
const ratingReady = computed(() => availability.value?.canReview === true)
watch([ratingReady, () => route.query.review, detail], ([eligible, requested, row]) => {
  if (requested !== '1' || !eligible || !row || row.status !== 'COMPLETED') return
  openReview('rate')
  const query = { ...route.query, review: undefined }
  void router.replace({ query })
})

const ratingDisabled = computed(() =>
  reviewAction.value === 'rate'
    ? !ratingReady.value || !stars.value
    : reviewAction.value === 'confirm' &&
      Boolean(stars.value || ratingComment.value.trim()) &&
      (!ratingReady.value || !stars.value),
)
const reviewError = ref('')
const photoInput = ref<HTMLInputElement>()
const reworkPhotos = ref<{ file: File; url: string; id?: string }[]>([])
function removeReworkPhoto(index: number) {
  const [photo] = reworkPhotos.value.splice(index, 1)
  if (photo) URL.revokeObjectURL(photo.url)
  reviewError.value = ''
}
function clearReviewPhotos() {
  for (const photo of reworkPhotos.value) URL.revokeObjectURL(photo.url)
  reworkPhotos.value = []
}
watch(reviewAction, clearReviewPhotos, { flush: 'sync' })
onUnmounted(clearReviewPhotos)
function selectReviewPhotos(event: globalThis.Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (reviewSubmitting.value || reviewAction.value !== 'rework') return
  reviewError.value = ''
  if (files.length + reworkPhotos.value.length > 3) {
    reviewError.value = '最多添加3张照片，请重新选择。'
    return
  }
  for (const file of files) {
    if (!/^image\/(jpeg|png|webp)$/.test(file.type) || !file.size || file.size > 5 * 1024 * 1024) {
      reviewError.value = '请选择不超过5 MiB的JPG、PNG或WebP图片。'
      continue
    }
    reworkPhotos.value.push({ file, url: URL.createObjectURL(file) })
  }
}
const reviewOpen = computed({
  get: () => !!reviewAction.value,
  set: (open) => {
    if (!open) reviewAction.value = undefined
  },
})
const now = ref(Date.now())
const confirmationDue = computed(() => Date.parse(detail.value?.confirmationDueAt ?? ''))
const remaining = computed(() => confirmationDue.value - now.value)
const nearDeadline = computed(() => remaining.value < 3 * 24 * 60 * 60 * 1000)
const countdown = computed(() => {
  if (remaining.value <= 0) return '已到自动确认时间，等待系统更新'
  const minutes = Math.ceil(remaining.value / 60000)
  const days = Math.floor(minutes / 1440)
  const hours = Math.floor((minutes % 1440) / 60)
  const time = [days && days + ' 天', hours && hours + ' 小时', minutes % 60 && (minutes % 60) + ' 分钟']
    .filter(Boolean)
    .join(' ')
  return '剩余 ' + time
})
watch(
  [confirmationDue, () => detail.value?.confirmationPaused, () => detail.value?.status],
  ([due, paused, status], _, cleanup) => {
    now.value = Date.now()
    if (status !== 'PENDING_CONFIRM' || paused || !Number.isFinite(due)) return
    const timer = window.setInterval(() => (now.value = Date.now()), 1000)
    cleanup(() => window.clearInterval(timer))
  },
)
function reviewTime(raw: string) {
  return new Intl.DateTimeFormat('zh-CN', {
    dateStyle: 'long',
    timeStyle: 'short',
    hourCycle: 'h23',
  }).format(new Date(raw))
}
function clearRating() {
  stars.value = 0
  ratingComment.value = ''
}
function openReview(action: ReviewAction) {
  clearRating()
  reviewReason.value = ''
  reviewError.value = ''
  reviewAction.value = action
}
async function refreshReviewedOrder(ticketId: string) {
  if (ticketId === id.value) {
    reviewOpen.value = false
    // 操作后的详情留在原工作区；只有重新打开深链接时才按最新归属定位。
    retainedTicket = ticketId
    if (!route.params.id) await router.replace({ name: listName.value, params: { id: ticketId }, query: route.query })
    else reload.value++
  }
  retry.value++
}
async function submitReview() {
  const row = detail.value
  const action = reviewAction.value
  const reason = reviewReason.value.trim()
  if (!row || row.id !== id.value || !action || reviewSubmitting.value || ratingDisabled.value) return
  const version = row.version
  if (action !== 'rate' && (!row.canConfirm || version === undefined)) return
  if (action === 'rate' && row.status !== 'COMPLETED') return
  if (action === 'rework' && !reason) return
  const input = { score: stars.value, comment: ratingComment.value.trim() || undefined }
  reviewSubmitting.value = true
  reviewError.value = ''
  try {
    if (action === 'rate') {
      await submitTicketReview(row.id, input)
    } else if (action === 'confirm' && version !== undefined) {
      await confirmOrder(row.id, version, input.score ? input : undefined)
    } else if (action === 'rework' && version !== undefined) {
      const photos = reworkPhotos.value
      const ids: string[] = []
      for (const photo of photos) {
        photo.id ??= await uploadReworkPhoto(row.id, version, photo.file)
        if (photos !== reworkPhotos.value || row.id !== id.value) return
        ids.push(photo.id)
      }
      await reworkOrder(row.id, version, reason, ids)
    }
    ElMessage.success(action === 'confirm' ? '已确认维修完成' : action === 'rate' ? '评价已提交' : '已退回原维修工')
    await refreshReviewedOrder(row.id)
  } catch (e) {
    const failure = e as ApiError
    if (failure.reason === 'REWORK_PHOTO_INVALID') {
      for (const photo of reworkPhotos.value) photo.id = undefined
    }
    if (
      failure.reason === 'TICKET_ACCEPTANCE_CONFLICT' ||
      (action !== 'rework' && (failure.code === 40901 || failure.code === 40902))
    ) {
      if (row.id === id.value) {
        ElMessage.warning(failure.code === 40902 ? '这张工单已评价，正在刷新。' : failure.message)
      }
      await refreshReviewedOrder(row.id)
    } else if (row.id === id.value) {
      reviewError.value = e instanceof Error ? e.message : '提交失败，请重试'
    }
  } finally {
    reviewSubmitting.value = false
  }
}

const nextReviewDeadline = computed(() => {
  if (props.history || !profile.supported) return Infinity
  const rows = [...(data.value?.result.items ?? []), detail.value]
  const expiration = rows.flatMap((row) =>
    row?.pendingReview && row.confirmedAt ? [Date.parse(row.confirmedAt) + 72 * 60 * 60 * 1000] : [],
  )
  return Math.min(...expiration.filter(Number.isFinite))
})
let lastReviewSync = 0
async function syncReviewPlacement() {
  if (document.hidden || !profile.supported || reviewOpen.value || reviewSubmitting.value || chatOpen.value) return
  lastReviewSync = Date.now()
  if (data.value && !loadingList) quietRefresh.value++
  const row = detail.value
  if (!row?.pendingReview) return
  try {
    const fresh = await orderDetail(row.id)
    if (
      detail.value === row &&
      id.value === row.id &&
      fresh.id === row.id &&
      fresh.pendingReview !== row.pendingReview
    ) {
      detail.value = fresh
      reloadRating()
    }
  } catch {
    // 保留当前详情，用户仍可重新打开或手动刷新。
  }
}
watch(
  [nextReviewDeadline, reviewOpen, chatOpen],
  ([deadline, editing, chatting], _, cleanup) => {
    if (!Number.isFinite(deadline) || editing || chatting) return
    let timer: number
    const check = () => {
      // 不取消尚未完成的分页请求，也不由客户端时钟自行决定归档。
      if (loadingList || reviewSubmitting.value) timer = window.setTimeout(check, 1000)
      else void syncReviewPlacement()
    }
    timer = window.setTimeout(check, Math.max(0, deadline - Date.now() + 1000))
    cleanup(() => window.clearTimeout(timer))
  },
  { immediate: true },
)
function syncReviewOnFocus() {
  if (Date.now() - lastReviewSync >= 5000) void syncReviewPlacement()
}
window.addEventListener('focus', syncReviewOnFocus)
document.addEventListener('visibilitychange', syncReviewOnFocus)
onUnmounted(() => {
  window.removeEventListener('focus', syncReviewOnFocus)
  document.removeEventListener('visibilitychange', syncReviewOnFocus)
})

const formalEmergency = ref(false)
const canAttachEmergencyPhotos = ref(false)
const canReportEmergency = computed(() => {
  const row = detail.value
  return (
    row &&
    (simulation || formalEmergency.value) &&
    ['PENDING', 'ASSIGNED', 'PROCESSING', 'IN_PROGRESS'].includes(row.status)
  )
})
if (!simulation)
  void getEmergencyCapability().then((capability) => {
    formalEmergency.value = !!capability?.canReport
    canAttachEmergencyPhotos.value = capability?.canReport === true && capability.canAttachPhotos === true
  })
const emergencyOpen = ref(false),
  submitting = ref(false),
  supplement = ref(''),
  emergencyError = ref(''),
  feedback = ref('')
const emergencyPhotoInput = ref<HTMLInputElement>()
const emergencyPhotos = ref<{ file: File; url: string; id?: string }[]>([])
const emergencyPhotoError = ref('')
const emergencyUncertain = ref(false)
function clearEmergencyPhotos() {
  for (const photo of emergencyPhotos.value) URL.revokeObjectURL(photo.url)
  emergencyPhotos.value = []
  emergencyPhotoError.value = ''
}
function addEmergencyPhotos(files: File[]) {
  if (!canAttachEmergencyPhotos.value || !emergencyOpen.value || submitting.value || !files.length) return
  emergencyPhotoError.value = ''
  if (files.length + emergencyPhotos.value.length > 3) {
    emergencyPhotoError.value = '最多添加3张照片，请重新选择。'
    return
  }
  for (const file of files) {
    if (!/^image\/(jpeg|png|webp)$/.test(file.type) || !file.size || file.size > 5 * 1024 * 1024) {
      emergencyPhotoError.value = '请选择不超过5 MiB的JPG、PNG或WebP图片。'
      continue
    }
    emergencyPhotos.value.push({ file, url: URL.createObjectURL(file) })
  }
}
function selectEmergencyPhotos(event: globalThis.Event) {
  const input = event.target as HTMLInputElement
  addEmergencyPhotos(Array.from(input.files ?? []))
  input.value = ''
}
function pasteEmergencyPhotos(event: ClipboardEvent) {
  if (!canAttachEmergencyPhotos.value || submitting.value) return
  const files = Array.from(event.clipboardData?.files ?? []).filter((file) => file.type.startsWith('image/'))
  if (!files.length) return
  event.preventDefault()
  addEmergencyPhotos(files)
}
function removeEmergencyPhoto(index: number) {
  const [photo] = emergencyPhotos.value.splice(index, 1)
  if (photo) URL.revokeObjectURL(photo.url)
  emergencyPhotoError.value = ''
}
let lastBody = '',
  requestKey = ''
watch(
  emergencyOpen,
  (open) => {
    if (!open && !emergencyUncertain.value) clearEmergencyPhotos()
  },
  { flush: 'sync' },
)
onUnmounted(clearEmergencyPhotos)
watch(id, () => {
  emergencyUncertain.value = false
  clearEmergencyPhotos()
  reviewOpen.value = false
  emergencyOpen.value = false
  feedback.value = ''
  supplement.value = ''
  emergencyError.value = ''
})
async function escalate() {
  const ticketId = id.value,
    description = supplement.value.trim()
  if (!description || submitting.value) return
  const photos = emergencyPhotos.value
  submitting.value = true
  emergencyError.value = ''
  emergencyPhotoError.value = ''
  let registering = false
  try {
    const attachmentIds: string[] = []
    if (canAttachEmergencyPhotos.value) {
      for (const photo of photos) {
        photo.id ??= await uploadEmergencyPhoto(ticketId, photo.file)
        if (ticketId !== id.value || photos !== emergencyPhotos.value || !emergencyOpen.value) return
        attachmentIds.push(photo.id)
      }
    }
    const body = JSON.stringify([ticketId, description, attachmentIds])
    if (body !== lastBody) {
      lastBody = body
      requestKey = crypto.randomUUID()
    }
    registering = true
    const result = await registerEmergency(requestKey, {
      ticketId,
      description,
      ...(attachmentIds.length ? { attachmentIds } : {}),
    })
    if (ticketId !== id.value || photos !== emergencyPhotos.value) return
    feedback.value = (simulation ? '模拟事件 #' : '险情事件 #') + result.id + ' 已登记或合并，登记不代表已接管。'
    emergencyUncertain.value = false
    lastBody = ''
    supplement.value = ''
    emergencyOpen.value = false
  } catch (e) {
    if (ticketId === id.value && photos === emergencyPhotos.value) {
      const failure = e as ApiError
      if (!registering) {
        emergencyPhotoError.value = '图片上传失败，请重试。' + (failure.code === undefined ? '' : failure.message)
        return
      }
      // 网络结果不确定时，关闭并重开同一工单仍应使用原草稿与请求身份。
      emergencyUncertain.value = !simulation && (failure.code === undefined || (failure.status ?? 0) >= 500)
      if (failure.reason === 'EMERGENCY_PHOTO_INVALID') {
        for (const photo of photos) photo.id = undefined
      }
      emergencyError.value = emergencyUncertain.value
        ? '暂无法确认登记结果。原请求已保留，请原内容重试并立即联系校园安全值班渠道。'
        : failure.message
    }
  } finally {
    submitting.value = false
  }
}
</script>
<template>
  <main class="mobile-orders" :class="history ? 'min-w-0' : 'mx-auto w-[92%] max-w-[1080px] py-6'">
    <RouterLink
      v-if="history && !id"
      :to="{ name: 'user-me' }"
      class="mobile-history-back mb-3 flex min-h-touch w-fit items-center gap-2 text-body-sm text-link min-[821px]:hidden"
    >
      <Icon icon="ph:arrow-left" aria-hidden="true" /><span class="sr-only">返回个人中心</span>
    </RouterLink>
    <div v-if="wide || !id" class="mobile-orders-heading mb-5 flex items-start justify-between">
      <h1 class="font-semibold" :class="history ? 'text-title md:text-display' : 'text-display'">
        {{ history ? '历史工单' : '我的工单' }}
      </h1>
      <RouterLink
        v-if="!history"
        to="/user/report"
        class="flex items-center gap-1 rounded-full bg-primary px-4 py-2 text-body-sm text-primary-on hover:bg-primary-hover"
        ><Icon icon="ph:plus" />我要报修</RouterLink
      >
    </div>
    <RouterLink
      v-else-if="!chatOpen"
      class="mobile-order-detail-back mb-4 flex items-center gap-1 text-link"
      :to="{ name: listName, params: { id: undefined }, query: listQuery }"
      replace
      ><Icon class="rotate-180" icon="ph:caret-right" /><span class="mobile-detail-back-label">{{
        history ? '返回历史工单' : '返回我的工单'
      }}</span
      ><strong class="mobile-detail-page-title hidden">工单详情</strong></RouterLink
    >
    <p v-if="history && !profile.supported" role="status" class="rounded-table border border-line bg-surface p-4">
      当前版本暂未开放历史工单。
    </p>
    <div
      v-else
      class="order-workspace grid items-start gap-5"
      :class="wide && (id || !data) ? 'grid-cols-2' : 'grid-cols-1'"
    >
      <section
        v-show="wide || !id"
        class="mobile-order-list min-w-0 overflow-hidden rounded-xl border border-line bg-surface shadow-card"
      >
        <div class="px-3 pt-3 md:px-5 md:pt-4">
          <div
            v-sliding-selection="'orders'"
            class="order-status-tabs"
            :class="{ 'order-status-tabs-compact': tabs.length === 4 }"
            role="group"
            aria-label="工单状态筛选"
          >
            <button
              v-for="tab in tabs"
              :key="tab"
              type="button"
              :aria-pressed="status === tab"
              @click="change('status', tab)"
            >
              {{ labels[tab] || '全部' }}
            </button>
          </div>
        </div>
        <div class="mobile-order-filters flex flex-wrap items-center gap-2 px-3 py-3 md:px-5">
          <div class="flex min-w-0 flex-1 items-center">
            <el-select
              aria-label="故障分类"
              placeholder="全部分类"
              clearable
              :model-value="category || undefined"
              @change="change('categoryId', $event)"
              ><el-option v-for="cat in data?.categories" :key="cat.id" :value="cat.id" :label="cat.name"
            /></el-select>
          </div>
          <div class="mobile-order-date flex min-w-0 flex-1 items-center">
            <el-config-provider :locale="zhCn">
              <el-date-picker
                style="width: 100%"
                type="date"
                aria-label="报修日期"
                placeholder="不限时间"
                value-format="YYYY-MM-DD"
                popper-class="order-date-popper"
                :model-value="date"
                @update:model-value="change('date', typeof $event === 'string' ? $event : undefined)"
              />
            </el-config-provider>
            <Icon icon="ph:caret-down" class="mobile-date-chevron hidden" aria-hidden="true" />
          </div>
          <span v-if="data" aria-live="polite" class="text-caption text-ink-caption max-[480px]:basis-full"
            >共 {{ data.result.total }} 条</span
          >
        </div>
        <div v-if="reviewFilterUnavailable" role="status" class="p-8 text-center">
          <p>此筛选待后端更新，已完成工单可在历史中查看。</p>
          <button class="text-link" @click="retry++">重试</button>
          <RouterLink class="ml-3 text-link" :to="{ name: 'user-history' }">历史工单</RouterLink>
        </div>
        <AdminEmptyState v-else-if="failed" error icon="ph:cloud-slash" title="工单加载失败" class="p-4">
          <el-button round @click="retry++">重试</el-button>
          <RouterLink v-if="filtered" class="text-link" :to="{ name: listName, params: { id: undefined } }"
            >清空筛选</RouterLink
          >
        </AdminEmptyState>
        <AppSkeleton v-else-if="!data" variant="list" :rows="6" label="正在加载工单…" />
        <template v-else-if="data.result.items.length">
          <OrderRow
            v-for="row in data.result.items"
            :key="row.id"
            :row="row"
            :destination="{ name: listName, params: { id: row.id }, query: listQuery }"
            :selected="wide && row.id === id"
            :chat-unread="chat.unreadFor(row.id)"
            :can-review="historyReviewable.includes(row.id)"
            :history="history"
          />
          <div
            class="flex items-center justify-center gap-4 border-t border-line py-4 text-body-sm text-ink-caption"
            :class="{ 'mobile-pagination-complete': data.result.total <= data.result.size }"
          >
            <template v-if="data.result.total > data.result.size">
              <el-button :disabled="page === 1" @click="change('page', String(page - 1))">上一页</el-button>
              {{ page }} / {{ Math.ceil(data.result.total / data.result.size) }}
              <el-button
                :disabled="page * data.result.size >= data.result.total"
                @click="change('page', String(page + 1))"
                >下一页</el-button
              > </template
            ><span v-else>已显示全部工单</span>
          </div>
        </template>
        <div v-else class="grid justify-items-center gap-3 border-t border-line py-12 text-ink-secondary">
          <Icon icon="ph:clipboard-text" class="h-9 w-9" />
          <p>
            {{
              status === pendingReviewStatus && !category && !date
                ? '暂无待评价工单'
                : filtered
                  ? '没有符合条件的工单'
                  : history
                    ? '暂无历史工单'
                    : profile.supported
                      ? '暂无当前工单'
                      : '还没有报修记录'
            }}
          </p>
          <RouterLink
            v-if="filtered || !history"
            class="text-link"
            :to="filtered ? { name: listName, params: { id: undefined } } : '/user/report'"
            >{{ filtered ? '清空筛选' : '去报修' }}</RouterLink
          >
        </div>
      </section>
      <section
        v-if="id"
        ref="panel"
        tabindex="-1"
        aria-label="工单详情"
        class="mobile-user-order-detail min-w-0 break-words rounded-xl border border-line bg-surface p-4 shadow-card outline-none md:p-6"
      >
        <AdminEmptyState v-if="error" error icon="ph:cloud-slash" :title="error">
          <el-button round @click="reload++">重试</el-button>
          <RouterLink
            v-if="wide && route.params.id"
            class="text-link"
            :to="{ name: listName, params: { id: undefined }, query: listQuery }"
            >返回列表</RouterLink
          >
        </AdminEmptyState>
        <AppSkeleton v-else-if="!detail" variant="detail" :rows="6" label="正在加载工单详情…" />
        <TicketChatPanel
          v-else-if="chatOpen"
          :key="detail.id"
          :ticket-id="detail.id"
          :title="titleOf(detail)"
          :person="detail.assigneeName"
          :location="[detail.building, detail.room].filter(Boolean).join(' · ')"
          :category="detail.categoryName"
          :mobile="phone"
          role="reporter"
          @back="closeChat"
          @loaded="loadedChat"
        />
        <template v-else>
          <div class="mobile-user-detail-content">
            <div class="flex items-start justify-between gap-3">
              <h2 class="min-w-0 text-title font-semibold">{{ titleOf(detail) }}</h2>
              <el-tag
                class="mobile-detail-status-repeat"
                disable-transitions
                round
                :type="tagType(reporterOrderStatus(detail))"
                >{{ labels[reporterOrderStatus(detail)] || detail.status }}</el-tag
              >
            </div>
            <div class="mt-2 flex flex-wrap items-center justify-between gap-x-3">
              <p class="min-w-0 break-all text-caption text-ink-caption">
                <span class="max-[359px]:sr-only">工单号 </span>{{ detail.ticketNo }}
              </p>
              <el-button
                v-if="canReportEmergency"
                link
                class="min-h-11 shrink-0 sm:min-h-8"
                @click="emergencyOpen = true"
              >
                <span class="inline-flex items-center gap-1 text-body-sm font-medium text-danger-fg">
                  <Icon icon="ph:warning" class="size-4" aria-hidden="true" />
                  {{ feedback || detail.emergencyPhase ? '补充现场情况' : '报告紧急情况' }}
                </span>
              </el-button>
            </div>
            <p
              v-if="canReportEmergency && (feedback || simulation)"
              role="status"
              class="mt-1 text-body-sm text-ink-secondary"
            >
              {{ feedback || '模拟演练 · 不会发送真实通知' }}
            </p>
            <p
              v-if="!simulation && canReportEmergency && detail.emergencyPhase"
              role="status"
              class="mt-3 text-body-sm"
              :class="detail.emergencyPhase === 'ALERT' ? 'text-danger-fg' : 'text-ink-secondary'"
            >
              {{ detail.emergencyPhase === 'ALERT' ? '险情仍未解除，继续关联本工单跟踪。' : '紧急情况仍待核查。' }}
            </p>
            <TicketInformation :detail="detail" :compact="phone" class="mobile-user-detail-info mt-4" />
          </div>
          <section class="mobile-user-progress mt-6 border-t border-line pt-5" aria-labelledby="repair-progress-title">
            <div class="mobile-user-progress-card">
              <h3 id="repair-progress-title" class="mb-3 font-semibold">
                <span class="mobile-progress-desktop">维修进度</span
                ><span class="mobile-user-progress-status hidden">{{
                  currentProgress.title || labels[detail.status]
                }}</span>
              </h3>
              <TicketRepairProgress :status="detail.status">
                <div class="flex flex-wrap gap-x-3 gap-y-1 rounded-control bg-primary-subtle p-3 text-body-sm">
                  <span class="text-ink-secondary">当前状态</span>
                  <span class="font-semibold">{{ currentProgress.title }}</span>
                </div>
              </TicketRepairProgress>
            </div>
            <div class="mobile-user-progress-related">
              <div class="mt-3 flex min-w-0 flex-wrap items-baseline gap-x-3 gap-y-1 text-body-sm">
                <span
                  v-if="detail.status === 'COMPLETED' && currentProgress.title"
                  class="font-semibold text-success-fg"
                >
                  {{ currentProgress.title }}
                </span>
                <span class="break-words text-ink-secondary">
                  {{ detail.assigneeName ? '维修工 · ' + detail.assigneeName : currentProgress.description }}
                </span>
              </div>
              <div
                v-if="
                  detail.status === 'PENDING_CONFIRM' &&
                  (detail.repairCompletedAt ||
                    detail.canConfirm ||
                    detail.confirmationPaused ||
                    detail.confirmationDueAt)
                "
                class="mt-4"
              >
                <dl class="grid grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-2 text-body-sm">
                  <template v-if="detail.repairCompletedAt">
                    <dt class="text-ink-caption">维修完成时间</dt>
                    <dd>
                      <time :datetime="detail.repairCompletedAt">{{ reviewTime(detail.repairCompletedAt) }}</time>
                    </dd>
                  </template>
                  <template v-if="!detail.confirmationPaused && detail.confirmationDueAt">
                    <dt class="text-ink-caption">自动确认时间</dt>
                    <dd>
                      <time :datetime="detail.confirmationDueAt">{{ reviewTime(detail.confirmationDueAt) }}</time>
                    </dd>
                  </template>
                </dl>
                <p
                  v-if="detail.confirmationPaused || Number.isFinite(confirmationDue)"
                  class="mt-3 flex items-start gap-2 rounded-control px-3 py-2 text-body-sm"
                  :class="
                    detail.confirmationPaused || nearDeadline
                      ? 'bg-warning-bg text-warning-fg'
                      : 'bg-primary-subtle text-ink-secondary'
                  "
                >
                  <Icon icon="ph:clock" class="h-4 w-4 shrink-0 self-center" aria-hidden="true" />
                  <span>{{ detail.confirmationPaused ? '险情尚未解除，自动确认已暂停' : countdown }}</span>
                </p>
                <div v-if="detail.canConfirm" class="mt-3 flex flex-wrap gap-2">
                  <el-button
                    class="!ml-0 max-md:min-h-[var(--bx-size-touch)]"
                    type="primary"
                    :disabled="reviewSubmitting"
                    @click="openReview('confirm')"
                  >
                    确认完成
                  </el-button>
                  <el-button
                    class="!ml-0 max-md:min-h-[var(--bx-size-touch)]"
                    :disabled="reviewSubmitting"
                    @click="openReview('rework')"
                  >
                    维修未解决
                  </el-button>
                </div>
              </div>
              <p v-if="detail.status === 'COMPLETED' && detail.confirmedAt" class="mt-3 text-body-sm text-success-fg">
                确认时间 <time :datetime="detail.confirmedAt">{{ reviewTime(detail.confirmedAt) }}</time>
              </p>
              <section
                v-if="detail.status === 'COMPLETED'"
                class="mt-4 border-t border-line pt-3"
                aria-label="维修评价"
              >
                <h4 class="mb-2 text-body-sm font-semibold">维修评价</h4>
                <AppSkeleton v-if="ratingLoading" variant="text" :rows="2" label="正在读取评价…" />
                <p v-else-if="ratingError" role="alert" class="text-body-sm">
                  {{ ratingError }} <el-button link type="primary" @click="reloadRating">重试</el-button>
                </p>
                <TicketReviewRecord v-else-if="availability?.review" :review="availability.review" />
                <template v-else-if="ratingReady">
                  <el-button :disabled="reviewSubmitting" @click="openReview('rate')">去评价</el-button>
                  <p v-if="detail.pendingReview" class="mt-2 text-body-sm text-ink-caption">
                    评价后会归入历史。确认满 72 小时后也会自动归入历史，仍可补评。
                  </p>
                </template>
                <p v-else class="text-body-sm text-ink-caption">{{ availability?.reason || '暂无评价' }}</p>
              </section>
              <TicketChatEntry
                v-if="chat.enabled && detail.chatAvailable"
                class="mt-4"
                label="联系维修工"
                :person="detail.assigneeName"
                :unread="chat.unreadFor(detail.id)"
                @open="openChat"
              />
              <h4
                id="repair-history-title"
                class="mobile-user-timeline-heading mb-1 mt-4 text-body-sm font-semibold text-ink-secondary"
              >
                <span class="mobile-timeline-desktop">处理记录</span>
                <button
                  class="mobile-timeline-toggle hidden"
                  type="button"
                  :aria-expanded="timelineExpanded"
                  @click="timelineExpanded = !timelineExpanded"
                >
                  处理记录<Icon :icon="timelineExpanded ? 'ph:caret-down' : 'ph:caret-right'" aria-hidden="true" />
                </button>
              </h4>
              <AppCollapse :open="!phone || timelineExpanded"
                ><TicketTimeline :events="events" labelled-by="repair-history-title"
              /></AppCollapse>
            </div>
          </section>
        </template>
      </section>
    </div>
    <el-dialog
      v-model="reviewOpen"
      :align-center="reviewAction === 'rework'"
      :title="reviewAction === 'rework' ? '维修未解决' : reviewAction === 'rate' ? '维修评价' : '确认维修完成'"
      width="min(460px,92vw)"
      :show-close="!reviewSubmitting"
      :close-on-click-modal="false"
      :close-on-press-escape="!reviewSubmitting"
    >
      <div v-if="reviewAction === 'rework'" class="max-h-[calc(100dvh-240px)] space-y-4 overflow-y-auto p-1">
        <div>
          <label for="rework-reason" class="mb-2 block text-body-sm font-semibold">未解决原因</label>
          <el-input
            id="rework-reason"
            v-model="reviewReason"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            required
            :aria-describedby="reviewError ? 'review-error' : undefined"
            :disabled="reviewSubmitting"
            placeholder="请说明仍然存在的问题"
          />
        </div>
        <div class="space-y-2">
          <p class="text-body-sm font-semibold">
            现场照片 <span class="font-normal text-ink-caption">（选填，最多3张）</span>
          </p>
          <input
            ref="photoInput"
            type="file"
            class="hidden"
            accept="image/jpeg,image/png,image/webp"
            multiple
            @change="selectReviewPhotos"
          />
          <el-button v-if="reworkPhotos.length < 3" :disabled="reviewSubmitting" @click="photoInput?.click()"
            >添加照片</el-button
          >
          <ul v-if="reworkPhotos.length" class="space-y-2" aria-label="待提交返工照片">
            <li
              v-for="(photo, index) in reworkPhotos"
              :key="photo.url"
              class="flex min-w-0 items-center gap-2 rounded-control border border-line p-2"
            >
              <img
                :src="photo.url"
                :alt="photo.file.name + '预览'"
                class="size-12 shrink-0 rounded-control object-cover"
              />
              <span class="min-w-0 flex-1 break-words text-caption">{{ photo.file.name }}</span>
              <el-button text :disabled="reviewSubmitting" @click="removeReworkPhoto(index)">移除</el-button>
            </li>
          </ul>
        </div>
      </div>
      <div v-else class="space-y-3">
        <p v-if="reviewAction === 'confirm'" class="text-body-sm">请确认故障已解决。确认后，这张工单将标记为已完成。</p>
        <AppSkeleton v-if="ratingLoading" variant="text" :rows="2" label="正在读取评价资格…" />
        <p v-else-if="ratingError" role="alert" class="text-body-sm">
          {{ ratingError }} <el-button link type="primary" @click="reloadRating">重试</el-button>
        </p>
        <template v-else-if="ratingReady">
          <div class="flex flex-wrap items-center gap-2">
            <span id="rating-stars-label" class="text-body-sm font-semibold">
              维修评分{{ reviewAction === 'confirm' ? '（选填）' : '' }}
            </span>
            <el-rate v-model="stars" aria-labelledby="rating-stars-label" :disabled="reviewSubmitting" />
          </div>
          <div v-if="stars">
            <label for="rating-comment" class="mb-2 block text-body-sm">评价留言（选填）</label>
            <el-input
              id="rating-comment"
              v-model="ratingComment"
              type="textarea"
              :rows="3"
              maxlength="500"
              show-word-limit
              :disabled="reviewSubmitting"
              placeholder="分享这次维修的体验"
            />
          </div>
        </template>
        <p v-else-if="availability?.reason" class="text-body-sm text-ink-caption">{{ availability.reason }}</p>
        <p v-if="ratingReady && stars >= 1 && stars <= 3" class="text-body-sm text-ink-caption">
          {{ reviewAction === 'confirm' ? '管理员将回访，工单仍正常确认完成。' : '管理员将回访，工单不会重新打开。' }}
        </p>
        <el-button
          v-if="reviewAction === 'confirm' && (stars || ratingComment)"
          link
          :disabled="reviewSubmitting"
          @click="clearRating"
          >清除评价</el-button
        >
      </div>
      <p v-if="reviewError" id="review-error" role="alert" class="mt-2 text-body-sm text-danger-fg">
        {{ reviewError }}
      </p>
      <template #footer>
        <el-button :disabled="reviewSubmitting" @click="reviewOpen = false">取消</el-button>
        <el-button
          type="primary"
          :loading="reviewSubmitting"
          :disabled="ratingDisabled || (reviewAction === 'rework' && !reviewReason.trim())"
          @click="submitReview"
          >{{
            reviewAction === 'rework'
              ? '提交返工'
              : reviewAction === 'rate'
                ? '提交评价'
                : stars
                  ? '确认并评价'
                  : '确认完成'
          }}</el-button
        >
      </template>
    </el-dialog>
    <el-dialog
      v-if="simulation || formalEmergency"
      v-model="emergencyOpen"
      title="报告紧急情况"
      :align-center="canAttachEmergencyPhotos"
      width="min(460px,92vw)"
      :show-close="!submitting"
      :close-on-click-modal="false"
      :close-on-press-escape="!submitting"
    >
      <div
        :class="canAttachEmergencyPhotos && 'max-h-[calc(100dvh-210px)] overflow-y-auto p-1'"
        @paste="pasteEmergencyPhotos"
      >
        <p class="mb-3">
          {{ simulation ? '模拟登记至' : '确认紧急情况并登记至' }}原工单
          {{ detail?.ticketNo }}。不会更换已指派的维修工。
        </p>
        <p v-if="!simulation" class="mb-3 text-body-sm text-ink-secondary">
          站内提醒不能保证离线送达，请同时联系校园安全值班渠道。
        </p>
        <el-input
          v-model="supplement"
          aria-label="现场描述"
          type="textarea"
          :rows="4"
          maxlength="1000"
          show-word-limit
          :disabled="submitting"
          placeholder="请补充最新现场情况"
        />
        <div v-if="canAttachEmergencyPhotos" class="mt-4 space-y-2">
          <p class="text-body-sm font-semibold">
            现场照片 <span class="font-normal text-ink-caption">（选填，最多3张）</span>
          </p>
          <input
            ref="emergencyPhotoInput"
            type="file"
            class="hidden"
            accept="image/jpeg,image/png,image/webp"
            multiple
            @change="selectEmergencyPhotos"
          />
          <div v-if="emergencyPhotos.length < 3" class="flex flex-wrap items-center gap-2">
            <el-button :disabled="submitting" @click="emergencyPhotoInput?.click()">添加照片</el-button>
            <span class="text-caption text-ink-caption">也可按 Ctrl+V 粘贴截图</span>
          </div>
          <ul v-if="emergencyPhotos.length" class="space-y-2" aria-label="待提交现场照片">
            <li
              v-for="(photo, index) in emergencyPhotos"
              :key="photo.url"
              class="flex min-w-0 items-center gap-2 rounded-control border border-line p-2"
            >
              <img
                :src="photo.url"
                :alt="photo.file.name + '预览'"
                class="size-12 shrink-0 rounded-control object-cover"
              />
              <span class="min-w-0 flex-1 break-words text-caption">{{ photo.file.name }}</span>
              <el-button text :disabled="submitting" @click="removeEmergencyPhoto(index)">移除</el-button>
            </li>
          </ul>
          <p v-if="emergencyPhotoError" role="alert" class="text-body-sm text-danger-fg">{{ emergencyPhotoError }}</p>
        </div>
        <p v-if="emergencyError" role="alert" class="mt-2 text-danger-fg">{{ emergencyError }}</p>
      </div>
      <template #footer
        ><el-button :disabled="submitting" @click="emergencyOpen = false">取消</el-button
        ><el-button type="primary" :loading="submitting" :disabled="!supplement.trim()" @click="escalate">{{
          simulation ? '提交现场情况' : '确认紧急并登记'
        }}</el-button></template
      >
    </el-dialog>
  </main>
</template>

<style scoped>
.order-status-tabs {
  display: inline-grid;
  max-width: 100%;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: var(--bx-space-half);
  padding: var(--bx-space-segment-inset);
  border-radius: var(--bx-radius-group);
  background: var(--bx-color-surface-sunken);
}
.order-status-tabs-compact {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
@media (min-width: 901px) {
  .order-workspace {
    container-type: inline-size;
  }
  .order-status-tabs {
    display: grid;
    width: min(100%, calc((100cqi - var(--bx-space-5)) / 2 - 2 * var(--bx-space-5) - 2px));
  }
}
.order-status-tabs button {
  min-height: var(--bx-size-control);
  padding-inline: var(--bx-space-3);
  border-radius: var(--bx-radius-picker-option);
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-13);
  white-space: nowrap;
}
.order-status-tabs button:hover {
  color: var(--bx-color-link);
}
.order-status-tabs button[aria-pressed='true'] {
  background: var(--bx-color-surface);
  color: var(--bx-color-link);
  box-shadow: var(--bx-shadow-sm);
  font-weight: var(--bx-font-semibold);
}
.order-status-tabs[data-sliding-ready] button[aria-pressed='true'] {
  background: transparent;
  box-shadow: none;
}
.order-status-tabs button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
@media (max-width: 767px) {
  .order-status-tabs {
    display: grid;
    width: 100%;
  }
  .order-status-tabs button {
    min-height: var(--bx-size-touch);
    padding-inline: var(--bx-space-1);
    font-size: var(--bx-text-12);
  }
}

@media (max-width: 359px) {
  :global(.order-date-popper .el-date-picker) {
    width: calc(100vw - var(--bx-space-4));
  }
  :global(.order-date-popper .el-picker-panel__content) {
    width: auto;
    margin-inline: var(--bx-space-3);
  }
}
</style>
