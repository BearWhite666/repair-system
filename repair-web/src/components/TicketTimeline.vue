<script setup lang="ts">
import { computed } from 'vue'
import PrivateTicketImage from './PrivateTicketImage.vue'
import { labels, formatTime, type Event } from '@/api/progress'
const props = defineProps<{ events: Event[]; labelledBy: string; featuredEvent?: Event }>()
const actions: Record<string, string> = {
  CREATE: '提交报修',
  START: '开始维修',
  ASSIGN: '已派单',
  DISPATCH: '已派单',
  REASSIGN: '重新派单',
  TASK_REQUESTED: '发起调度申请',
  TASK_REQUEST_APPROVED: '调度申请通过',
  TASK_REQUEST_REJECTED: '调度申请驳回',
  TASK_REASSIGNED: '管理员改派',
  OVERDUE: '维修超时',
  REASSIGNED: '超时自动改派',
  TASK_RETURNED: '退回待派',
  TASK_COLLABORATION_PHOTO: '协办现场资料',
  ACCEPT: '已接单',
  REWORK: '申请返工',
  REPAIR_COMPLETED: '完成维修',
  CONFIRM: '确认完成',
  TICKET_CONFIRMED: '确认完成',
  TICKET_AUTO_CONFIRMED: '系统自动确认',
  TICKET_REWORK_REQUESTED: '申请返工',
}
function eventTitle(event: Event) {
  if (Object.hasOwn(actions, event.action)) return actions[event.action]
  return Object.hasOwn(labels, event.toStatus) ? labels[event.toStatus] : '工单状态更新'
}
const recentEvents = computed(() =>
  [...props.events].reverse().sort((a, b) => (Date.parse(b.createdAt) || 0) - (Date.parse(a.createdAt) || 0)),
)
</script>
<template>
  <ol v-if="recentEvents.length" class="progress-history" :aria-labelledby="labelledBy">
    <li
      v-for="(event, i) in recentEvents"
      :key="i"
      class="progress-event"
      :class="{ 'text-success-fg': event.toStatus === 'COMPLETED' }"
    >
      <span class="progress-dot" aria-hidden="true"></span>
      <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
        <strong class="min-w-0 text-body-sm">{{ eventTitle(event) }}</strong>
        <time
          v-if="Number.isFinite(Date.parse(event.createdAt))"
          :datetime="event.createdAt"
          class="text-caption text-ink-caption"
          >{{ formatTime(event.createdAt) }}</time
        >
      </div>
      <p v-if="event.actorName || event.remark" class="mt-1 whitespace-pre-wrap text-body-sm text-ink-secondary">
        {{ [event.actorName, event.remark].filter(Boolean).join(' · ') }}
      </p>
      <div
        v-if="event !== featuredEvent && (event.repairEvidence || event.materials?.length)"
        class="mt-2 space-y-2 rounded-control border border-line p-3 text-body-sm text-ink-secondary"
        :aria-label="
          event.action === 'TASK_COLLABORATION_PHOTO'
            ? '协办处理资料'
            : event.action === 'TICKET_REWORK_REQUESTED'
              ? '本轮返工资料'
              : '本轮完工资料'
        "
      >
        <p v-if="event.repairEvidence?.note" class="whitespace-pre-wrap break-words">
          <strong class="font-semibold text-ink">维修说明：</strong>{{ event.repairEvidence.note }}
        </p>
        <div v-if="event.repairEvidence?.photographs.length" class="space-y-1">
          <p class="font-semibold text-ink">
            {{
              event.action === 'TASK_COLLABORATION_PHOTO'
                ? '协办现场照片'
                : event.action === 'TICKET_REWORK_REQUESTED'
                  ? '返工现场照片'
                  : '完工现场照片'
            }}
          </p>
          <div class="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2">
            <PrivateTicketImage v-for="photo in event.repairEvidence.photographs" :key="photo.id" :photo="photo" />
          </div>
        </div>
        <div v-if="event.materials?.length" class="space-y-1">
          <p class="font-semibold text-ink">领用备件</p>
          <ul aria-label="本轮实际领用备件" class="space-y-1">
            <li
              v-for="(material, index) in event.materials"
              :key="index"
              class="flex flex-wrap justify-between gap-x-3 gap-y-1"
            >
              <span>{{ [material.name, material.spec].filter(Boolean).join(' · ') }}</span>
              <span class="font-semibold text-ink">× {{ material.quantity }} {{ material.unit }}</span>
            </li>
          </ul>
        </div>
      </div>
    </li>
  </ol>
  <p v-else class="py-2 text-body-sm text-ink-caption">暂无处理记录</p>
</template>
<style scoped>
.progress-event {
  position: relative;
  min-width: 0;
  padding-block: var(--bx-space-2);
  padding-inline-start: var(--bx-space-5);
  overflow-wrap: anywhere;
}
.progress-dot {
  position: absolute;
  inset-inline-start: 0;
  top: var(--bx-space-3);
  width: var(--bx-space-2);
  height: var(--bx-space-2);
  border-radius: var(--bx-radius-round);
  background: var(--bx-color-status-off);
}
.progress-event:not(:last-child)::before {
  position: absolute;
  content: '';
  inset-inline-start: var(--bx-space-1);
  top: var(--bx-space-4);
  bottom: calc(-1 * var(--bx-space-4));
  border-inline-start: 1px solid var(--bx-border-divider);
}
.progress-event:first-child .progress-dot {
  background: var(--bx-color-primary);
}
.progress-event.text-success-fg .progress-dot {
  background: var(--bx-color-success);
}
</style>
