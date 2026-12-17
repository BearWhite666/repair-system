<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

interface MenuItem {
  key: string
  label: string
}

const auth = useAuthStore()
const router = useRouter()

/**
 * 按当前角色生成可见菜单；菜单只做展示，权限仍以服务端校验为准。
 */
const menus = computed<MenuItem[]>(() => {
  const roles = auth.user?.roles ?? []
  const items: MenuItem[] = []
  if (roles.includes('REPORTER')) {
    items.push({ key: 'my-reports', label: '我的报修' })
  }
  if (roles.includes('WORKER')) {
    items.push({ key: 'my-tasks', label: '我的任务' })
  }
  if (roles.includes('ADMIN')) {
    items.push(
      { key: 'admin-users', label: '用户管理' },
      { key: 'admin-categories', label: '分类管理' },
      { key: 'admin-dashboard', label: '数据看板' },
    )
  }
  return items
})

async function logout() {
  await auth.logout()
  ElMessage.success('已退出登录')
  await router.replace('/login')
}
</script>

<template>
  <main class="min-h-screen bg-page px-4 py-10">
    <section class="mx-auto max-w-[720px] rounded-lg bg-surface p-card shadow-card">
      <p class="text-caption text-ink-caption">校园报修平台</p>
      <h1 class="mt-1 text-page-title font-semibold text-ink">登录成功</h1>
      <p class="mt-2 text-body text-ink-secondary">{{ auth.user?.displayName }}（{{ auth.user?.username }}）</p>
      <div class="mt-4 flex flex-wrap gap-2">
        <el-tag v-for="role in auth.user?.roles ?? []" :key="role" type="info">{{ role }}</el-tag>
      </div>
      <nav class="mt-6" aria-label="主菜单">
        <ul class="divide-y divide-border rounded-md border border-border">
          <li
            v-for="item in menus"
            :key="item.key"
            :data-testid="`menu-${item.key}`"
            class="px-4 py-3 text-body text-ink"
          >
            {{ item.label }}
          </li>
        </ul>
      </nav>
      <p class="mt-6 text-body-sm text-ink-secondary">auth 功能骨架已接入。报修、工单等页面将在后续功能实施中接入。</p>
      <el-button class="mt-6" @click="logout">退出登录</el-button>
    </section>
  </main>
</template>
