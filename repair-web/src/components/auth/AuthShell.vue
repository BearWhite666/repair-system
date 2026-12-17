<script setup lang="ts">
import { computed } from 'vue'
import { Icon } from '@iconify/vue'

const props = withDefaults(defineProps<{ brandSubtitle?: string; variant?: 'login' | 'change' }>(), {
  brandSubtitle: '报修 · 派单 · 追踪一体化',
  variant: 'login',
})

/**
 * 登录卡在平板收窄到 360px，改密卡保持 400px；两者在 ≥1024px 都是 400px。
 */
const cardWidth = computed(() => (props.variant === 'login' ? 'md:max-w-[360px] lg:max-w-[400px]' : 'md:max-w-[400px]'))
</script>

<template>
  <div class="min-h-screen bg-page text-ink md:grid md:grid-cols-[320px_1fr] lg:grid-cols-[minmax(420px,45%)_1fr]">
    <aside class="bg-primary-subtle md:flex md:flex-col md:justify-center md:px-8 md:py-12 lg:px-12">
      <div class="flex h-12 items-center gap-3 px-4 md:h-auto md:px-0">
        <span
          class="flex h-5 w-5 items-center justify-center rounded-sm bg-primary text-primary-on md:h-8 md:w-8 md:rounded-md"
        >
          <Icon icon="ph:buildings" class="h-3 w-3 md:h-5 md:w-5" aria-hidden="true" />
        </span>
        <p class="text-title-sm font-semibold md:text-page-title lg:text-display lg:font-bold">校园报修平台</p>
      </div>
      <div class="hidden md:mt-6 md:block md:max-w-[520px]">
        <p class="text-body text-ink-secondary">{{ brandSubtitle }}</p>
        <div class="mt-10 space-y-3">
          <slot name="brand" />
        </div>
        <p class="mt-10 text-caption text-ink-secondary">校园报修平台 · 后勤保障处</p>
      </div>
    </aside>

    <main class="flex items-start justify-center px-4 py-10 md:items-center md:px-6 lg:px-10">
      <section
        class="w-full max-w-[400px] rounded-lg border border-line bg-surface p-6 shadow-card lg:p-8"
        :class="cardWidth"
      >
        <slot />
        <slot name="footer" />
      </section>
    </main>
  </div>
</template>
