<script setup lang="ts">
import '@/styles/mobile-portal-refinement.css'
import AppSkeleton from '@/components/AppSkeleton.vue'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import { useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import OrderRow from './OrderRow.vue'
import { orders, type Order } from '@/api/progress'
import { faqApi, type FaqItem } from '@/api/knowledge'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
const auth = useAuthStore()
const route = useRoute()
const profile = useProfileStore()
const home = computed(() => route.name === 'user-home')
const recent = ref<Order[]>()
const failed = ref(false)
async function loadRecent() {
  failed.value = false
  try {
    recent.value = (await orders({ size: 3, bucket: profile.supported ? 'active' : undefined })).result.items
  } catch {
    failed.value = true
  }
}
watch(
  home,
  (value) => {
    if (value) void loadRecent()
  },
  { immediate: true },
)
const shortcuts = [
  ['orders', '我的工单', '查看维修进度', 'ph:clipboard-text'],
  ['help', '自助排查', '查找解决方法', 'ph:toolbox'],
  ['messages', '消息中心', '查看最新通知', 'ph:bell'],
]
const questions = ref<FaqItem[]>()
const questionsFailed = ref(false)
let questionsRequest: AbortController | undefined
async function loadQuestions() {
  questionsRequest?.abort()
  const request = new AbortController()
  questionsRequest = request
  questions.value = undefined
  questionsFailed.value = false
  try {
    const response = await faqApi.search({ size: 4, contextKey: crypto.randomUUID() }, request.signal)
    if (!request.signal.aborted) questions.value = response.data.items
  } catch {
    if (!request.signal.aborted) questionsFailed.value = true
  }
}
watch(
  [home, () => auth.token],
  ([value]) => {
    questionsRequest?.abort()
    questions.value = undefined
    questionsFailed.value = false
    if (value) void loadQuestions()
  },
  { immediate: true },
)
onBeforeUnmount(() => questionsRequest?.abort())
const hour = new Date().getHours()
const greeting = hour < 6 || hour >= 18 ? '晚上好' : hour < 12 ? '上午好' : '下午好'
const service = computed(() => shortcuts.find(([path]) => route.name === 'user-' + path))
</script>
<template>
  <main class="mobile-home mx-auto w-[92%] max-w-[1080px] py-4 min-[821px]:py-6">
    <p v-if="route.query.denied" role="alert" class="mb-3 text-danger-fg">无权访问该工作区，已返回服务首页。</p>
    <template v-if="home">
      <div class="campus mobile-home-hero rounded-table px-5 py-6 min-[821px]:px-11 min-[821px]:py-10">
        <h1 class="max-w-[65%] break-words text-display font-bold min-[821px]:text-metric-lg">
          <span class="mobile-home-greeting hidden min-[821px]:inline"
            >{{ greeting }}，{{ auth.user?.displayName }}</span
          ><span class="mobile-home-greeting-part min-[821px]:hidden">{{ greeting }}，</span
          ><span class="mobile-home-greeting-part min-[821px]:hidden">{{ auth.user?.displayName }}</span>
        </h1>
        <p
          class="mobile-home-caption mt-1.5 mb-4 max-w-36 text-body-sm min-[821px]:mb-6 min-[821px]:max-w-none min-[821px]:text-title-sm"
        >
          校园里的小问题，我们一起解决。
        </p>
        <RouterLink
          class="inline-flex h-11 items-center gap-2 rounded-pill bg-primary px-6 font-semibold text-primary-on hover:brightness-95"
          to="/user/report"
          ><Icon icon="ph:plus" class="h-5 w-5" />我要报修</RouterLink
        >
      </div>
      <div
        class="mobile-home-shortcuts my-4 grid grid-cols-3 rounded-xl border border-line bg-surface py-4 min-[821px]:my-6 min-[821px]:divide-x min-[821px]:divide-line min-[821px]:py-5"
      >
        <RouterLink
          v-for="[path, label, caption, icon] in shortcuts"
          :key="path"
          :to="'/user/' + path"
          class="mobile-shortcut flex flex-col items-center gap-2 hover:text-primary min-[821px]:flex-row min-[821px]:px-4 lg:gap-4 lg:px-6"
          ><Icon
            :icon="icon"
            class="mobile-shortcut-icon h-7 w-7 lg:h-8 lg:w-8"
            :class="path === 'help' ? 'mobile-help-desktop-icon' : ''" />
          <Icon
            v-if="path === 'help'"
            icon="ph:book-open-text"
            class="mobile-shortcut-icon mobile-help-shortcut-icon h-7 w-7 min-[821px]:hidden"
            aria-hidden="true" />
          <div>
            <h2
              class="text-caption font-medium min-[390px]:text-body-sm min-[821px]:text-title-sm min-[821px]:font-semibold"
            >
              {{ label }}
            </h2>
            <p class="hidden text-body-sm text-ink-caption min-[821px]:block">{{ caption }}</p>
          </div>
          <Icon icon="ph:caret-right" class="ml-auto hidden text-ink-caption lg:block"
        /></RouterLink>
        <RouterLink
          :to="{ name: 'user-home', query: { assistant: 'open' } }"
          class="mobile-shortcut mobile-ai-shortcut flex flex-col items-center gap-2 min-[821px]:hidden"
        >
          <Icon icon="ph:sparkle-fill" class="mobile-shortcut-icon h-7 w-7" aria-hidden="true" />
          <span class="text-caption font-medium min-[390px]:text-body-sm">维修助手</span>
        </RouterLink>
      </div>
    </template>
    <div :class="home ? 'grid gap-4 min-[821px]:grid-cols-[1.65fr_1fr]' : ''">
      <section v-if="home" class="mobile-home-recent rounded-xl border border-line bg-surface p-4 md:p-6">
        <div class="flex items-center justify-between">
          <h2 class="text-title font-semibold">最近报修</h2>
          <RouterLink v-if="home" to="/user/orders" class="flex items-center gap-1 text-body-sm text-ink-caption"
            >查看全部<Icon icon="ph:caret-right"
          /></RouterLink>
        </div>
        <div class="mt-4" v-if="recent?.length"><OrderRow v-for="row in recent" :key="row.id" :row="row" home /></div>
        <AdminEmptyState v-else-if="failed" error icon="ph:cloud-slash" title="最近报修加载失败">
          <el-button round @click="loadRecent">重试</el-button>
        </AdminEmptyState>
        <AppSkeleton v-else-if="!recent" variant="list" class="mt-4" :rows="2" label="正在加载近期工单…" />
        <div v-else class="grid justify-items-center gap-3 py-9 text-body text-ink-secondary">
          <Icon icon="ph:clipboard-text" class="h-10 w-10 text-ink-caption" />
          <p>{{ profile.supported ? '暂无当前工单' : '还没有报修记录' }}</p>
          <RouterLink class="text-primary" to="/user/report">去报修</RouterLink>
        </div>
      </section>
      <section v-if="home" class="mobile-home-faq rounded-xl border border-line bg-surface p-4 md:p-6">
        <div class="mb-3 flex items-center justify-between">
          <h2 class="text-title font-semibold">常见问题</h2>
          <RouterLink to="/user/help" class="flex items-center gap-1 text-body-sm text-ink-caption"
            >更多<Icon icon="ph:caret-right"
          /></RouterLink>
        </div>
        <AdminEmptyState v-if="questionsFailed" error icon="ph:cloud-slash" title="常见问题暂时无法加载">
          <button type="button" class="text-link" @click="loadQuestions">重试</button>
          <RouterLink class="text-link" to="/user/help">去帮助中心</RouterLink>
        </AdminEmptyState>
        <AppSkeleton v-else-if="!questions" variant="list" :rows="3" label="正在加载常见问题…" />
        <ul v-else-if="questions.length" class="divide-y divide-line">
          <li v-for="item in questions" :key="item.id">
            <RouterLink
              :to="{ name: 'user-help', params: { id: item.id } }"
              class="flex min-h-touch items-center gap-2 py-2 text-body hover:text-primary focus-visible:shadow-focus"
            >
              <Icon icon="ph:question" class="h-5 w-5 shrink-0 text-ink-caption" aria-hidden="true" />
              <span class="min-w-0 flex-1 break-words">{{ item.question }}</span>
              <Icon icon="ph:caret-right" class="shrink-0 text-ink-caption" aria-hidden="true" />
            </RouterLink>
          </li>
        </ul>
        <AdminEmptyState v-else icon="ph:book-open-text" title="暂无已发布的问题">
          <RouterLink class="text-link" to="/user/help">去帮助中心</RouterLink>
        </AdminEmptyState>
      </section>
      <section v-else-if="!home" class="rounded-xl border border-line bg-surface p-6">
        <template
          ><h1 class="text-display font-semibold">{{ service?.[1] }}</h1>
          <p class="my-5">此服务暂未开放。</p>
          <RouterLink class="text-primary" to="/user/report">我要报修</RouterLink></template
        >
      </section>
    </div>
  </main>
</template>
<style scoped>
.campus {
  color: var(--bx-text-campus);
  background-color: var(--bx-color-campus);
  background-position:
    center,
    right 52%;
  background-size:
    100% 100%,
    78% auto;
  background-repeat: no-repeat;
  background-image:
    linear-gradient(90deg, var(--bx-color-campus) 24%, transparent 64%), url('@/assets/campus-day.webp');
}
@media (max-width: 820px) {
  .campus {
    background-image:
      linear-gradient(90deg, var(--bx-color-campus) 40%, transparent 73%), url('@/assets/campus-day.webp');
    background-size:
      100% 100%,
      62% auto;
  }
}
</style>
