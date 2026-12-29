<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter, type LocationQuery, type RouteLocationRaw } from 'vue-router'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import NoticeList from '@/components/NoticeList.vue'
import { importJobs, type Job } from '@/api/users'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import { assignedTask } from '@/api/dispatch'
import { orderDetail, pendingReviewStatus } from '@/api/progress'
import { finishedTicket, reporterOrderInHistory, ticketLocation } from '@/router/profileRoutes'
import { useNotificationStore, type ReadClearScope } from '@/stores/notifications'
import type { NotificationRole } from './notificationTargets'

const props = defineProps<{ role: NotificationRole; legacyHazards?: boolean; openFromRoute?: boolean }>()
const emit = defineEmits<{ closed: [] }>()
const auth = useAuthStore()
const profile = useProfileStore()
const router = useRouter()
const store = useNotificationStore()
const open = ref(false)
const trigger = ref<HTMLButtonElement>()
const heading = ref<HTMLElement>()
const clearTrigger = ref<HTMLButtonElement>()
const clearOpen = ref(false)
const clearScope = ref<ReadClearScope>()
let clearCompleted = false
const noticeList = ref<InstanceType<typeof NoticeList>>()
const recent = ref<Job[]>([])
const importsLoading = ref(false)
const importsError = ref('')
const adminImports = computed(() => props.role === 'admin' && auth.user?.roles.includes('ADMIN') === true)
const errors = computed(() => [store.error, importsError.value].filter(Boolean).join('；'))
let importRequest = 0
let closingForNavigation = false
let navigating = 0

async function refreshImports() {
  if (!adminImports.value || importsLoading.value) return
  const request = ++importRequest
  importsLoading.value = true
  try {
    const page = await importJobs(1)
    if (request !== importRequest || !adminImports.value) return
    recent.value = page.items
    importsError.value = ''
  } catch {
    if (request === importRequest && adminImports.value) importsError.value = '暂时无法加载导入通知'
  } finally {
    if (request === importRequest) importsLoading.value = false
  }
}
function refreshAll(reproject = false) {
  void store.refresh(reproject)
  void refreshImports()
}
function show() {
  closingForNavigation = false
  open.value = true
  refreshAll(true)
}
function closed() {
  clearOpen.value = false
  if (!closingForNavigation) trigger.value?.focus({ preventScroll: true })
  emit('closed')
}
async function mark(id: string) {
  if (await store.mark(id)) {
    await nextTick()
    if (open.value) noticeList.value?.focusRead(id)
  }
}
async function markAll() {
  if (await store.markAll()) {
    await nextTick()
    if (open.value) heading.value?.focus({ preventScroll: true })
  }
}

async function dismiss(id: string) {
  if (await store.dismiss(id)) {
    await nextTick()
    if (open.value) heading.value?.focus({ preventScroll: true })
  }
}
function showClear() {
  const scope = store.captureReadClear()
  if (!scope) return
  clearScope.value = scope
  clearCompleted = false
  clearOpen.value = true
}
async function confirmClear() {
  const scope = clearScope.value
  if (!scope) return
  if (await store.clearRead(scope)) {
    clearCompleted = true
    clearOpen.value = false
  } else {
    clearOpen.value = false
  }
}
function clearClosed() {
  clearScope.value = undefined
  if (!open.value) return
  if (!clearCompleted && !clearTrigger.value?.disabled) clearTrigger.value?.focus({ preventScroll: true })
  else heading.value?.focus({ preventScroll: true })
}

/** 导航只保留工单筛选键，不能转交其他功能的 query 数据。 */
function orderFilters(query: LocationQuery, active: boolean) {
  const valid: Record<string, RegExp> = {
    status:
      /^(PENDING|PROCESSING|PENDING_CONFIRM|COMPLETED|ASSIGNED|IN_PROGRESS|REJECTED|CANCELLED|NEEDS_DISPATCH|PENDING_APPROVAL)$/,
    categoryId: /^[1-9]\d*$/,
    date: /^\d{4}-\d{2}-\d{2}$/,
    page: /^[1-9]\d*$/,
  }
  return Object.fromEntries(
    Object.entries(valid).flatMap(([key, check]) => {
      const value = query[key]
      return typeof value === 'string' &&
        (check.test(value) || (active && key === 'status' && value === pendingReviewStatus))
        ? [[key, value]]
        : []
    }),
  )
}

