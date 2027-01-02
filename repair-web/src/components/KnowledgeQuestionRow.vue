<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { mobileCategoryIcon } from '@/utils/mobileTicket'
withDefaults(
  defineProps<{
    title: string
    meta: string
    selected?: boolean
    disabled?: boolean
    mobileIcon?: boolean
    selectionMode?: 'pressed' | 'current'
  }>(),
  { selected: false, disabled: false, selectionMode: 'current' },
)
const emit = defineEmits<{ select: [event: MouseEvent] }>()
</script>

<template>
  <button
    type="button"
    class="mobile-knowledge-row grid min-h-touch w-full grid-cols-[minmax(0,1fr)_auto] items-start gap-3 rounded-control border-l-4 px-3 py-3 text-left focus-visible:shadow-focus"
    :class="selected ? 'border-l-primary bg-primary-subtle' : 'border-transparent hover:bg-row-hover'"
    :aria-pressed="selectionMode === 'pressed' ? selected : undefined"
    :aria-current="selectionMode === 'current' && selected ? 'true' : undefined"
    :disabled="disabled"
    @click="emit('select', $event)"
  >
    <Icon
      v-if="mobileIcon"
      class="mobile-category-icon min-[821px]:hidden"
      :data-category="meta"
      :icon="mobileCategoryIcon(meta)"
      aria-hidden="true"
    />
    <span class="min-w-0">
      <strong class="block break-words font-semibold">{{ title }}</strong>
      <span class="mt-1 block break-words text-body-sm text-ink-caption">{{ meta }}</span>
    </span>
    <Icon v-if="mobileIcon" icon="ph:caret-right" class="mobile-faq-caret min-[821px]:hidden" aria-hidden="true" />
    <slot />
  </button>
</template>
