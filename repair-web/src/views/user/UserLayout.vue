<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import ThemeToggle from '@/components/ThemeToggle.vue'
import logo from '@/assets/logo.png'
const auth = useAuthStore()
const router = useRouter()
const desktop = [
  ['home', '首页'],
  ['report', '我要报修'],
  ['orders', '我的工单'],
  ['ai', 'AI 助手'],
  ['help', '帮助中心'],
]
const mobile = [
  ['home', '首页', 'ph:house'],
  ['orders', '工单', 'ph:clipboard-text'],
  ['report', '报修', 'ph:plus'],
  ['ai', 'AI 助手', 'ph:chat-circle-dots'],
  ['me', '我的', 'ph:user-circle'],
]
async function logout() {
  try {
    await auth.logout()
  } finally {
    await router.replace('/login')
  }
}
</script>
<template>
  <div class="min-h-screen bg-page text-ink max-[820px]:pb-24">
    <header class="border-b border-line bg-surface">
      <div class="mx-auto flex h-14 w-[92%] max-w-[1080px] items-center justify-between min-[821px]:h-[72px]">
        <RouterLink to="/user/home" class="flex items-center gap-2.5 text-title font-bold"
          ><img
            :src="logo"
            class="h-8 w-8 rounded-control min-[821px]:h-10 min-[821px]:w-10"
            alt=""
          />校园报修</RouterLink
        >
        <nav class="hidden h-full items-center gap-5 min-[821px]:flex lg:gap-9">
          <RouterLink
            v-for="[path, label] in desktop"
            :key="path"
            :to="'/user/' + path"
            class="flex h-full items-center text-body hover:text-primary"
            active-class="border-b-2 border-primary text-primary"
            >{{ label }}</RouterLink
          >
        </nav>
        <div class="flex items-center gap-3">
          <ThemeToggle />
          <RouterLink to="/user/messages" aria-label="消息中心" class="p-2 hover:text-primary"
            ><Icon icon="ph:bell" class="h-5 w-5"
          /></RouterLink>
          <el-dropdown class="account" trigger="click" @command="logout"
            ><button class="flex items-center gap-2 border-l border-line pl-4 text-ink">
              <Icon icon="ph:user-circle" class="h-8 w-8" /><span class="max-w-24 truncate">{{
                auth.user?.displayName
              }}</span
              ><Icon icon="ph:caret-down" />
            </button>
            <template #dropdown
              ><el-dropdown-menu
                ><el-dropdown-item command="logout">退出登录</el-dropdown-item></el-dropdown-menu
              ></template
            ></el-dropdown
          >
        </div>
      </div>
    </header>
    <RouterView v-slot="{ Component }"
      ><KeepAlive include="ReportView"
        ><component :is="Component" :key="String(auth.user?.id) + String($route.name)" /></KeepAlive
    ></RouterView>
    <nav
      class="fixed inset-x-0 bottom-0 z-10 flex justify-around border-t border-line bg-surface pt-2 pb-[calc(10px+env(safe-area-inset-bottom))] min-[821px]:hidden"
    >
      <RouterLink
        v-for="[path, label, icon] in mobile"
        :key="path"
        :to="'/user/' + path"
        class="grid min-w-12 justify-items-center gap-1 text-caption"
        active-class="text-primary"
        ><Icon :icon="icon" class="h-6 w-6" />{{ label }}</RouterLink
      >
    </nav>
  </div>
</template>
<style scoped>
@media (max-width: 820px) {
  .account {
    display: none;
  }
}
</style>