/** 只在精确目标完成授权读取时标读本人通知，导航不执行业务动作。 */
async function openTarget(to: RouteLocationRaw, noticeId?: string) {
  const read = store.captureNoticeRead(noticeId)
  let target = router.resolve(to)
  const current = router.currentRoute.value
  const session = auth.token
  const run = ++navigating
  try {
    // 同一通知可能指向早已结束的工单；按实际已授权状态确定专页，不从列表猜测。
    if (profile.supported && (target.name === 'user-orders' || target.name === 'worker-tasks')) {
      const reporter = target.name === 'user-orders'
      const id = reporter ? target.params.id : target.query.ticket
      if (typeof id !== 'string') return
      const ticket = reporter ? await orderDetail(id) : await assignedTask(id)
      if (run !== navigating || auth.token !== session || !open.value || router.currentRoute.value !== current) return
      if (String(ticket.id) !== id) throw new Error('工单不匹配')
      target = router.resolve(
        ticketLocation(
          reporter ? 'user' : 'worker',
          reporter ? reporterOrderInHistory(ticket) : finishedTicket(ticket.status),
          id,
          target.query.chat === '1',
        ),
      )
    }
    // 仅当目标和当前分桶相同时保留原筛选，避免把终态筛选带进当前工单。
    const destination =
      (target.name === 'user-orders' || target.name === 'user-history') && target.name === current.name
        ? {
            path: target.path,
            query: {
              ...orderFilters(current.query, target.name === 'user-orders'),
              ...(target.query.chat === '1' ? { chat: '1' } : {}),
            },
            hash: target.hash,
          }
        : target.fullPath
    const expected = router.resolve(destination)
    await router.push(destination)
    if (run !== navigating || auth.token !== session) return
    if (router.currentRoute.value.fullPath !== expected.fullPath) {
      ElMessage.warning('当前无权查看该通知关联的内容，或内容已不可用')
      return
    }
    closingForNavigation = true
    open.value = false
    const name = expected.name
    await nextTick()
    if (router.currentRoute.value.fullPath !== expected.fullPath) return
    if (
      name === 'admin-tickets' &&
      typeof expected.params.id === 'string' &&
      run === navigating &&
      auth.token === session
    )
      store.openedTarget(name, expected.params.id, read)
    if ((name === 'user-orders' || name === 'user-history') && typeof expected.params.id === 'string')
      store.openedTarget(name, expected.params.id, read, expected.query.chat === '1')
    if (
      (name === 'worker-tasks' || name === 'worker-history' || name === 'admin-dispatch') &&
      typeof expected.query.ticket === 'string'
    )
      store.openedTarget(name, expected.query.ticket, read, expected.query.chat === '1')
    if ((name === 'admin-emergencies' || name === 'duty-emergencies') && typeof expected.query.event === 'string')
      store.openedTarget(name, expected.query.event, read)
  } catch {
    if (run === navigating && auth.token === session) ElMessage.warning('当前无权查看该通知关联的内容，或内容已不可用')
  }
}
watch([() => auth.user?.id, () => auth.token, adminImports], ([, , allowed], old) => {
  ++importRequest
  recent.value = []
  importsError.value = ''
  importsLoading.value = false
  if (old && (old[0] !== auth.user?.id || old[1] !== auth.token)) {
    open.value = false
    clearOpen.value = false
    clearScope.value = undefined
  }
  if (allowed && open.value) void refreshImports()
})
watch(
  () => store.dismissalEnabled,
  (enabled) => {
    if (!enabled) {
      clearOpen.value = false
      clearScope.value = undefined
    }
  },
)
watch(
  () => props.legacyHazards && adminImports.value,
  (enabled) => {
    if (props.role === 'admin') store.setLegacyHazards(!!enabled)
  },
  { immediate: true },
)
watch(
  () => props.openFromRoute,
  (requested) => {
    if (requested) show()
  },
  { immediate: true },
)
</script>

