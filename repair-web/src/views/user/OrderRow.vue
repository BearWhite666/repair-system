<script setup lang="ts">
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import type { RouteLocationRaw } from 'vue-router'
import bulb from '@iconify-icons/ph/lightbulb'
import drop from '@iconify-icons/ph/drop'
import wifi from '@iconify-icons/ph/wifi-high'
import wrench from '@iconify-icons/ph/wrench'
import caretRight from '@iconify-icons/ph/caret-right'
import { tagType, labels, formatTime, titleOf, reporterOrderStatus, type Order } from '@/api/progress'
const props = defineProps<{
  row: Order
  selected?: boolean
  keepFilters?: boolean
  destination?: RouteLocationRaw
  worker?: boolean
  unread?: boolean
  chatUnread?: number
}>()
const displayStatus = computed(() => (props.worker ? props.row.status : reporterOrderStatus(props.row)))

function symbol(category: string) {
  return /照明|灯/.test(category) ? bulb : /水|管道/.test(category) ? drop : /网络/.test(category) ? wifi : wrench
}
</script>
<template>
  <RouterLink
    :to="
      destination ?? { path: '/user/orders/' + row.id, query: keepFilters ? { ...$route.query, chat: undefined } : {} }
    "
    :aria-current="selected ? 'true' : undefined"
    class="flex items-center gap-2 hover:bg-row-hover md:gap-3"
    :class="[
      worker
        ? 'rounded-control px-3 py-3 focus-visible:shadow-focus focus-visible:outline-none'
        : 'border-t border-line px-3 py-4 md:px-5',
      selected ? 'bg-row-selected shadow-[inset_3px_0_var(--bx-color-primary)]' : '',
    ]"
  >
    <Icon
      :icon="symbol(row.categoryName)"
      class="h-6 w-6 shrink-0 text-ink-secondary max-[359px]:hidden"
      aria-hidden="true"
    />
    <div class="min-w-0 flex-1">
      <p v-if="worker" class="flex flex-wrap items-center gap-1 break-words font-semibold">
        {{ titleOf(row) }}<span v-if="unread" class="whitespace-nowrap text-caption font-normal text-link">新任务</span>
        <span v-if="row.collaborator" class="whitespace-nowrap text-caption font-normal text-link">协办</span>
      </p>
      <p v-else class="truncate font-semibold">{{ titleOf(row) }}</p>
      <p class="mt-1 flex gap-x-2 text-caption text-ink-caption" :class="{ 'flex-wrap': worker }">
        <span class="truncate">{{ row.building }} · {{ row.room }}</span
        ><time v-if="row.createdAt" :datetime="row.createdAt" class="shrink-0 whitespace-nowrap">{{
          formatTime(row.createdAt)
        }}</time>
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
      <el-tag disable-transitions round :type="worker && row.status === 'ASSIGNED' ? 'info' : tagType(displayStatus)">{{
        labels[displayStatus] || displayStatus
      }}</el-tag>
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
      class="size-4 shrink-0 text-ink-caption max-[359px]:hidden"
      aria-hidden="true"
    />
  </RouterLink>
</template>
