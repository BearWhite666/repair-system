<script setup lang="ts">
import { computed } from 'vue'
import logo from '@/assets/logo.png'

const props = withDefaults(defineProps<{ brandSubtitle?: string; variant?: 'login' | 'change' }>(), {
  brandSubtitle: '让校园报修更简单',
  variant: 'login',
})

const isLogin = computed(() => props.variant === 'login')
</script>

<template>
  <div
    class="min-h-screen bg-page text-ink md:grid md:grid-cols-[320px_1fr] lg:grid-cols-[minmax(420px,45%)_1fr]"
    :class="{ 'flex flex-col': isLogin }"
  >
    <aside
      class="md:flex md:flex-col md:px-8 md:py-12 lg:px-12"
      :class="
        isLogin ? 'login-brand relative isolate overflow-hidden bg-primary-subtle' : 'brand-panel md:justify-center'
      "
    >
      <div v-if="isLogin" class="campus-scene pointer-events-none absolute inset-0 -z-10" aria-hidden="true" />
      <div class="flex h-12 items-center gap-3 px-4 md:h-auto md:px-0" :class="{ 'mt-3 md:mt-0': isLogin }">
        <img :src="logo" alt="" class="h-8 w-8 rounded-control shadow-card md:h-field md:w-field" />
        <p
          class="text-title-sm font-semibold"
          :class="isLogin ? 'md:text-title lg:text-display' : 'md:text-page-title lg:text-display lg:font-bold'"
        >
          校园报修平台
        </p>
      </div>
      <div class="hidden md:block md:max-w-[520px]" :class="isLogin ? 'login-intro' : 'md:mt-6'">
        <p :class="isLogin ? 'text-display font-bold lg:text-page-title' : 'text-body text-ink-secondary'">
          {{ brandSubtitle }}
        </p>
        <div :class="isLogin ? 'mt-4 flex gap-4 lg:gap-6' : 'mt-10 space-y-3'">
          <slot name="brand" />
        </div>
        <p v-if="!isLogin" class="mt-10 text-caption text-ink-secondary">校园报修平台 · 后勤保障处</p>
      </div>
    </aside>

    <main
      class="flex px-4 md:px-6 lg:px-10"
      :class="
        isLogin
          ? 'login-main relative flex-1 flex-col items-center pb-6 md:pt-10'
          : 'items-start justify-center py-10 md:items-center'
      "
    >
      <section
        class="w-full max-w-[400px] rounded-dialog border border-line-divider bg-surface p-6 lg:p-8"
        :class="
          isLogin ? '-mt-8 shadow-popover md:my-auto md:max-w-[360px] lg:max-w-[400px]' : 'shadow-card md:max-w-[400px]'
        "
      >
        <slot />
        <slot name="footer" />
      </section>
      <p v-if="isLogin" class="mt-auto pt-6 text-caption text-ink-caption md:mt-0">校园报修平台 · 后勤保障处</p>
    </main>
  </div>
</template>

<style scoped>
.login-brand {
  min-height: clamp(180px, 32svh, 300px);
}

.campus-scene {
  background-image: url('@/assets/campus-day.webp');
  background-size: cover;
  background-position: 54% 52%;
  mask-image: linear-gradient(transparent var(--bx-space-8), currentColor 55%);
}

.dark .campus-scene {
  background-image: url('@/assets/campus-night.webp');
}

@media (min-width: 768px) {
  .campus-scene {
    background-position: 54% 22%;
    mask-image: linear-gradient(transparent, currentColor 45%);
  }

  .login-intro {
    margin-top: var(--bx-space-16);
  }
}

@media (max-height: 680px) and (min-width: 768px) {
  .login-brand {
    padding-block: var(--bx-space-4);
  }

  .login-intro {
    margin-top: var(--bx-space-4);
  }

  .login-main {
    padding-top: var(--bx-space-4);
  }
}

@media (max-height: 480px) and (max-width: 767px) {
  .login-brand {
    min-height: 88px;
  }

  .campus-scene {
    background-position: 54% 43%;
    mask-image: linear-gradient(to right, transparent 20%, currentColor 60%);
  }

  .login-main section {
    padding-block: var(--bx-space-4);
  }
}
</style>
