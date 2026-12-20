<script setup lang="ts">
import { Icon } from '@iconify/vue'
import bulb from '@iconify-icons/ph/lightbulb'
import drop from '@iconify-icons/ph/drop'
import wifi from '@iconify-icons/ph/wifi-high'
import { tagType, labels, formatTime, titleOf, type Order } from '@/api/progress'
defineProps<{ row: Order; selected?: boolean; keepFilters?: boolean }>()
function symbol(category: string) {
  return /照明|灯/.test(category) ? bulb : /水|管道/.test(category) ? drop : /网络/.test(category) ? wifi : 'ph:wrench'
}
</script>
<template>
  <RouterLink
    :to="{ path: '/user/orders/' + row.id, query: keepFilters ? $route.query : {} }"
    :aria-current="selected ? 'true' : undefined"
    class="flex items-center gap-2 border-t border-line px-3 py-4 hover:bg-row-hover md:gap-3 md:px-5"
    :class="selected ? 'bg-row-selected shadow-[inset_3px_0_var(--bx-color-primary)]' : ''"
  >
    <Icon :icon="symbol(row.categoryName)" class="h-6 w-6 shrink-0 text-ink-secondary max-[359px]:hidden" />
    <div class="min-w-0 flex-1">
      <p class="truncate font-semibold">{{ titleOf(row) }}</p>
      <p class="mt-1 flex gap-2 text-caption text-ink-caption">
        <span class="truncate">{{ row.building }} · {{ row.room }}</span
        ><time class="shrink-0">{{ formatTime(row.createdAt) }}</time>
      </p>
    </div>
    <el-tag disable-transitions round :type="tagType(row.status)">{{ labels[row.status] || row.status }}</el-tag>
  </RouterLink>
</template>
