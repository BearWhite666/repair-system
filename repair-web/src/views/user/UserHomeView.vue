<script setup lang="ts">
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import OrderRow from './OrderRow.vue'
import { orders, type Order } from '@/api/progress'
const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const home = computed(() => route.name === 'user-home')
const recent = ref<Order[]>()
const failed = ref(false)
async function loadRecent() {
  failed.value = false
  try {
    recent.value = (await orders({ size: 3 })).result.items
  } catch {
    failed.value = true
  }
}
if (home.value) void loadRecent()
const shortcuts = [
  ['orders', '我的工单', '查看维修进度', 'ph:clipboard-text'],
  ['ai', 'AI 故障诊断', '智能分析故障', 'ph:pulse'],
  ['help', '自助排查', '查找解决方法', 'ph:toolbox'],
  ['messages', '消息中心', '查看最新通知', 'ph:bell'],
]
const questions = [
  ['宿舍突然断电怎么办？', '记录停电范围、楼栋、房间和发生时间，联系宿管或提交报修。'],
  ['如何保留报修凭证？', '提交成功后，在回执中复制工单号或截图保存。'],
  ['空调不制冷怎么描述？', '请注明所在房间、设定温度、运行模式和显示屏故障码。'],
  ['现场照片或视频有哪些限制？', '可上传 JPG、PNG、WebP 或 MP4，最多 3 个，每个不超过 5 MiB。'],
]
const hour = new Date().getHours()
const greeting = hour < 6 || hour >= 18 ? '晚上好' : hour < 12 ? '上午好' : '下午好'
const service = computed(() => shortcuts.find(([path]) => route.name === 'user-' + path))
async function logout() {
  try {
    await auth.logout()
  } finally {
    await router.replace('/login')
  }
}
</script>
<template>
  <main class="mx-auto w-[92%] max-w-[1080px] py-4 min-[821px]:py-6">
    <p v-if="route.query.denied" role="alert" class="mb-3 text-danger-fg">无权访问该工作区，已返回服务首页。</p>
    <template v-if="home">
      <div class="campus rounded-table px-5 py-6 min-[821px]:px-11 min-[821px]:py-10">
        <h1 class="max-w-[65%] break-words text-display font-bold min-[821px]:text-metric-lg">
          {{ greeting }}，{{ auth.user?.displayName }}
        </h1>
        <p class="mt-1.5 mb-4 max-w-36 text-body-sm min-[821px]:mb-6 min-[821px]:max-w-none min-[821px]:text-title-sm">
          校园里的小问题，我们一起解决。
        </p>
        <RouterLink
          class="inline-flex h-11 items-center gap-2 rounded-pill bg-primary px-6 font-semibold text-primary-on hover:brightness-95"
          to="/user/report"
          ><Icon icon="ph:plus" class="h-5 w-5" />我要报修</RouterLink
        >
      </div>
      <div
        class="my-4 grid grid-cols-4 rounded-xl border border-line bg-surface py-4 min-[821px]:my-6 min-[821px]:divide-x min-[821px]:divide-line min-[821px]:py-5"
      >
        <RouterLink
          v-for="[path, label, caption, icon] in shortcuts"
          :key="path"
          :to="'/user/' + path"
          class="flex flex-col items-center gap-2 hover:text-primary min-[821px]:flex-row min-[821px]:px-4 lg:gap-4 lg:px-6"
          ><Icon :icon="icon" class="h-7 w-7 lg:h-8 lg:w-8" />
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
      </div>
    </template>
    <div :class="home ? 'grid gap-4 min-[821px]:grid-cols-[1.65fr_1fr]' : ''">
      <section v-if="home" class="rounded-xl border border-line bg-surface p-4 md:p-6">
        <div class="flex items-center justify-between">
          <h2 class="text-title font-semibold">最近报修</h2>
          <RouterLink v-if="home" to="/user/orders" class="flex items-center gap-1 text-body-sm text-ink-caption"
            >查看全部<Icon icon="ph:caret-right"
          /></RouterLink>
        </div>
        <div class="mt-4" v-if="recent?.length"><OrderRow v-for="row in recent" :key="row.id" :row="row" /></div>
        <button v-else-if="failed" class="py-6 text-link" @click="loadRecent">最近报修加载失败，点击重试</button>
        <el-skeleton v-else-if="!recent" class="mt-4" :rows="2" animated />
        <div v-else class="grid justify-items-center gap-3 py-9 text-body text-ink-secondary">
          <Icon icon="ph:clipboard-text" class="h-10 w-10 text-ink-caption" />
          <p>还没有报修记录</p>
          <RouterLink class="text-primary" to="/user/report">去报修</RouterLink>
        </div>
      </section>
      <section v-if="home || route.name === 'user-help'" class="rounded-xl border border-line bg-surface p-4 md:p-6">
        <div class="mb-3 flex items-center justify-between">
          <h2 class="text-title font-semibold">{{ home ? '常见问题' : '帮助中心' }}</h2>
          <RouterLink v-if="home" to="/user/help" class="flex items-center gap-1 text-body-sm text-ink-caption"
            >更多<Icon icon="ph:caret-right"
          /></RouterLink>
        </div>
        <el-collapse accordion
          ><el-collapse-item v-for="[q, a] in questions" :key="q" :name="q"
            ><template #title
              ><span class="flex items-center"
                ><Icon icon="ph:question" class="mr-2 h-5 w-5 text-ink-caption" />{{ q }}</span
              ></template
            >{{ a }}</el-collapse-item
          ></el-collapse
        >
        <RouterLink v-if="!home" class="mt-5 inline-block text-primary" to="/user/report"
          >仍需帮助？提交报修</RouterLink
        >
      </section>
      <section v-else-if="!home" class="rounded-xl border border-line bg-surface p-6">
        <template v-if="route.name === 'user-me'"
          ><h1 class="text-display font-semibold">{{ auth.user?.displayName }}</h1>
          <RouterLink class="my-6 block text-primary" to="/user/help">帮助中心</RouterLink
          ><el-button @click="logout">退出登录</el-button></template
        >
        <template v-else
          ><h1 class="text-display font-semibold">{{ service?.[1] }}</h1>
          <p class="my-5">
            此服务暂未开放。{{ route.name === 'user-ai' ? '可在报修页填写故障描述，使用智能预填。' : '' }}
          </p>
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
