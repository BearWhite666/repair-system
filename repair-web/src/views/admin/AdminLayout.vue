<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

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
const expanded = computed(() => !mobile.value && (preference.value ? preference.value === 'expanded' : wide.value))
const items = [
  { name: 'admin-categories', path: '/admin/categories', label: '故障分类', icon: 'ph:squares-four' },
  { name: 'admin-users', path: '/admin/users', label: '用户管理', icon: 'ph:users' },
] as const
const breadcrumb = computed(() =>
  route.name === 'admin-users-import' ? '用户管理 / 导入用户' : route.name === 'admin-users' ? '用户管理' : '基础资料',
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
  <div class="min-h-screen bg-page text-ink">
    <aside
      id="admin-sidebar"
      class="fixed inset-y-0 left-0 z-sticky flex flex-col border-r border-line bg-surface-sidebar"
      :class="expanded ? 'w-sidebar' : 'w-12'"
      :data-expanded="expanded"
    >
      <div class="flex h-14 shrink-0 items-center gap-3" :class="expanded ? 'px-6' : 'justify-center'">
        <Icon icon="ph:wrench" class="h-6 w-6 shrink-0 text-primary" aria-hidden="true" />
        <span v-if="expanded" class="font-semibold">校园报修</span>
      </div>
      <nav
        class="mt-6 min-h-0 flex-1 space-y-1 overflow-y-auto"
        :class="expanded ? 'px-3' : 'px-1'"
        aria-label="管理导航"
      >
        <el-tooltip v-for="item in items" :key="item.name" :content="item.label" :disabled="expanded" placement="right">
          <RouterLink
            :to="item.path"
            :aria-label="item.label"
            :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
            class="flex min-h-11 items-center gap-3 rounded-md focus-visible:shadow-focus"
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
        <div v-if="expanded" class="flex min-w-0 items-center gap-2 rounded-lg border border-line bg-page p-2">
          <span class="grid h-9 w-9 shrink-0 place-items-center rounded-md bg-primary-subtle text-link">
            <Icon icon="ph:user-circle" class="h-6 w-6" aria-hidden="true" />
          </span>
          <div class="min-w-0 flex-1">
            <p class="truncate text-body-sm font-semibold" :title="accountName">{{ accountName }}</p>
            <p class="text-caption text-ink-caption">管理员</p>
          </div>
          <el-tooltip content="退出登录" placement="top">
            <button
              type="button"
              aria-label="退出登录"
              class="grid h-11 w-11 shrink-0 place-items-center rounded-md text-ink-secondary hover:bg-danger-bg hover:text-danger-fg focus-visible:shadow-focus"
              :disabled="loggingOut"
              @click="logout"
            >
              <Icon icon="ph:sign-out" class="h-5 w-5" aria-hidden="true" />
            </button>
          </el-tooltip>
        </div>
        <div v-else class="flex justify-center">
          <el-dropdown placement="right-end" trigger="click">
            <button
              type="button"
              class="grid h-11 w-11 place-items-center rounded-md text-link hover:bg-primary-subtle focus-visible:shadow-focus"
              aria-label="管理员账号菜单"
              :disabled="loggingOut"
            >
              <Icon icon="ph:user-circle" class="h-6 w-6" aria-hidden="true" />
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled class="!max-w-56">
                  <span class="truncate">{{ accountName }}</span>
                </el-dropdown-item>
                <el-dropdown-item divided @click="logout">
                  <Icon icon="ph:sign-out" class="mr-2 h-4 w-4" aria-hidden="true" />
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
    </aside>

    <div class="min-w-0" :class="expanded ? 'pl-sidebar' : 'pl-12'">
      <header
        class="sticky top-0 z-sticky flex h-14 items-center justify-between gap-2 border-b border-line bg-surface-header px-2 sm:px-4 md:px-6"
      >
        <div class="flex min-w-0 items-center gap-2">
          <el-button
            class="!h-10 !w-10 shrink-0"
            text
            :aria-label="mobile ? '打开导航' : expanded ? '折叠侧栏' : '展开侧栏'"
            :aria-expanded="mobile ? drawerOpen : expanded"
            :aria-controls="mobile ? 'admin-mobile-nav' : 'admin-sidebar'"
            @click="toggle"
          >
            <Icon :icon="mobile ? 'ph:list' : 'ph:sidebar-simple'" class="h-5 w-5" aria-hidden="true" />
          </el-button>
          <span class="shrink-0 text-body-sm text-ink-secondary">管理后台</span>
          <span class="hidden truncate text-caption text-ink-caption sm:inline">/ {{ breadcrumb }}</span>
        </div>
      </header>
      <RouterView />
    </div>

    <el-drawer v-model="drawerOpen" title="校园报修" direction="ltr" size="240px">
      <nav id="admin-mobile-nav" class="space-y-1" aria-label="移动端管理导航">
        <RouterLink
          v-for="item in items"
          :key="item.name"
          :to="item.path"
          :aria-current="route.name === item.name ? 'page' : active(item.name) ? 'location' : undefined"
          class="flex min-h-11 items-center gap-3 rounded-md px-3 focus-visible:shadow-focus"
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
