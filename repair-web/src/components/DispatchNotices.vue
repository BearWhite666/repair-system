<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue'
import { notifications, readNotice, type Notice } from '@/api/dispatch'
import NoticeList from '@/components/NoticeList.vue'

defineProps<{ iconOnly?: boolean }>()
const emit = defineEmits<{ unreadTickets: [string[]] }>()
const items = ref<Notice[]>([])
const unread = ref(0)
const error = ref('')
const open = ref(false)
const busy = ref(false)
const reading = ref('')
const wrapper = ref<HTMLElement>()
function focusTrigger(options?: FocusOptions) {
  wrapper.value?.querySelector<HTMLButtonElement>('.notice-trigger')?.focus(options)
}
const panelId = useId()
let timer = 0
let revision = 0

watch(items, (entries) =>
  emit(
    'unreadTickets',
    entries.filter((entry) => !entry.read && entry.type === 'DISPATCH_ASSIGNED').map((entry) => entry.ticketId),
  ),
)
async function refresh() {
  if (busy.value) return
  const started = revision
  busy.value = true
  try {
    const notices = await notifications()
    if (started !== revision) return
    items.value = notices.items
    unread.value = notices.unread
    error.value = ''
  } catch {
    if (started === revision) error.value = '通知暂时无法读取'
  } finally {
    busy.value = false
  }
}
function toggle() {
  open.value = !open.value
  if (open.value) void refresh()
}
function escape(event: KeyboardEvent) {
  if (!open.value) return
  event.stopPropagation()
  open.value = false
  focusTrigger()
}
function outside(event: PointerEvent) {
  if (event.target instanceof Node && !wrapper.value?.contains(event.target)) open.value = false
}
async function mark(id: string) {
  if (reading.value) return
  reading.value = id
  try {
    await readNotice(id)
    ++revision
    items.value = items.value.map((item) => (item.id === id ? { ...item, read: true } : item))
    unread.value = Math.max(0, unread.value - 1)
    error.value = ''
    await nextTick()
    if (open.value) focusTrigger({ preventScroll: true })
  } catch {
    error.value = '标记失败，请重试'
  } finally {
    reading.value = ''
  }
}
onMounted(() => {
  void refresh()
  document.addEventListener('pointerdown', outside)
  timer = window.setInterval(() => {
    if (!document.hidden) void refresh()
  }, 10000)
})
onUnmounted(() => {
  window.clearInterval(timer)
  document.removeEventListener('pointerdown', outside)
})
</script>

<template>
  <section ref="wrapper" class="notice-anchor" aria-label="派单通知" @keydown.esc="escape">
    <el-button
      v-if="!iconOnly"
      class="notice-trigger"
      :aria-controls="panelId"
      :aria-expanded="open"
      :aria-label="'派单通知' + (unread ? '，' + unread + ' 条未读' : '')"
      @click="toggle"
    >
      <template #icon><Icon icon="ph:bell" aria-hidden="true" /></template>派单通知
      <span v-if="unread" class="notice-dot ml-2" aria-hidden="true"></span>
    </el-button>
    <button
      v-else
      type="button"
      class="notice-trigger compact"
      :aria-controls="panelId"
      :aria-expanded="open"
      :aria-label="'派单通知' + (unread ? '，' + unread + ' 条未读' : '')"
      @click="toggle"
    >
      <Icon icon="ph:bell" aria-hidden="true" /><span v-if="unread" class="notice-dot" aria-hidden="true"></span>
    </button>
    <div v-if="open" :id="panelId" class="notice-panel" role="region" aria-label="派单通知面板">
      <header class="notice-header">
        <h2>派单通知</h2>
        <span class="notice-count" aria-live="polite">{{ unread }} 条未读</span>
      </header>
      <NoticeList
        :items="items"
        :marking="reading"
        :busy="busy"
        :error="error"
        empty-title="暂无派单通知"
        @mark="mark"
        @retry="refresh"
        @activate="open = false"
      />
    </div>
  </section>
</template>

<style scoped>
.notice-anchor {
  position: relative;
  anchor-name: --dispatch-notice-anchor;
}
.notice-trigger:not(.compact) {
  min-block-size: var(--bx-size-control);
}
.notice-trigger.compact {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--bx-space-2);
  min-block-size: var(--bx-size-touch);
  padding-inline: var(--bx-space-4);
  border-radius: var(--bx-radius-pill);
  border: 1px solid var(--bx-border-default);
  background: var(--bx-color-surface);
  white-space: nowrap;
}
.notice-trigger:focus-visible {
  box-shadow: var(--bx-shadow-focus);
}
.notice-trigger.compact {
  position: relative;
  inline-size: var(--bx-size-touch);
  padding-inline: 0;
}
.notice-dot {
  inline-size: var(--bx-space-2);
  block-size: var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-primary);
}
.compact .notice-dot {
  position: absolute;
  inset-block-start: var(--bx-space-2);
  inset-inline-end: var(--bx-space-2);
}
.notice-panel {
  position: absolute;
  inset-block-start: calc(100% + var(--bx-space-2));
  inset-inline-end: 0;
  inline-size: min(26.5rem, calc(100vw - var(--bx-space-6)));
  max-block-size: min(25.1875rem, calc(100dvh - var(--bx-space-8)));
  z-index: var(--bx-z-dropdown);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--bx-border-default);
  border-radius: var(--bx-radius-xl);
  background: var(--bx-color-surface);
  box-shadow: var(--bx-shadow-md);
}
.notice-header {
  display: flex;
  flex: none;
  align-items: center;
  gap: var(--bx-space-3);
  padding: var(--bx-space-3) var(--bx-space-4);
  border-bottom: 1px solid var(--bx-border-divider);
}
.notice-header h2 {
  margin: 0;
  font-size: var(--bx-text-18);
  font-weight: var(--bx-font-semibold);
  line-height: var(--bx-leading-tight);
}
.notice-count {
  padding: var(--bx-space-1) var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-primary-subtle);
  color: var(--bx-color-link);
  font-size: var(--bx-text-12);
  font-weight: var(--bx-font-medium);
  white-space: nowrap;
}
/* 兼容旧浏览器的视口内浮层；支持 CSS Anchor 时以真实触发器定位。 */
@media (width < 650px) {
  .notice-panel {
    position: fixed;
    inset-block-start: 8rem;
    inset-inline: var(--bx-space-3);
    inline-size: min(26.5rem, calc(100% - var(--bx-space-6)));
  }
}
@supports (position-anchor: --dispatch-notice-anchor) {
  .notice-panel {
    position: fixed;
    inline-size: min(26.5rem, calc(100% - var(--bx-space-6)));
    position-anchor: --dispatch-notice-anchor;
    inset-inline-end: auto;
    inset-inline-start: clamp(
      var(--bx-space-3),
      calc(anchor(right) - min(26.5rem, calc(100% - var(--bx-space-6)))),
      calc(100% - min(26.5rem, calc(100% - var(--bx-space-6))) - var(--bx-space-3))
    );
    inset-block-start: clamp(
      var(--bx-space-3),
      calc(anchor(bottom) + var(--bx-space-2)),
      calc(100dvh - min(25.1875rem, calc(100dvh - var(--bx-space-8))) - var(--bx-space-3))
    );
  }
}
</style>
