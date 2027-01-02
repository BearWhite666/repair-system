<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import { computed, ref } from 'vue'
import type { NotificationRow } from '@/stores/notificationFeed'
import { noticeDestination, type NotificationRole } from './notificationTargets'
import type { RouteLocationRaw } from 'vue-router'
import type { Job } from '@/api/users'
import { importStatuses } from '@/views/admin/userImportStatus'
import { formatTime } from '@/api/progress'
import { noticeNames } from '@/api/productionEmergencies'
import AdminEmptyState from '@/components/AdminEmptyState.vue'

const props = defineProps<{
  items: NotificationRow[]
  role?: NotificationRole
  blockMarks?: boolean
  imports?: Job[]
  marking?: string
  dismissalEnabled?: boolean
  deleting?: string
  disableDeletion?: boolean
  busy?: boolean
  error?: string
  emptyTitle: string
}>()
type Row =
  | { kind: 'notice'; key: string; at: string; item: NotificationRow }
  | { kind: 'import'; key: string; at: string | null | undefined; item: Job }
const rows = computed<Row[]>(() => {
  const records: Row[] = props.items.map((item) => ({
    kind: 'notice',
    key: 'notice:' + item.id,
    at: item.createdAt,
    item,
  }))
  if (!props.imports) return records
  const jobs: Row[] = props.imports.map((item) => ({
    kind: 'import',
    key: 'import:' + item.id,
    at: item.createdAt,
    item,
  }))
  return [...records, ...jobs].sort((left, right) => {
    const a = left.at ? Date.parse(left.at) : Number.NaN
    const b = right.at ? Date.parse(right.at) : Number.NaN
    // 旧服务缺少导入时间时只保留后端返回的任务顺序，不能猜测与其他通知的先后。
    if (!Number.isFinite(a) || !Number.isFinite(b)) return Number(Number.isFinite(b)) - Number(Number.isFinite(a))
    return b - a || right.key.localeCompare(left.key, undefined, { numeric: true })
  })
})
function rowTitle(row: Row) {
  return row.kind === 'import'
    ? '批量导入 · ' + importStatuses[row.item.status]
    : (row.item.type === 'CHAT_MESSAGE' ? '工单新消息' : noticeNames[row.item.type] || '站内通知') +
        (row.item.caseId ? ' · #' + row.item.caseId : '')
}
function noticeSubtitle(item: NotificationRow) {
  if (item.decisionReason) return '驳回原因：' + item.decisionReason
  const description = [item.title, item.ticketNo].filter(Boolean).join(' · ')
  if (description) return description
  if (
    item.targetKind === 'NONE' &&
    /^(CHAT_MESSAGE$|EMERGENCY_|DISPATCH_|TICKET_|TASK_|SLA_|REPAIR_COMPLETED$)/.test(item.type)
  )
    return '当前无法查看'
  return ''
}
function hasTime(row: Row) {
  return !!row.at && Number.isFinite(Date.parse(row.at))
}
const emit = defineEmits<{
  mark: [id: string]
  dismiss: [id: string]
  retry: []
  activate: [to: RouteLocationRaw, noticeId?: string]
}>()
const root = ref<HTMLElement>()
function focusRead(id: string) {
  const row = [...(root.value?.querySelectorAll<HTMLElement>('.notice-item') ?? [])].find(
    (item) => item.dataset.noticeId === id,
  )
  row?.querySelector<HTMLElement>('.notice-read')?.focus({ preventScroll: true })
}
defineExpose({ focusRead })
function noticeLink(item: NotificationRow) {
  return noticeDestination(item, props.role ?? 'worker')
}
function visit(event: MouseEvent, to: RouteLocationRaw, noticeId?: string) {
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
  if (!props.role) return
  event.preventDefault()
  emit('activate', to, noticeId)
}
const importRoute = '/admin/users/import#import-history'
</script>

