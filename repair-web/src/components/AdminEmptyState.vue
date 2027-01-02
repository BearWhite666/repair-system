<script setup lang="ts">
import { Icon } from '@iconify/vue'

defineProps<{ icon: string; title: string; error?: boolean }>()
</script>

<template>
  <div class="flex min-h-36 grow flex-col items-center justify-center gap-3 text-center">
    <span class="grid size-14 shrink-0 place-items-center rounded-full bg-primary-subtle text-link">
      <Icon :icon="icon" class="size-7" aria-hidden="true" />
    </span>
    <p :role="error ? 'alert' : 'status'" class="text-body font-medium text-ink-secondary">{{ title }}</p>
    <slot />
  </div>
</template>