<template>
  <button
    ref="trigger"
    type="button"
    class="notice-bell relative grid h-touch w-touch shrink-0 place-items-center rounded-full text-ink-secondary hover:bg-surface-sunken md:h-tool md:w-tool"
    :aria-label="store.unread ? '通知，' + store.unread + ' 条未读' : '通知'"
    aria-haspopup="dialog"
    :aria-expanded="open"
    @click="show"
  >
    <Icon icon="ph:bell" width="22" aria-hidden="true" />
    <span v-if="store.unread" class="notice-bell-count" aria-hidden="true">{{
      store.unread > 99 ? '99+' : store.unread
    }}</span>
  </button>
  <el-dialog
    v-model="open"
    title="通知"
    class="reference-dialog unified-notice-dialog"
    append-to-body
    align-center
    @closed="closed"
  >
    <template #header="{ titleId }">
      <AdminDialogHeading
        :id="titleId"
        title="通知"
        :subtitle="adminImports ? '站内与导入通知' : '我的站内通知'"
        icon="ph:bell"
      />
    </template>
    <section class="notice-section" aria-label="通知列表区域">
      <header class="unified-notice-heading">
        <h3 ref="heading" tabindex="-1">全部通知</h3>
        <span class="unified-notice-count" aria-live="polite">{{ store.unread }} 条未读</span>
        <div v-if="store.mode === 'feed'" class="unified-notice-actions">
          <button
            class="unified-read-all"
            type="button"
            :disabled="!store.canMarkAll || store.mutating"
            @click="markAll"
          >
            {{ store.markingAll ? '标记中…' : '全部已读' }}
          </button>
          <button
            v-if="store.dismissalEnabled"
            ref="clearTrigger"
            class="unified-clear-read"
            type="button"
            :disabled="!store.canClearRead"
            @click="showClear"
          >
            {{ store.clearing ? '清除中…' : '清除全部已读' }}
          </button>
        </div>
      </header>
      <NoticeList
        ref="noticeList"
        :items="store.rows"
        :role="role"
        :imports="adminImports ? recent : undefined"
        :marking="store.marking"
        :block-marks="store.markingAll || !!store.deleting || store.clearing"
        :dismissal-enabled="store.dismissalEnabled"
        :deleting="store.deleting"
        :disable-deletion="store.mutating"
        :busy="store.loading || importsLoading"
        :error="errors"
        empty-title="暂无通知"
        @mark="mark"
        @dismiss="dismiss"
        @retry="refreshAll(true)"
        @activate="openTarget"
      />
      <footer v-if="store.nextPage" class="unified-notice-footer">
        <el-button text :loading="store.paging" @click="store.loadMore">加载更多通知</el-button>
      </footer>
    </section>
  </el-dialog>
  <el-dialog
    v-if="store.dismissalEnabled"
    v-model="clearOpen"
    title="清除已读"
    class="reference-dialog notice-clear-dialog"
    append-to-body
    align-center
    :close-on-click-modal="!store.clearing"
    :close-on-press-escape="!store.clearing"
    :show-close="!store.clearing"
    @closed="clearClosed"
  >
    <template #header="{ titleId }">
      <AdminDialogHeading :id="titleId" title="清除已读" subtitle="仅影响本人通知" icon="ph:trash" danger />
    </template>
    <p class="text-body text-ink-secondary">
      清除当前快照内
      {{ clearScope?.count ?? 0 }} 条已读通知（含未加载记录）。未读、确认期间新读的通知及工单、险情不受影响。
    </p>
    <template #footer>
      <el-button :disabled="store.clearing" @click="clearOpen = false">取消</el-button>
      <el-button type="danger" :loading="store.clearing" @click="confirmClear">确认清除</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.notice-bell:focus-visible,
.unified-read-all:focus-visible,
.unified-clear-read:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.notice-bell-count {
  position: absolute;
  inset-block-start: 0;
  inset-inline-end: 0;
  display: grid;
  min-inline-size: var(--bx-space-4);
  min-block-size: var(--bx-space-4);
  place-items: center;
  padding-inline: var(--bx-space-1);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-danger-bg);
  color: var(--bx-color-danger-fg);
  font-size: var(--bx-text-12);
  line-height: var(--bx-leading-tight);
  white-space: nowrap;
}
.unified-notice-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-2);
  padding-block-end: var(--bx-space-2);
  border-bottom: 1px solid var(--bx-border-divider);
}
.unified-notice-heading h3 {
  font-size: var(--bx-text-16);
  font-weight: var(--bx-font-semibold);
}
.unified-notice-count {
  padding: var(--bx-space-1) var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-primary-subtle);
  color: var(--bx-color-link);
  font-size: var(--bx-text-12);
  white-space: nowrap;
}
.unified-notice-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  margin-inline-start: auto;
  gap: var(--bx-space-1);
}
.unified-read-all,
.unified-clear-read {
  min-block-size: var(--bx-space-8);
  padding-inline: var(--bx-space-2);
  border-radius: var(--bx-radius-md);
  background: transparent;
  color: var(--bx-color-link);
  font-size: var(--bx-text-12);
  font-weight: var(--bx-font-medium);
  text-decoration: none;
  white-space: nowrap;
}
.unified-read-all:hover:not(:disabled),
.unified-read-all:focus-visible {
  background: var(--bx-color-primary-subtle);
  text-decoration: none;
}
.unified-clear-read {
  color: var(--bx-color-danger-fg);
}
.unified-clear-read:hover:not(:disabled),
.unified-clear-read:focus-visible {
  background: var(--bx-color-danger-bg);
  text-decoration: none;
}
.unified-read-all:disabled,
.unified-clear-read:disabled {
  color: var(--bx-text-disabled);
}
:global(.el-dialog.unified-notice-dialog) {
  max-block-size: calc(100dvh - var(--bx-space-8));
  overflow-y: auto;
}
.notice-section :deep(.notice-list) {
  max-block-size: min(25rem, 52dvh);
}
.unified-notice-footer {
  display: flex;
  justify-content: center;
  border-top: 1px solid var(--bx-border-divider);
}
</style>
