<script setup lang="ts">
import UserAvatar from '@/components/UserAvatar.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import { Icon } from '@iconify/vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

import logo from '@/assets/logo.png'
import AdminHeader from '@/components/AdminHeader.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const preferenceKey = 'bx_admin_sidebar'
const large = window.matchMedia('(min-width: 1024px)')
const tablet = window.matchMedia('(min-width: 768px)')
const wide = ref(large.matches)
const mobile = ref(!tablet.matches)
const preference = ref<'expanded' | 'collapsed' | null>(readPreference())
const drawerOpen = ref(false)
const accountName = computed(() => auth.user?.displayName || '管理员')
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
const workspaceItems = [
  { label: '工作台', icon: 'ph:squares-four' },
  { label: '工单管理', icon: 'ph:clipboard-text' },
  { label: '调度安排', icon: 'ph:calendar-blank' },
]
const items = [
  { name: 'admin-users', path: '/admin/users', label: '用户管理', icon: 'ph:users' },
  { name: 'admin-categories', path: '/admin/categories', label: '故障分类', icon: 'ph:squares-four' },
] as const
const breadcrumb = computed(() =>
  route.name === 'admin-users-import' ? '用户管理 / 导入用户' : items.find((item) => item.name === route.name)?.label,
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

function active(name: (typeof items)[number]['name']) {
  return route.name === name || (name === 'admin-users' && route.name === 'admin-users-import')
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
      id="admin-sidebar"
      class="fixed inset-y-0 left-0 z-sticky flex flex-col border-r border-line admin-sidebar-surface transition-[width] duration-medium"
      :class="expanded ? 'w-sidebar' : 'w-12 md:w-mini'"
      :data-expanded="expanded"
    >
      <div class="mt-6 flex h-header shrink-0 items-center gap-3" :class="expanded ? 'px-6' : 'justify-center'">
        <img :src="logo" alt="" class="h-8 w-8 shrink-0 md:h-field md:w-field rounded-control shadow-card" />
        <span v-if="expanded" class="whitespace-nowrap text-title font-semibold"
          >校园报修<small class="block text-caption font-normal tracking-widest text-ink-caption"
            >管理控制台</small
          ></span
        >
      </div>
      <nav
        class="mt-6 min-h-0 flex-1 space-y-1 overflow-y-auto"
        :class="expanded ? 'px-4' : 'px-1 md:px-3'"
        aria-label="管理导航"
      >
        <div class="admin-workspace-nav">
          <button
            v-if="expanded"
            type="button"
            class="admin-nav-group"
            :aria-expanded="workspaceOpen"
            @click="workspaceOpen = !workspaceOpen"
          >
            工作空间<Icon icon="ph:caret-down" :class="{ '-rotate-90': !workspaceOpen }" />
          </button>
          <div v-else class="admin-nav-divider" aria-hidden="true"></div>
          <ul v-if="workspaceOpen || !expanded" aria-label="尚未开放的工作空间模块">
            <li
              v-for="item in workspaceItems"
              :key="item.label"
              :title="item.label + '（暂未开放）'"
              class="admin-upcoming-row"
              :class="{ 'justify-center': !expanded }"
            >
              <Icon :icon="item.icon" aria-hidden="true" /><span v-if="expanded">{{ item.label }}</span>
            </li>
          </ul>
        </div>
        <div v-if="expanded" class="admin-nav-group">系统管理</div>
        <el-tooltip v-for="item in items" :key="item.name" :content="item.label" :disabled="expanded" placement="right">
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
      </nav>
      <div class="shrink-0 border-t border-line" :class="expanded ? 'p-3' : 'py-2'">
        <div v-if="expanded" class="flex min-w-0 items-center gap-2 p-2">
          <button
            type="button"
            class="flex min-w-0 flex-1 items-center gap-2 rounded-control text-left focus-visible:shadow-focus"
            aria-label="个人资料"
            @click="profile = true"
          >
            <UserAvatar :name="accountName" :identity="auth.user?.id ?? accountName" />
            <span class="min-w-0 flex-1">
              <span class="block truncate text-body-sm font-semibold" :title="accountName">{{ accountName }}</span>
              <small class="block text-caption text-ink-caption">管理员</small>
            </span>
          </button>
          <el-tooltip content="退出登录" placement="top">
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
              aria-label="管理员账号菜单"
              :disabled="loggingOut"
            >
              <Icon icon="ph:user-circle" class="h-6 w-6" aria-hidden="true" />
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item class="!max-w-56" @click="profile = true">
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
      class="admin-content-surface min-h-screen min-w-0 transition-[padding] duration-medium"
      :class="expanded ? 'pl-sidebar' : 'pl-12 md:pl-mini'"
    >
      <AdminHeader
        :mobile="mobile"
        :expanded="expanded"
        :drawer-open="drawerOpen"
        :breadcrumb="breadcrumb"
        :category="route.name === 'admin-categories'"
        @toggle="toggle"
      />
      <RouterView />
      <el-dialog v-model="profile" title="个人资料" class="reference-dialog" align-center>
        <template #header="{ titleId }"
          ><AdminDialogHeading :id="titleId" title="个人资料" subtitle="校园报修管理台" icon="ph:user-circle"
        /></template>
        <div class="flex items-center gap-3 rounded-control bg-field p-4">
          <UserAvatar :name="accountName" :identity="auth.user?.id ?? accountName" />
          <div class="min-w-0 break-all">
            <strong>{{ accountName }}</strong>
            <p class="text-body-sm text-ink-caption">系统管理员 · 校园报修管理台</p>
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
      <nav id="admin-mobile-nav" class="space-y-1" aria-label="移动端管理导航">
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
      </nav>
    </el-drawer>
  </div>
</template>
