<script setup lang="ts">
import '@/styles/mobile-portal-refinement.css'
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import workerPortrait from '@/assets/mobile-worker-portrait.webp'
import graduationCap from '@iconify-icons/ph/graduation-cap-fill'
import phone from '@iconify-icons/ph/phone'
import { computed, nextTick, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'
import AdminPage from '@/components/AdminPage.vue'
import AccountProfilePanel from '@/components/AccountProfilePanel.vue'
import PasswordForm from '@/components/auth/PasswordForm.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import { type PersonalWorkspace } from '@/router/profileRoutes'

const auth = useAuthStore()
const profile = useProfileStore()
const route = useRoute()
const router = useRouter()
const workspace = computed<PersonalWorkspace>(() =>
  route.meta.workspace === 'worker' || route.meta.workspace === 'admin' ? route.meta.workspace : 'user',
)
const landing = computed(() => route.name === workspace.value + '-me')
const security = computed(() => route.name === workspace.value + '-security')
const settings = [
  { suffix: 'profile', label: '个人资料', icon: 'ph:user-circle' },
  { suffix: 'profile', label: '联系方式', icon: phone, hash: '#contact' },
  { suffix: 'security', label: '账号安全', icon: 'ph:lock-key' },
]
const role = computed(() => ({ user: '报修人', worker: '维修工', admin: '管理员' })[workspace.value])
const noLabel = computed(() =>
  profile.data?.personType === 'STUDENT' ? '学号' : profile.data?.personType === 'STAFF' ? '工号' : '学工号',
)
const maskedPhone = computed(() => {
  const digits = profile.data?.phone?.replace(/[^0-9]/g, '') ?? ''
  return digits.length >= 9 ? digits.slice(0, 3) + '****' + digits.slice(-4) : digits ? '已设置' : ''
})

watch(
  [() => route.hash, () => profile.available],
  async ([hash, ready]) => {
    if (hash !== '#contact' || !ready) return
    await nextTick()
    document.getElementById('contact')?.scrollIntoView({ block: 'nearest' })
  },
  { immediate: true },
)

async function logout() {
  try {
    await ElMessageBox.confirm('退出后需要重新登录，已保存的数据不会丢失。', '退出登录', {
      confirmButtonText: '确认退出',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await auth.logout()
  } finally {
    await router.replace({ name: 'login' })
  }
}
</script>

<template>
  <AdminPage
    :title="landing ? '我' : '个人中心'"
    :embedded="workspace === 'user' || landing"
    :class="[
      landing && workspace === 'worker' && 'px-4 py-5',
      landing && workspace !== 'admin' && 'mobile-profile-frame',
    ]"
  >
    <RouterLink
      v-if="!landing && workspace !== 'admin' && profile.supported"
      class="mb-3 flex min-h-touch w-fit items-center gap-2 rounded-control text-body-sm text-link focus-visible:shadow-focus"
      :class="workspace === 'worker' ? 'md:hidden' : 'min-[821px]:hidden'"
      :to="{ name: workspace + '-me' }"
      ><Icon icon="ph:arrow-left" aria-hidden="true" />返回个人中心</RouterLink
    >
    <section
      v-if="security && profile.supported"
      class="min-w-0 rounded-table border border-line bg-surface p-4 md:p-page"
      aria-labelledby="account-security"
    >
      <h2 id="account-security" class="border-b border-line pb-4 text-title font-semibold">账号安全</h2>
      <div class="max-w-xl pt-4">
        <h3 class="mb-4 font-semibold">修改密码</h3>
        <PasswordForm />
      </div>
    </section>
    <section
      v-else-if="landing && workspace === 'user' && !profile.supported"
      class="rounded-xl border border-line bg-surface p-6"
    >
      <h1 class="text-display font-semibold">{{ auth.user?.displayName }}</h1>
      <RouterLink class="my-6 block text-link" to="/user/help">帮助中心</RouterLink>
      <el-button @click="logout">退出登录</el-button>
    </section>
    <AppSkeleton v-else-if="profile.loading" variant="detail" :rows="4" label="正在读取个人资料…" framed class="p-4" />
    <div v-else-if="!profile.data" class="rounded-table border border-line bg-surface p-4">
      <p role="status">
        {{ profile.supported ? profile.error || '个人资料暂不可用。' : '当前版本暂未开放个人中心。' }}
      </p>
      <div class="mt-3 flex flex-wrap gap-2">
        <el-button v-if="profile.supported && profile.error" @click="profile.ensure(true)">重新读取</el-button>
        <el-button v-if="landing" type="danger" plain @click="logout">退出登录</el-button>
      </div>
    </div>
    <div v-else>
      <div
        v-if="landing"
        class="mobile-profile space-y-5"
        :class="workspace === 'user' ? 'min-[821px]:hidden' : 'md:hidden'"
      >
        <h1 class="sr-only">个人中心</h1>
        <section
          class="mobile-profile-hero flex min-w-0 flex-wrap items-center gap-3 rounded-table border border-line bg-surface p-4"
          aria-label="账号概览"
        >
          <span v-if="!profile.avatarUrl" class="mobile-profile-avatar" aria-hidden="true">
            <img v-if="workspace === 'worker'" class="mobile-profile-worker-portrait" :src="workerPortrait" alt="" />
            <Icon v-else :icon="graduationCap" />
          </span>
          <UserAvatar
            v-else
            :name="profile.data.displayName"
            :identity="auth.user?.id ?? profile.data.employeeNo"
            :photo="profile.avatarUrl"
            large
          />
          <div class="mobile-profile-identity min-w-0 flex-1">
            <p class="flex flex-wrap items-center gap-2 break-words font-semibold">
              {{ profile.data.displayName }}
              <el-tag round size="small">{{ role }}</el-tag>
            </p>
            <p v-if="profile.data.department" class="mt-1 break-words text-body-sm text-ink-secondary">
              {{ profile.data.department }}
            </p>
            <p class="break-words text-body-sm text-ink-caption">{{ noLabel }} {{ profile.data.employeeNo }}</p>
          </div>
          <RouterLink
            class="mobile-edit-profile flex min-h-touch items-center gap-1 rounded-control text-body-sm text-link focus-visible:shadow-focus"
            :to="{ name: workspace + '-profile' }"
          >
            <Icon icon="ph:pencil-simple" class="h-4 w-4" aria-hidden="true" />编辑资料
          </RouterLink>
        </section>
        <section v-if="workspace !== 'admin'" aria-labelledby="mobile-profile-orders">
          <h2 id="mobile-profile-orders" class="mb-2 text-title font-semibold">工单记录</h2>
          <RouterLink
            :to="{ name: workspace + '-history' }"
            class="flex min-h-touch items-center gap-3 rounded-table border border-line bg-surface px-4 py-3 focus-visible:shadow-focus"
          >
            <Icon icon="ph:arrow-counter-clockwise" class="mobile-profile-icon h-5 w-5 text-link" aria-hidden="true" />
            <span class="flex-1">历史工单</span
            ><Icon icon="ph:caret-right" class="h-4 w-4 text-ink-caption" aria-hidden="true" />
          </RouterLink>
        </section>
        <section aria-labelledby="mobile-profile-settings">
          <h2 id="mobile-profile-settings" class="mb-2 text-title font-semibold">个人设置</h2>
          <ul class="divide-y divide-line rounded-table border border-line bg-surface px-4">
            <li v-for="option in settings" :key="option.label">
              <RouterLink
                :to="{ name: workspace + '-' + option.suffix, hash: option.hash }"
                class="flex min-h-touch items-center gap-3 rounded-control py-3 focus-visible:shadow-focus"
              >
                <Icon
                  :icon="option.icon"
                  class="mobile-profile-icon h-5 w-5 shrink-0 text-ink-secondary"
                  aria-hidden="true"
                />
                <span class="min-w-0 flex-1">{{ option.label }}</span>
                <small class="text-caption text-ink-caption">{{
                  option.hash ? maskedPhone : option.suffix === 'security' ? '修改密码' : ''
                }}</small>
                <Icon icon="ph:caret-right" class="h-4 w-4 shrink-0 text-ink-caption" aria-hidden="true" />
              </RouterLink>
            </li>
          </ul>
        </section>
        <el-button class="mobile-profile-logout !h-touch !w-full" plain type="danger" @click="logout"
          >退出登录</el-button
        >
      </div>
      <AccountProfilePanel
        :class="landing ? (workspace === 'user' ? 'hidden min-[821px]:block' : 'hidden md:block') : ''"
      />
    </div>
  </AdminPage>
</template>
