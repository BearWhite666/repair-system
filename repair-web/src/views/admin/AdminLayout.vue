<script setup lang="ts">
import { simulation } from '@/api/emergencies'
import { hasManagementDirectory } from '@/api/taskManagement'
import { getEmergencyCapability } from '@/api/productionEmergencies'
import UserAvatar from '@/components/UserAvatar.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import AppCollapse from '@/components/AppCollapse.vue'
import { Icon } from '@iconify/vue'
import { computed, provide, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { routeRoleDenial } from '@/router/guard'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import { useChatStore } from '@/stores/chat'
import { personalLinks } from '@/router/profileRoutes'
import MobileWorkspaceTabs from '@/components/MobileWorkspaceTabs.vue'

import '@/styles/mobile-workspace.css'
import ThemeToggle from '@/components/ThemeToggle.vue'
import NotificationCenter from '@/components/NotificationCenter.vue'
import logo from '@/assets/brand-logo.svg'
import AdminHeader from '@/components/AdminHeader.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const account = useProfileStore()
const chat = useChatStore()
const workerWorkspace = computed(() => route.meta.workspace === 'worker')
const workerRole = computed(() => auth.user?.roles.includes('WORKER') === true)
const accountRole = computed(() => (workerWorkspace.value && workerRole.value ? '维修工' : '管理员'))
const preferenceKey = 'bx_admin_sidebar'
const large = window.matchMedia('(min-width: 1024px)')
const tablet = window.matchMedia('(min-width: 768px)')
const wide = ref(large.matches)
const mobile = ref(!tablet.matches)
const workerMobile = computed(() => workerWorkspace.value && mobile.value && account.supported)
const mobileChat = computed(
  () => workerMobile.value && route.query.chat === '1' && chat.enabled && chat.ticket === route.query.ticket,
)
const dispatchMobileDetail = computed(
  () =>
    !wide.value &&
    route.name === 'admin-dispatch' &&
    typeof route.query.ticket === 'string' &&
    Boolean(route.query.ticket),
)
const preference = ref<'expanded' | 'collapsed' | null>(readPreference())
const drawerOpen = ref(false)
const accountName = computed(() => auth.user?.displayName || accountRole.value)
const loggingOut = ref(false)
const profile = ref(false)
const logoutConfirm = ref(false)
const logoutCancel = ref<{ $el: HTMLButtonElement }>()
function requestLogout() {
  profile.value = false
  logoutConfirm.value = true
}
const expanded = computed(() => !mobile.value && (preference.value ? preference.value === 'expanded' : wide.value))
const workspaceOpen = ref(true)
const systemOpen = ref(true)
const personalOpen = ref(true)
const catalogReady = ref(false)
provide('adminTicketDirectoryReady', catalogReady)
const formalEmergency = ref(false)
const formalDuty = ref(false)
const canNavigate = (name: string) => !!auth.user && !routeRoleDenial(router.resolve({ name }).meta, auth.user)
const workspaceLinks = computed(() =>
  workerWorkspace.value
    ? workerRole.value
      ? [
          { name: 'worker-tasks', path: '/worker/tasks', label: '我的任务', icon: 'ph:clipboard-text' },
          ...(simulation || formalDuty.value
            ? [{ name: 'duty-emergencies', path: '/duty/emergencies', label: '险情值班', icon: 'ph:shield' }]
            : []),
        ].filter((item) => canNavigate(item.name))
      : []
    : [
        { name: 'admin-dashboard', path: '/admin/dashboard', label: '工作台', icon: 'ph:squares-four' },
        ...(catalogReady.value
          ? [{ name: 'admin-tickets', path: '/admin/tickets', label: '工单管理', icon: 'ph:clipboard-text' }]
          : []),
        { name: 'admin-dispatch', path: '/admin/dispatch', label: '调度安排', icon: 'ph:calendar-blank' },
        ...(!simulation
          ? [{ name: 'admin-inventory', path: '/admin/inventory', label: '库存管理', icon: 'ph:toolbox' }]
          : []),
      ].filter((item) => canNavigate(item.name)),
)
const items = computed(() =>
  workerWorkspace.value
    ? []
    : [
        ...(simulation || formalEmergency.value
          ? [{ name: 'admin-emergencies', path: '/admin/emergencies', label: '险情处理', icon: 'ph:warning-circle' }]
          : []),
        { name: 'admin-users', path: '/admin/users', label: '用户管理', icon: 'ph:users' },
        { name: 'admin-categories', path: '/admin/categories', label: '故障分类', icon: 'ph:squares-four' },
        { name: 'admin-assessment', path: '/admin/assessment', label: '维修工考核', icon: 'ph:chart-bar' },
        { name: 'admin-knowledge', path: '/admin/knowledge', label: '知识库', icon: 'ph:book-open-text' },
        { name: 'admin-audit-logs', path: '/admin/audit-logs', label: '操作审计', icon: 'ph:clipboard-text' },
      ].filter((item) => canNavigate(item.name)),
)
const personal = computed(() =>
  account.supported
    ? personalLinks(workerWorkspace.value ? 'worker' : 'admin').filter((item) => canNavigate(item.name))
    : [],
)
const personalPage = computed(() => personal.value.find((item) => item.name === route.name))
const mobileTabs = computed(() => [
  ...workspaceLinks.value.map((item) => ({
    to: item.path,
    label: item.label,
    icon: item.name === 'duty-emergencies' ? 'ph:shield-check' : item.icon,
    current: item.name === route.name,
  })),
  {
    to: '/worker/me',
    label: '我',
    icon: 'ph:user',
    current: route.path === '/worker/me' || route.path.startsWith('/worker/me/'),
  },
])
function openProfile() {
  if (account.supported) void router.push({ name: workerWorkspace.value ? 'worker-profile' : 'admin-profile' })
  else profile.value = true
}
const breadcrumb = computed(() =>
  personalPage.value
    ? personalPage.value.label
    : workerWorkspace.value
      ? (workspaceLinks.value.find((item) => item.name === route.name)?.label ??
        (route.name === 'duty-emergencies' ? '险情值班' : '我的任务'))
      : route.name === 'admin-tickets'
        ? '工单管理'
        : route.name === 'admin-tickets-layout-preview'
          ? '工单管理（开发预览）'
          : route.name === 'admin-dispatch-duty'
            ? '调度安排 / 值班安排'
            : route.name === 'admin-dispatch-workers'
              ? '调度安排 / 维修工配置'
              : route.name === 'admin-dispatch'
                ? '调度安排'
                : route.name === 'admin-users-import'
                  ? '用户管理 / 导入用户'
                  : [...workspaceLinks.value, ...items.value].find((item) => item.name === route.name)?.label,
)

function readPreference() {
  try {
    const value = localStorage.getItem(preferenceKey)
    return value === 'expanded' || value === 'collapsed' ? value : null
  } catch {
    return null
  }
}

function syncViewport() {
  wide.value = large.matches
  mobile.value = !tablet.matches
  if (!mobile.value) drawerOpen.value = false
}

function toggle() {
  if (mobile.value) {
    drawerOpen.value = true
    return
  }
  preference.value = expanded.value ? 'collapsed' : 'expanded'
  try {
    localStorage.setItem(preferenceKey, preference.value)
  } catch {
    // Keep the in-session preference if persistent storage is unavailable.
  }
}

function active(name: string) {
  return (
    route.name === name ||
    (name === 'admin-users' && route.name === 'admin-users-import') ||
    (name === 'admin-dispatch' && String(route.name).startsWith('admin-dispatch'))
  )
}

async function logout() {
  if (loggingOut.value) return
  loggingOut.value = true
  try {
    await auth.logout().catch(() => undefined)
    logoutConfirm.value = false
    drawerOpen.value = false
    await router.replace('/login')
  } finally {
    loggingOut.value = false
  }
}

watch(
  [() => auth.user?.id, workerWorkspace],
  ([id, worker], _, cleanup) => {
    let current = true
    cleanup(() => (current = false))
    catalogReady.value = false
    if (worker || !id || !auth.user?.roles.includes('ADMIN')) return
    void hasManagementDirectory().then((enabled) => {
      if (current) catalogReady.value = enabled
    })
  },
  { immediate: true },
)

// 角色切换后作废旧能力响应，未成功取得值班资格不能显示菜单。
watch(
  () => auth.user?.id,
  (id, _, cleanup) => {
    let current = true
    cleanup(() => {
      current = false
    })
    formalEmergency.value = false
    formalDuty.value = false
    if (!simulation && id != null)
      void getEmergencyCapability().then((capability) => {
        if (current) {
          formalEmergency.value = !!capability?.canManage
          formalDuty.value = !!capability?.canDuty
        }
      })
  },
  { immediate: true },
)
onMounted(() => {
  large.addEventListener('change', syncViewport)
  tablet.addEventListener('change', syncViewport)
})
onBeforeUnmount(() => {
  large.removeEventListener('change', syncViewport)
  tablet.removeEventListener('change', syncViewport)
})
</script>

<template>
  <div class="admin-scene min-h-screen text-ink">
    <aside
      v-show="!dispatchMobileDetail && !workerMobile"
      id="admin-sidebar"
      class="fixed inset-y-0 left-0 z-sticky flex flex-col border-r border-line admin-sidebar-surface transition-[width] duration-medium"
      :class="expanded ? 'w-sidebar' : 'w-12 md:w-mini'"
      :data-expanded="expanded"
    >
      <div class="mt-6 flex h-header shrink-0 items-center gap-3" :class="expanded ? 'px-6' : 'justify-center'">
        <img :src="logo" data-brand-logo alt="" class="h-8 w-8 shrink-0 md:h-field md:w-field" />
        <span v-if="expanded" class="whitespace-nowrap text-title font-semibold"
          >校园报修<small class="block text-caption font-normal tracking-widest text-ink-caption"
            >管理控制台</small
          ></span
        >
      </div>
      <nav
        v-sliding-selection="'nav'"
        class="mt-6 flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
        :class="expanded ? 'px-4' : 'px-1 md:px-3'"
        :aria-label="workerWorkspace ? '维修导航' : '管理导航'"
      >
        <div class="admin-workspace-nav flex shrink-0 flex-col">
          <button
            v-if="expanded"
            type="button"
            class="admin-nav-group"
            :aria-expanded="workspaceOpen"
            @click="workspaceOpen = !workspaceOpen"
          >
            工作空间<Icon icon="ph:caret-down" :class="{ '-rotate-90': !workspaceOpen }" aria-hidden="true" />
          </button>
          <div v-else class="admin-nav-divider" aria-hidden="true"></div>
          <AppCollapse class="admin-nav-group-body" :open="workspaceOpen || !expanded">
            <div class="admin-nav-group-links flex flex-col gap-1">
              <RouterLink
                v-for="item in workspaceLinks"
                :key="item.name"
                :to="item.path"
                :aria-label="item.label"
                :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
                class="admin-nav-item flex items-center gap-3 rounded-control focus-visible:shadow-focus"
                :class="[
                  expanded ? 'px-3' : 'justify-center',
                  active(item.name)
                    ? 'bg-primary-subtle font-semibold text-link'
                    : 'text-ink-secondary hover:bg-primary-subtle hover:text-link',
                ]"
              >
                <Icon :icon="item.icon" class="h-5 w-5 shrink-0" aria-hidden="true" /><span
                  v-if="expanded"
                  class="text-body"
                  >{{ item.label }}</span
                >
              </RouterLink>
            </div>
          </AppCollapse>
        </div>
        <div v-if="items.length" class="flex shrink-0 flex-col">
          <button
            v-if="expanded"
            type="button"
            class="admin-nav-group"
            :aria-expanded="systemOpen"
            @click="systemOpen = !systemOpen"
          >
            系统管理<Icon icon="ph:caret-down" :class="{ '-rotate-90': !systemOpen }" aria-hidden="true" />
          </button>
          <div v-else class="admin-nav-divider" aria-hidden="true"></div>
          <AppCollapse class="admin-nav-group-body" :open="systemOpen || !expanded">
            <div class="admin-nav-group-links flex flex-col gap-1">
              <el-tooltip
                v-for="item in items"
                :key="item.name"
                :content="item.label"
                :disabled="expanded"
                placement="right"
              >
                <RouterLink
                  :to="item.path"
                  :aria-label="item.label"
                  :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
                  class="admin-nav-item flex items-center gap-3 rounded-control focus-visible:shadow-focus"
                  :class="[
                    expanded ? 'px-3' : 'justify-center',
                    active(item.name)
                      ? 'bg-primary-subtle font-semibold text-link'
                      : 'text-ink-secondary hover:bg-primary-subtle hover:text-link',
                  ]"
                >
                  <Icon :icon="item.icon" class="h-5 w-5 shrink-0" aria-hidden="true" />
                  <span v-if="expanded" class="text-body">{{ item.label }}</span>
                </RouterLink>
              </el-tooltip>
            </div>
          </AppCollapse>
        </div>
        <div v-if="personal.length" class="flex shrink-0 flex-col">
          <button
            v-if="expanded"
            type="button"
            class="admin-nav-group"
            :aria-expanded="personalOpen"
            @click="personalOpen = !personalOpen"
          >
            个人中心<Icon icon="ph:caret-down" :class="{ '-rotate-90': !personalOpen }" aria-hidden="true" />
          </button>
          <div v-else class="admin-nav-divider" aria-hidden="true"></div>
          <AppCollapse class="admin-nav-group-body" :open="personalOpen || !expanded">
            <div class="admin-nav-group-links flex flex-col gap-1">
              <el-tooltip
                v-for="item in personal"
                :key="item.name"
                :content="item.label"
                :disabled="expanded"
                placement="right"
              >
                <RouterLink
                  :to="{ name: item.name }"
                  :aria-label="item.label"
                  :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
                  class="admin-nav-item flex items-center gap-3 rounded-control focus-visible:shadow-focus"
                  :class="[
                    expanded ? 'px-3' : 'justify-center',
                    active(item.name)
                      ? 'bg-primary-subtle font-semibold text-link'
                      : 'text-ink-secondary hover:bg-primary-subtle hover:text-link',
                  ]"
                >
                  <Icon :icon="item.icon" class="h-5 w-5 shrink-0" aria-hidden="true" />
                  <span v-if="expanded" class="text-body">{{ item.label }}</span>
                </RouterLink>
              </el-tooltip>
            </div>
          </AppCollapse>
        </div>
      </nav>
      <div class="shrink-0 border-t border-line" :class="expanded ? 'p-3' : 'py-2'">
        <div v-if="expanded" class="flex min-w-0 items-center gap-2 p-2">
          <button
            type="button"
            class="flex min-w-0 flex-1 items-center gap-2 rounded-control text-left focus-visible:shadow-focus"
            aria-label="个人资料"
            @click="openProfile"
          >
            <UserAvatar :name="accountName" :identity="auth.user?.id ?? accountName" :photo="account.avatarUrl" />
            <span class="min-w-0 flex-1">
              <span class="block truncate text-body-sm font-semibold" :title="accountName">{{ accountName }}</span>
              <small class="block text-caption text-ink-caption">{{ accountRole }}</small>
            </span>
          </button>
          <!-- 悬浮提示不截获原生退出按钮的 Enter / Space，键盘与点击均走确认弹窗。 -->
          <el-tooltip content="退出登录" placement="top" :trigger-keys="[]">
            <button
              type="button"
              aria-label="退出登录"
              class="grid h-11 w-11 shrink-0 place-items-center rounded-control text-ink-secondary hover:bg-danger-bg hover:text-danger-fg focus-visible:shadow-focus"
              :disabled="loggingOut"
              @click="requestLogout"
            >
              <Icon icon="ph:sign-out" class="h-5 w-5" aria-hidden="true" />
            </button>
          </el-tooltip>
        </div>
        <div v-else class="flex justify-center">
          <el-dropdown placement="right-end" trigger="click">
            <button
              type="button"
              class="grid h-11 w-11 place-items-center rounded-control text-link hover:bg-primary-subtle focus-visible:shadow-focus"
              :aria-label="accountRole + '账号菜单'"
              :disabled="loggingOut"
            >
              <Icon icon="ph:user-circle" class="h-6 w-6" aria-hidden="true" />
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item class="!max-w-56" @click="openProfile">
                  <span class="truncate">{{ accountName }}</span>
                </el-dropdown-item>
                <el-dropdown-item divided @click="requestLogout">
                  <Icon icon="ph:sign-out" class="mr-2 h-4 w-4" aria-hidden="true" />
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
    </aside>

    <div
      class="admin-content-surface min-h-screen min-w-0"
      :class="[
        dispatchMobileDetail || workerMobile ? '' : expanded ? 'pl-sidebar' : 'pl-12 md:pl-mini',
        workerMobile && !mobileChat && 'pb-24',
        workerMobile && 'mobile-worker-workspace',
        workerMobile && route.name === 'worker-me' && 'mobile-worker-me-route',
        !(route.name === 'admin-dispatch' && !wide) && 'transition-[padding] duration-medium',
      ]"
    >
      <AdminHeader
        v-if="!dispatchMobileDetail && !workerMobile"
        :mobile="mobile"
        :expanded="expanded"
        :drawer-open="drawerOpen"
        :breadcrumb="breadcrumb"
        :category="route.name === 'admin-categories'"
        :formal-emergency="formalEmergency"
        :workspace="workerWorkspace ? 'worker' : 'admin'"
        :worker-mobile-tabs="workerMobile"
        :personal="!!personalPage"
        @toggle="toggle"
      />
      <header
        v-if="workerMobile && !mobileChat"
        class="mobile-worker-top"
        :class="{ 'mobile-back-header': route.query.ticket || route.name === 'worker-history' }"
      >
        <RouterLink
          v-if="route.query.ticket || route.name === 'worker-history'"
          :to="
            route.query.ticket
              ? { name: String(route.name), query: { ...route.query, ticket: undefined, chat: undefined } }
              : { name: 'worker-me' }
          "
          aria-label="返回"
          class="mobile-back"
          ><Icon icon="ph:arrow-left"
        /></RouterLink>
        <h1>{{ route.query.ticket ? '任务详情' : route.name === 'worker-me' ? '个人中心' : breadcrumb }}</h1>
        <div class="flex shrink-0 items-center" id="mobile-worker-actions">
          <ThemeToggle
            v-if="
              route.name !== 'worker-tasks' &&
              route.name !== 'duty-emergencies' &&
              route.name !== 'worker-history' &&
              !route.query.ticket
            "
          />
          <span v-show="!route.query.ticket && route.name !== 'worker-history' && route.name !== 'duty-emergencies'"
            ><NotificationCenter role="worker"
          /></span>
        </div>
      </header>
      <RouterView v-slot="{ Component }">
        <component :is="Component" :key="String($route.name)" />
      </RouterView>
      <MobileWorkspaceTabs v-if="workerMobile && !mobileChat && !route.query.ticket" :items="mobileTabs" />
      <el-dialog v-model="profile" title="个人资料" class="reference-dialog" align-center>
        <template #header="{ titleId }"
          ><AdminDialogHeading
            :id="titleId"
            title="个人资料"
            :subtitle="workerWorkspace ? '校园报修维修工作区' : '校园报修管理台'"
            icon="ph:user-circle"
        /></template>
        <div class="flex items-center gap-3 rounded-control bg-field p-4">
          <UserAvatar :name="accountName" :identity="auth.user?.id ?? accountName" />
          <div class="min-w-0 break-all">
            <strong>{{ accountName }}</strong>
            <p class="text-body-sm text-ink-caption">
              {{ workerWorkspace && workerRole ? '维修工 · 校园报修工作区' : '系统管理员 · 校园报修管理台' }}
            </p>
          </div>
        </div>
        <template #footer>
          <el-button @click="profile = false">关闭</el-button>
          <el-button type="danger" @click="requestLogout">退出登录</el-button>
        </template>
      </el-dialog>
      <el-dialog
        v-model="logoutConfirm"
        title="退出登录"
        class="reference-dialog"
        align-center
        :show-close="!loggingOut"
        :close-on-press-escape="!loggingOut"
        :close-on-click-modal="!loggingOut"
        @opened="logoutCancel?.$el.focus()"
      >
        <template #header="{ titleId }"
          ><AdminDialogHeading :id="titleId" title="退出登录" subtitle="请确认操作范围" icon="ph:sign-out" danger
        /></template>
        <p>退出后需要重新登录，已保存的数据不会丢失。</p>
        <template #footer>
          <el-button ref="logoutCancel" :disabled="loggingOut" @click="logoutConfirm = false">取消</el-button>
          <el-button type="danger" :loading="loggingOut" @click="logout">确认退出</el-button>
        </template>
      </el-dialog>
    </div>

    <el-drawer v-model="drawerOpen" title="校园报修" direction="ltr" size="240px">
      <nav id="admin-mobile-nav" class="space-y-1" :aria-label="workerWorkspace ? '移动端维修导航' : '移动端管理导航'">
        <RouterLink
          v-for="item in workspaceLinks"
          :key="item.name"
          :to="item.path"
          :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
          class="flex min-h-11 items-center gap-3 rounded-control px-3 focus-visible:shadow-focus"
          :class="
            active(item.name)
              ? 'bg-primary-subtle font-semibold text-link'
              : 'text-ink-secondary hover:bg-primary-subtle'
          "
          @click="drawerOpen = false"
          ><Icon :icon="item.icon" class="h-5 w-5" aria-hidden="true" />{{ item.label }}</RouterLink
        >
        <RouterLink
          v-for="item in items"
          :key="item.name"
          :to="item.path"
          :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
          class="flex min-h-11 items-center gap-3 rounded-control px-3 focus-visible:shadow-focus"
          :class="
            active(item.name)
              ? 'bg-primary-subtle font-semibold text-link'
              : 'text-ink-secondary hover:bg-primary-subtle'
          "
          @click="drawerOpen = false"
        >
          <Icon :icon="item.icon" class="h-5 w-5" aria-hidden="true" />
          {{ item.label }}
        </RouterLink>
        <RouterLink
          v-for="item in personal"
          :key="item.name"
          :to="{ name: item.name }"
          class="flex min-h-touch items-center gap-3 rounded-control px-3 focus-visible:shadow-focus"
          :class="
            active(item.name)
              ? 'bg-primary-subtle font-semibold text-link'
              : 'text-ink-secondary hover:bg-primary-subtle'
          "
          @click="drawerOpen = false"
          ><Icon :icon="item.icon" class="h-5 w-5" aria-hidden="true" />{{ item.label }}</RouterLink
        >
      </nav>
    </el-drawer>
  </div>
</template>