<template>
  <div ref="root" class="notice-list-state">
    <p v-if="error && rows.length" role="alert" class="notice-error">
      {{ error }} <el-button text @click="emit('retry')">重试</el-button>
    </p>
    <div v-if="!rows.length" class="notice-empty">
      <AppSkeleton v-if="busy" variant="list" :rows="3" label="正在读取…" />
      <AdminEmptyState v-else-if="error" error icon="ph:cloud-slash" :title="error">
        <el-button round @click="emit('retry')">重试</el-button>
      </AdminEmptyState>
      <AdminEmptyState v-else icon="ph:bell" :title="emptyTitle" />
    </div>
    <ul v-else class="notice-list" aria-label="通知列表" tabindex="0">
      <li
        v-for="row in rows"
        :key="row.key"
        :data-row-key="row.key"
        :data-notice-id="row.kind === 'notice' ? row.item.id : undefined"
        :data-import-id="row.kind === 'import' ? row.item.id : undefined"
        class="notice-item"
        :class="{ 'is-unread': row.kind === 'notice' && !row.item.read }"
      >
        <span
          class="notice-symbol"
          :class="{ danger: row.kind === 'notice' && row.item.type.startsWith('EMERGENCY_') }"
        >
          <Icon
            :icon="
              row.kind === 'import'
                ? 'ph:upload-simple'
                : row.item.type.startsWith('EMERGENCY_')
                  ? 'ph:warning-circle'
                  : 'ph:bell'
            "
            aria-hidden="true"
          />
        </span>
        <div class="notice-content">
          <div class="notice-row-heading">
            <strong :title="rowTitle(row)">{{ rowTitle(row) }}</strong>
            <time v-if="hasTime(row)" :datetime="row.at!">{{ formatTime(row.at!) }}</time>
            <span v-else class="notice-time-missing">时间未提供</span>
            <span v-if="row.kind === 'notice' && !row.item.read" class="notice-indicator" aria-label="未读"></span>
            <span v-else class="notice-indicator is-read" aria-hidden="true"></span>
          </div>
          <template v-if="row.kind === 'import'">
            <p class="notice-ticket" :title="row.item.id">
              任务 {{ row.item.id.slice(0, 8) }} ·
              <span class="text-success-fg">成功 {{ row.item.success }} 人</span>，失败 {{ row.item.failed }} 人
            </p>
            <div class="notice-actions">
              <RouterLink v-slot="{ href }" :to="importRoute" custom>
                <a class="notice-link" :href="href" @click="visit($event, importRoute)">查看导入记录</a>
              </RouterLink>
            </div>
          </template>
          <template v-else>
            <p class="notice-ticket" :title="row.item.title || row.item.ticketNo">
              {{ noticeSubtitle(row.item) }}
            </p>
            <div class="notice-actions">
              <RouterLink v-if="noticeLink(row.item)" v-slot="{ href }" :to="noticeLink(row.item)!.to" custom>
                <a class="notice-link" :href="href" @click="visit($event, noticeLink(row.item)!.to, row.item.id)">{{
                  noticeLink(row.item)!.label
                }}</a>
              </RouterLink>
              <span v-else aria-hidden="true"></span>
              <button
                v-if="!row.item.read"
                type="button"
                class="notice-mark"
                :disabled="!!marking || blockMarks"
                @click="emit('mark', row.item.id)"
              >
                <Icon icon="ph:check" aria-hidden="true" />
                {{ marking === row.item.id ? '标记中…' : '标记已读' }}
              </button>
              <div v-else-if="dismissalEnabled && row.item.createdSeq" class="notice-read-actions">
                <span class="notice-read" tabindex="-1"><Icon icon="ph:check" aria-hidden="true" />已读</span>
                <button
                  type="button"
                  class="notice-dismiss"
                  aria-label="删除已读通知"
                  title="删除已读通知"
                  :disabled="disableDeletion"
                  :aria-busy="deleting === row.item.id"
                  @click="emit('dismiss', row.item.id)"
                >
                  <Icon icon="ph:trash" aria-hidden="true" />
                </button>
              </div>
              <span v-else class="notice-read" tabindex="-1"><Icon icon="ph:check" aria-hidden="true" />已读</span>
            </div>
          </template>
        </div>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.notice-list-state {
  display: flex;
  flex-direction: column;
  min-block-size: 0;
}
.notice-error,
.notice-empty {
  padding: var(--bx-space-3) var(--bx-space-4);
}
.notice-error {
  color: var(--bx-color-danger-fg);
  font-size: var(--bx-text-13);
}
.notice-empty {
  text-align: center;
}
.notice-list {
  min-block-size: 0;
  max-block-size: 22rem;
  margin: 0;
  padding: 0;
  overflow-y: auto;
  overflow-x: hidden;
  list-style: none;
  scrollbar-width: thin;
  scrollbar-color: var(--bx-border-strong) transparent;
  scrollbar-gutter: stable;
}
@supports selector(::-webkit-scrollbar) {
  .notice-list {
    scrollbar-width: auto;
    scrollbar-color: auto;
  }
}
.notice-list::-webkit-scrollbar {
  width: 4px;
}
.notice-list::-webkit-scrollbar-thumb {
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-neutral-bg);
}
.notice-item {
  display: grid;
  grid-template-columns: 2.25rem minmax(0, 1fr);
  align-items: start;
  gap: var(--bx-space-3);
  min-block-size: 6rem;
  padding: var(--bx-space-3) var(--bx-space-4);
  border-bottom: 1px solid var(--bx-border-divider);
  background: var(--bx-color-surface);
}
.notice-item:last-child {
  border-bottom: 0;
}
.notice-item:hover {
  background: var(--bx-color-row-hover);
}
.notice-symbol {
  display: grid;
  place-items: center;
  inline-size: 2.25rem;
  block-size: 2.25rem;
  border-radius: var(--bx-radius-round);
  background: var(--bx-color-primary-subtle);
  color: var(--bx-color-link);
  font-size: var(--bx-text-18);
}
.notice-symbol.danger {
  background: var(--bx-color-danger-bg);
  color: var(--bx-color-danger-fg);
}
.notice-content {
  min-inline-size: 0;
}
.notice-row-heading {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto var(--bx-space-2);
  align-items: center;
  gap: var(--bx-space-2);
}
.notice-row-heading strong {
  overflow: hidden;
  color: var(--bx-text-primary);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-semibold);
  text-overflow: ellipsis;
  white-space: nowrap;
}
.notice-row-heading time,
.notice-time-missing {
  color: var(--bx-text-caption);
  font-size: var(--bx-text-12);
  white-space: nowrap;
}
.notice-indicator {
  inline-size: var(--bx-space-2);
  block-size: var(--bx-space-2);
  border-radius: var(--bx-radius-round);
  background: var(--bx-color-primary);
}
.notice-indicator.is-read {
  visibility: hidden;
}
.notice-ticket {
  margin-block: var(--bx-space-1) 0;
  overflow-wrap: anywhere;
  color: var(--bx-text-caption);
  font-size: var(--bx-text-12);
  line-height: var(--bx-leading-tight);
}
.notice-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0 var(--bx-space-2);
}
.notice-link,
.notice-mark,
.notice-read {
  display: inline-flex;
  align-items: center;
  gap: var(--bx-space-1);
  min-block-size: var(--bx-space-8);
  font-size: var(--bx-text-12);
  white-space: nowrap;
}
.notice-link {
  padding-inline: var(--bx-space-2);
  border-radius: var(--bx-radius-md);
  background: transparent;
  color: var(--bx-color-link);
  font-weight: var(--bx-font-medium);
  text-decoration: none;
}
.notice-mark {
  padding-inline: var(--bx-space-2);
  border: 0;
  border-radius: var(--bx-radius-md);
  background: transparent;
  color: var(--bx-text-caption);
  text-decoration: none;
  cursor: pointer;
}
.notice-read-actions {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-1);
}
.notice-dismiss {
  display: grid;
  inline-size: var(--bx-space-8);
  block-size: var(--bx-space-8);
  place-items: center;
  border-radius: var(--bx-radius-md);
  background: transparent;
  color: var(--bx-text-caption);
  font-size: var(--bx-text-16);
  text-decoration: none;
  cursor: pointer;
}
.notice-dismiss:not(:disabled):hover,
.notice-dismiss:focus-visible {
  background: var(--bx-color-danger-bg);
  color: var(--bx-color-danger-fg);
  text-decoration: none;
}
.notice-dismiss:disabled {
  cursor: default;
  color: var(--bx-text-disabled);
}
.notice-dismiss:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.notice-read {
  color: var(--bx-color-success-fg);
}
.notice-mark:disabled {
  cursor: default;
  color: var(--bx-text-disabled);
}
.notice-link:hover,
.notice-link:focus-visible,
.notice-mark:not(:disabled):hover,
.notice-mark:not(:disabled):focus-visible {
  color: var(--bx-color-link);
  background: var(--bx-color-primary-subtle);
  text-decoration: none;
}
.notice-link:focus-visible,
.notice-mark:focus-visible,
.notice-list:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
@media (width < 480px) {
  .notice-link {
    padding-inline: var(--bx-space-1);
  }
  .notice-item {
    gap: var(--bx-space-2);
    padding-inline: var(--bx-space-3);
  }
  .notice-row-heading {
    grid-template-columns: minmax(0, 1fr) auto var(--bx-space-2);
  }
  .notice-row-heading strong {
    grid-column: 1 / 3;
    grid-row: 1;
  }
  .notice-row-heading time,
  .notice-time-missing {
    grid-column: 1 / 3;
    grid-row: 2;
  }
  .notice-indicator {
    grid-column: 3;
    grid-row: 1;
  }
  .notice-row-heading {
    row-gap: 0;
  }
}
@media (width < 360px) {
  .notice-row-heading strong {
    overflow-wrap: anywhere;
    white-space: normal;
  }
}
</style>
