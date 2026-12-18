<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{ workspace: 'worker' | 'reporter' | 'unassigned' }>()
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const title = computed(() =>
  props.workspace === 'worker' ? '我的任务' : props.workspace === 'reporter' ? '提交报修' : '暂无访问权限',
)
const description = computed(() =>
  props.workspace === 'worker'
    ? '维修任务服务暂未开放，请联系管理员安排维修工作。'
    : props.workspace === 'reporter'
      ? '在线报修服务暂未开放，请联系后勤服务部门处理报修。'
      : '当前账号尚未分配工作区，请联系管理员。',
)

/** 允许用户结束当前会话并切换账号。 */
async function logout() {
  try {
    await auth.logout()
  } finally {
    await router.replace('/login')
  }
}
</script>

<template>
  <div class="min-h-screen bg-page text-ink">
    <header class="border-b border-line bg-surface-header">
      <div class="mx-auto flex min-h-12 max-w-[1080px] items-center justify-between gap-4 px-4 md:min-h-14 md:px-6">
        <span class="text-title-sm font-semibold">校园报修</span>
        <div class="flex items-center gap-3">
          <span class="text-body-sm text-ink-secondary">{{ auth.user?.displayName }}</span>
          <el-button text class="!min-h-11" @click="logout">退出登录</el-button>
        </div>
      </div>
    </header>
    <main class="mx-auto max-w-[1080px] p-4 md:p-6">
      <p v-if="route.query.denied" role="alert" class="mb-4 rounded-md bg-danger-bg p-3 text-body-sm text-danger-fg">
        {{
          route.query.denied === 'admin'
            ? '无权访问管理后台，已返回当前工作区。'
            : '无权访问该工作区，已返回当前工作区。'
        }}
      </p>
      <h1 class="text-page-title font-semibold">{{ title }}</h1>
      <section class="mt-6 rounded-lg border border-line bg-surface p-card">
        <el-empty :image-size="48" :description="description">
          <template #image
            ><Icon icon="ph:info" class="mx-auto h-12 w-12 text-ink-caption" aria-hidden="true"
          /></template>
        </el-empty>
      </section>
    </main>
  </div>
</template>
