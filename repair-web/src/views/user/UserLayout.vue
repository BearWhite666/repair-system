<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed } from 'vue'
import { useChatStore } from '@/stores/chat'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import MobileWorkspaceTabs from '@/components/MobileWorkspaceTabs.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import ThemeToggle from '@/components/ThemeToggle.vue'
import NotificationCenter from '@/components/NotificationCenter.vue'
import RepairAssistant from './RepairAssistant.vue'
import '@/styles/mobile-workspace.css'
import logo from '@/assets/brand-logo.svg'
const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const chat = useChatStore()
const profile = useProfileStore()
const chatView = computed(
  () =>
    ['user-orders', 'user-history'].includes(String(route.name)) &&
    route.query.chat === '1' &&
    chat.enabled &&
    chat.ticket === route.params.id,
)
function clearNoticeQuery() {
  if (route.query.notifications !== 'open') return
  const query = { ...route.query }
  delete query.notifications
  void router.replace({ query })
}
const mobileReport = computed(() => route.name === 'user-report')
const mobileTitle = computed(() => {
  if (route.name === 'user-home') return ''
  if (route.name === 'user-me') return '个人中心'
  if (route.name === 'user-orders' && !route.params.id) return '我的工单'
  return ''
})
const desktop = [
  ['home', '首页'],
  ['report', '我要报修'],
  ['orders', '我的工单'],
  ['help', '帮助中心'],
]
const mobile = [
  ['home', '首页', 'ph:house'],
  ['orders', '工单', 'ph:clipboard-text'],
  ['report', '报修', 'ph:plus'],
  ['me', '我的', 'ph:user-circle'],
]
const profileTabs = computed(() =>
  [
    { path: 'home', label: '首页', icon: 'ph:house' },
    { path: 'report', label: '报修', icon: 'ph:wrench' },
    { path: 'orders', label: '工单', icon: 'ph:clipboard-text' },
    { path: 'me', label: '我', icon: 'ph:user' },
  ].map(({ path, label, icon }) => ({
    to: '/user/' + path,
    label,
    icon,
    current: route.path === '/user/' + path || route.path.startsWith('/user/' + path + '/'),
  })),
)
async function accountCommand(command: string) {
  if (command === 'me') {
    await router.push({ name: 'user-profile' })
    return
  }
  if (command !== 'logout') return
  try {
    await auth.logout()
  } finally {
    await router.replace('/login')
  }
}
</script>
<template>
  <div
    class="min-h-screen bg-page text-ink mobile-user-workspace"
    :class="[
      chatView ? '' : 'max-[820px]:pb-24',
      {
        'mobile-report-route': mobileReport,
        'mobile-home-route': route.name === 'user-home',
        'mobile-me-route': route.name === 'user-me',
        'mobile-help-route': route.name === 'user-help',
        'mobile-history-route': route.name === 'user-history',
        'mobile-order-detail-route': ['user-orders', 'user-history'].includes(String(route.name)) && !!route.params.id,
        'mobile-orders-route': route.name === 'user-orders' && !route.params.id,
      },
    ]"
  >
    <header class="mobile-user-top border-b border-line bg-surface">
      <div class="mx-auto flex h-14 w-[92%] max-w-[1080px] items-center justify-between min-[821px]:h-[72px]">
        <RouterLink to="/user/home" class="mobile-brand flex items-center gap-2.5 text-title font-bold"
          ><img
            :src="logo"
            data-brand-logo
            class="h-8 w-8 min-[821px]:h-10 min-[821px]:w-10"
            alt=""
          />校园报修</RouterLink
        >
        <h1 v-if="mobileTitle" class="mobile-route-title min-[821px]:hidden">{{ mobileTitle }}</h1>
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
          <NotificationCenter
            role="reporter"
            :open-from-route="route.query.notifications === 'open'"
            @closed="clearNoticeQuery"
          />
          <el-dropdown class="account" trigger="click" @command="accountCommand"
            ><button
              type="button"
              aria-label="账号菜单"
              class="flex items-center gap-2 border-l border-line pl-4 text-ink"
            >
              <UserAvatar
                v-if="profile.supported && auth.user"
                :name="auth.user.displayName"
                :identity="auth.user.id"
                :photo="profile.avatarUrl"
              />
              <Icon v-else icon="ph:user-circle" class="h-8 w-8" aria-hidden="true" /><span class="max-w-24 truncate">{{
                auth.user?.displayName
              }}</span
              ><Icon icon="ph:caret-down" />
            </button>
            <template #dropdown
              ><el-dropdown-menu>
                <el-dropdown-item v-if="profile.supported" command="me">个人中心</el-dropdown-item>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu></template
            ></el-dropdown
          >
        </div>
      </div>
    </header>
    <RouterView v-slot="{ Component }"
      ><KeepAlive include="ReportView"
        ><component :is="Component" :key="String(auth.user?.id) + String($route.name)" /></KeepAlive
    ></RouterView>
    <RepairAssistant v-if="auth.user?.roles.includes('REPORTER')" :key="auth.user.id" />
    <MobileWorkspaceTabs
      v-if="!chatView && profile.supported"
      class="mobile-user-nav min-[821px]:hidden"
      :items="profileTabs"
    />
    <nav
      v-else-if="!chatView"
      class="mobile-user-nav fixed inset-x-0 bottom-0 z-10 flex justify-around border-t border-line bg-surface pt-2 pb-[calc(10px+env(safe-area-inset-bottom))] min-[821px]:hidden"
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
