<script setup lang="ts">
import { Icon } from '@iconify/vue'
import type { RouteLocationRaw } from 'vue-router'

defineProps<{ items: { to: RouteLocationRaw; label: string; icon: string; current: boolean }[] }>()
</script>

<template>
  <nav
    aria-label="底部导航"
    class="fixed inset-x-0 bottom-0 z-sticky flex justify-around border-t border-line bg-surface pt-2 pb-[calc(10px+env(safe-area-inset-bottom))]"
  >
    <RouterLink
      v-for="item in items"
      :key="item.label"
      :to="item.to"
      :aria-current="item.current ? 'page' : undefined"
      class="grid min-h-touch min-w-12 justify-items-center gap-1 rounded-control text-caption leading-tight focus-visible:shadow-focus"
      :class="item.current ? 'font-semibold text-link' : 'text-ink-secondary'"
    >
      <Icon :icon="item.icon" class="h-6 w-6" aria-hidden="true" />{{ item.label }}
    </RouterLink>
  </nav>
</template>
