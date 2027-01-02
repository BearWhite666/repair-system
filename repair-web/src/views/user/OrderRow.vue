<script setup lang="ts">
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import { useRoute, useRouter, type RouteLocationRaw } from 'vue-router'
import TicketRepairProgress from '@/components/TicketRepairProgress.vue'
import { useChatStore } from '@/stores/chat'
import desktopWrench from '@iconify-icons/ph/wrench'
import mapPin from '@iconify-icons/ph/map-pin'
import { mobileCategoryIcon } from '@/utils/mobileTicket'
import caretRight from '@iconify-icons/ph/caret-right'
import { tagType, labels, formatTime, titleOf, reporterOrderStatus, type Order } from '@/api/progress'
defineOptions({ inheritAttrs: false })
const props = defineProps<{
  row: Order
  selected?: boolean
  keepFilters?: boolean
  destination?: RouteLocationRaw
  worker?: boolean
  home?: boolean
  history?: boolean
  canReview?: boolean
  unread?: boolean
  chatUnread?: number
}>()
const route = useRoute()
const router = useRouter()
const chat = useChatStore()
const target = computed(
  () =>
    props.destination ?? {
      path: '/user/orders/' + props.row.id,
      query: props.keepFilters ? { ...route.query, chat: undefined } : {},
    },
)
const contact = computed(() => {
  if (
    !chat.enabled ||
    props.home ||
    !(
      props.worker ? ['ASSIGNED', 'PROCESSING', 'IN_PROGRESS', 'PENDING_CONFIRM'] : ['PROCESSING', 'IN_PROGRESS']
    ).includes(props.row.status)
  )
    return undefined
  const resolved = router.resolve(target.value)
  return { path: resolved.path, query: { ...resolved.query, chat: '1' } }
})
const reviewTarget = computed(() => {
  const resolved = router.resolve(target.value)
  return { path: resolved.path, query: { ...resolved.query, review: '1' } }
})
const shortArchiveTime = computed(() => {
  const date = new Date(props.row.confirmedAt || props.row.createdAt)
  return Number.isFinite(date.getTime())
    ? new Intl.DateTimeFormat('zh-CN', {
        month: 'long',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
        hour12: false,
      }).format(date)
    : ''
})
const assigneeName = computed(() => (props.row as Order & { assigneeName?: string }).assigneeName)
const displayStatus = computed(() => (props.worker ? props.row.status : reporterOrderStatus(props.row)))
</script>
<template>
  <article
    class="mobile-ticket-shell"
    :data-archive="worker && ['COMPLETED', 'CANCELLED', 'REJECTED'].includes(row.status)"
    :data-home="home"
    :data-history="history"
    :data-worker="worker"
    :data-state="row.status"
  >
    <RouterLink
      v-bind="$attrs"
      :to="
        destination ?? {
          path: '/user/orders/' + row.id,
          query: keepFilters ? { ...$route.query, chat: undefined } : {},
        }
      "
      :aria-current="selected ? 'true' : undefined"
      class="mobile-ticket-link flex items-center gap-2 hover:bg-row-hover md:gap-3"
      :class="[
        worker
          ? 'rounded-control px-3 py-3 focus-visible:shadow-focus focus-visible:outline-none'
          : 'border-t border-line px-3 py-4 md:px-5',
        selected ? 'bg-row-selected shadow-[inset_3px_0_var(--bx-color-primary)]' : '',
      ]"
    >
      <Icon
        v-if="/门窗/.test(row.categoryName)"
        :icon="desktopWrench"
        class="mobile-category-desktop h-6 w-6 shrink-0 text-ink-secondary max-[820px]:hidden"
        aria-hidden="true"
      />
      <Icon
        :icon="mobileCategoryIcon(row.categoryName)"
        class="mobile-category-icon h-6 w-6 shrink-0 text-ink-secondary max-[359px]:hidden"
        :data-category="row.categoryName"
        :class="{ 'mobile-window-icon': /门窗/.test(row.categoryName) }"
        aria-hidden="true"
      />
      <div class="min-w-0 flex-1">
        <p v-if="worker" class="flex flex-wrap items-center gap-1 break-words font-semibold">
          {{ titleOf(row)
          }}<span v-if="unread" class="whitespace-nowrap text-caption font-normal text-link">新任务</span>
          <span v-if="row.collaborator" class="whitespace-nowrap text-caption font-normal text-link">协办</span>
        </p>
        <p v-else class="mobile-ticket-title truncate font-semibold">{{ titleOf(row) }}</p>
        <p class="mobile-ticket-meta mt-1 flex gap-x-2 text-caption text-ink-caption" :class="{ 'flex-wrap': worker }">
          <span class="truncate"
            ><Icon :icon="mapPin" class="mobile-meta-icon hidden" aria-hidden="true" /><span
              class="mobile-location-text"
              >{{ row.building
              }}<span class="mobile-room-part" :class="{ 'mobile-room-short': row.room.length <= 12 }">
                · {{ row.room }}</span
              ></span
            ></span
          ><time v-if="row.createdAt" :datetime="row.createdAt" class="mobile-ticket-time shrink-0 whitespace-nowrap"
            ><Icon icon="ph:clock" class="mobile-meta-icon hidden" aria-hidden="true" /><span
              :class="{ 'mobile-worker-archive-full-time': worker && history }"
              >{{ formatTime(row.createdAt) }}</span
            >
            <span v-if="worker && history" class="mobile-worker-archive-short-time hidden">{{
              shortArchiveTime
            }}</span></time
          >
        </p>
      </div>
      <span class="relative flex shrink-0 flex-col items-end gap-1">
        <span
          v-if="worker && row.emergencyPhase"
          class="rounded-full px-2 py-1 text-caption font-semibold"
          :class="row.emergencyPhase === 'ALERT' ? 'bg-danger-bg text-danger-fg' : 'bg-soft text-ink-secondary'"
        >
          {{ row.emergencyPhase === 'ALERT' ? '险情仍未解除' : '紧急情况待核查' }}
        </span>
        <el-tag
          disable-transitions
          round
          :data-status="displayStatus"
          :type="worker && row.status === 'ASSIGNED' ? 'info' : tagType(displayStatus)"
          >{{ labels[displayStatus] || displayStatus }}</el-tag
        >
        <span
          v-if="chatUnread"
          class="absolute -right-2 -top-2 rounded-full bg-danger px-1 text-caption leading-tight text-white"
          :aria-label="chatUnread + '条未读消息'"
          >{{ chatUnread > 99 ? '99+' : chatUnread }}</span
        >
      </span>
      <Icon
        v-if="worker"
        :icon="caretRight"
        class="mobile-worker-ticket-chevron size-4 shrink-0 text-ink-caption max-[359px]:hidden"
        aria-hidden="true"
      />
      <Icon
        v-if="!worker && history && !canReview"
        :icon="caretRight"
        class="mobile-history-chevron hidden"
        aria-hidden="true"
      />
    </RouterLink>
    <RouterLink
      v-if="!worker && !home && !history && ['PENDING', 'ASSIGNED'].includes(row.status)"
      :to="target"
      class="mobile-assigned-footer hidden"
    >
      <time :datetime="row.createdAt">{{ formatTime(row.createdAt) }}</time><Icon
        :icon="caretRight"
        aria-hidden="true"
      />
    </RouterLink>
    <div v-if="!worker && ['PROCESSING', 'IN_PROGRESS'].includes(row.status)" class="mobile-card-progress hidden">
      <TicketRepairProgress :status="row.status" />
    </div>
    <div
      v-if="
        !home &&
        (contact ||
          row.status === 'PENDING_CONFIRM' ||
          row.pendingReview ||
          canReview ||
          (worker && !['COMPLETED', 'CANCELLED', 'REJECTED'].includes(row.status)))
      "
      class="mobile-ticket-actions hidden"
    >
      <span
        v-if="!worker && contact && assigneeName && ['PROCESSING', 'IN_PROGRESS'].includes(row.status)"
        class="mobile-ticket-assignee"
        ><Icon icon="ph:user" aria-hidden="true" />{{ assigneeName }}</span
      >
      <RouterLink v-if="contact" :to="contact" class="mobile-contact">
        <Icon icon="ph:chat-circle-text" aria-hidden="true" />{{ worker ? '联系报修人' : '联系维修工' }}
      </RouterLink>
      <RouterLink
        v-if="worker || row.status === 'PENDING_CONFIRM' || row.pendingReview || canReview"
        :to="!worker && (canReview || row.pendingReview) ? reviewTarget : target"
        class="mobile-view-ticket"
      >
        {{ worker ? '查看详情' : row.pendingReview || canReview ? '去评价' : '查看结果' }}
      </RouterLink>
    </div>
  </article>
</template>
