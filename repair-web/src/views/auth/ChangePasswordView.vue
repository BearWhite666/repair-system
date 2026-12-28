<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import AuthShell from '@/components/auth/AuthShell.vue'
import PasswordForm from '@/components/auth/PasswordForm.vue'
import { landingRoute } from '@/router/landing'
import { useAuthStore } from '@/stores/auth'

const highlights = [
  { icon: 'ph:lock-key', text: '初始密码只用于本次登录' },
  { icon: 'ph:devices', text: '修改后其他设备自动退出' },
  { icon: 'ph:shield-check', text: '新密码需至少三类字符' },
]
const auth = useAuthStore()
const router = useRouter()
</script>

<template>
  <AuthShell variant="change" brand-subtitle="首次登录 · 设置新密码">
    <template #brand>
      <p v-for="item in highlights" :key="item.icon" class="flex items-center gap-3 text-body-sm text-ink-secondary">
        <Icon :icon="item.icon" class="h-5 w-5 shrink-0 text-link" aria-hidden="true" />
        {{ item.text }}
      </p>
    </template>

    <header class="mb-6">
      <h1 class="text-page-title font-bold text-ink">修改初始密码</h1>
      <p class="mt-2 text-body-sm text-ink-secondary">首次登录需设置新密码后才能使用业务功能。</p>
    </header>

    <PasswordForm first-login @changed="router.replace(landingRoute(auth.user))" />
  </AuthShell>
</template>
