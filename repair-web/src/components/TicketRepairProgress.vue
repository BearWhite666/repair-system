<script setup lang="ts">
import { computed } from 'vue'
import { Icon } from '@iconify/vue'
import check from '@iconify-icons/ph/check'

const props = defineProps<{ status: string }>()
const milestones = [
  { statuses: ['ASSIGNED'], label: '已派单' },
  { statuses: ['PROCESSING', 'IN_PROGRESS'], label: '维修中' },
  { statuses: ['PENDING_CONFIRM'], label: '待报修人确认' },
  { statuses: ['COMPLETED'], label: '已完成' },
]
const current = computed(() => milestones.findIndex(({ statuses }) => statuses.includes(props.status)))
const finished = computed(() => props.status === 'COMPLETED')
</script>

<template>
  <ol
    v-if="current >= 0"
    class="grid grid-cols-4 items-start rounded-control bg-primary-subtle py-3 text-center"
    aria-label="维修阶段"
  >
    <li
      v-for="(step, index) in milestones"
      :key="step.label"
      :aria-current="index === current ? 'step' : undefined"
      class="repair-step grid min-w-0 justify-items-center gap-1 text-caption font-semibold sm:text-body-sm"
      :class="{
        'repair-step-done': index < current || finished,
        'text-link': index === current && !finished,
        'text-ink-secondary': index > current,
      }"
    >
      <span
        class="z-[1] grid size-8 place-items-center rounded-full border-2"
        :class="
          index < current || finished
            ? 'border-success bg-success text-primary-on'
            : index === current
              ? 'border-primary bg-primary text-primary-on'
              : 'border-line-strong bg-surface'
        "
        aria-hidden="true"
      >
        <Icon v-if="index < current || finished" :icon="check" class="size-4" />
        <span v-else-if="index === current" class="size-2 rounded-full bg-current"></span>
      </span>
      <span v-if="step.statuses.includes('PENDING_CONFIRM')" class="text-balance px-1">
        <span class="sr-only sm:not-sr-only">{{ step.label }}</span>
        <span class="sm:hidden" aria-hidden="true">待确认</span>
      </span>
      <span v-else class="text-balance px-1">{{ step.label }}</span>
    </li>
  </ol>
  <slot v-else />
</template>

<style scoped>
.repair-step {
  position: relative;
  /* 补偿中文行盒底部留白，让节点、连线和标签一起视觉居中。 */
  inset-block-start: var(--bx-space-half);
}
.repair-step:not(:last-child)::after {
  position: absolute;
  inset-block-start: calc(var(--bx-space-8) / 2 - 1px);
  inset-inline-start: 50%;
  inline-size: 100%;
  border-block-start: 2px solid var(--bx-border-strong);
  content: '';
}
.repair-step-done:not(:last-child)::after {
  border-color: var(--bx-color-success);
}
</style>
