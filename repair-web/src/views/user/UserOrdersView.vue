<script setup lang="ts">
import { computed, ref, watch, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import {
  orders,
  orderDetails,
  tagType,
  labels,
  dateRange,
  titleOf,
  formatTime,
  type Page,
  type Detail,
  type Event,
} from '@/api/progress'
import { priorities } from '@/api/report'
import OrderRow from './OrderRow.vue'

const route = useRoute(),
  router = useRouter()
const media = window.matchMedia('(min-width:901px)')
const wide = ref(media.matches)
function resize() {
  wide.value = media.matches
}
media.addEventListener('change', resize)
onUnmounted(() => media.removeEventListener('change', resize))
const tabs = ['', 'PENDING', 'PROCESSING', 'PENDING_CONFIRM', 'COMPLETED']
const status = computed(() => String(route.query.status || ''))
const category = computed(() => String(route.query.categoryId || ''))
const date = computed(() => String(route.query.date || ''))
const page = computed(() => Number(route.query.page || 1))
const filtered = computed(() => !!(status.value || category.value || date.value || page.value !== 1))
const data = ref<Page>()
const failed = ref(false)
const retry = ref(0)
function change(key: string, value?: string) {
  const query = { ...route.query, page: undefined, [key]: value || undefined }
  void router.replace({ path: '/user/orders', query })
  window.scrollTo(0, 0)
}
watch(
  [status, category, date, page, retry],
  async (_, __, cleanup) => {
    let current = true
    cleanup(() => {
      current = false
    })
    data.value = undefined
    failed.value = false
    try {
      const result = await orders({
        page: page.value,
        status: status.value || undefined,
        categoryId: category.value || undefined,
        ...dateRange(date.value),
      })
      if (current) data.value = result
    } catch {
      if (current) failed.value = true
    }
  },
  { immediate: true },
)
const id = computed(() => String(route.params.id || (wide.value ? data.value?.result.items[0]?.id : '') || ''))
const detail = ref<Detail>()
const events = ref<Event[]>([])
const error = ref('')
const reload = ref(0)
const panel = ref<HTMLElement>()
let scroll = 0
watch(
  [id, reload],
  async ([key], [previous], cleanup) => {
    let current = true
    cleanup(() => {
      current = false
    })
    detail.value = undefined
    events.value = []
    error.value = ''
    if (!key) {
      if (!wide.value) {
        await nextTick()
        if (current) window.scrollTo(0, scroll)
      }
      return
    }
    if (route.params.id) {
      if (!wide.value && !previous) {
        scroll = window.scrollY
        window.scrollTo(0, 0)
      }
      await nextTick()
      if (!current) return
      panel.value?.focus({ preventScroll: true })
    }
    try {
      if (!/^[1-9]\d*$/.test(key)) throw new Error('工单编号无效')
      const [row, history] = await orderDetails(key)
      if (current) {
        detail.value = row
        events.value = history
      }
    } catch (e) {
      if (current) error.value = e instanceof Error ? e.message : '工单加载失败'
    }
  },
  { immediate: true },
)
const actions: Record<string, string> = {
  CREATE: '提交报修',
  START: '开始维修',
  ASSIGN: '已派单',
  DISPATCH: '已派单',
  REASSIGN: '重新派单',
  ACCEPT: '已接单',
  REWORK: '申请返工',
  CONFIRM: '确认完成',
}
const currentStatuses: Record<string, { title: string; description: string; icon: string }> = {
  PENDING: { title: '等待分配维修工', description: '报修已收到，分配后会在这里更新。', icon: 'ph:clock' },
  NEEDS_DISPATCH: { title: '等待分配维修工', description: '报修已收到，分配后会在这里更新。', icon: 'ph:clock' },
  PENDING_APPROVAL: { title: '等待审核', description: '审核结果会在这里更新。', icon: 'ph:clock' },
  ASSIGNED: { title: '已分配维修工', description: '等待维修工开始处理。', icon: 'ph:wrench' },
  PROCESSING: { title: '维修中', description: '维修记录会在这里更新。', icon: 'ph:wrench' },
  IN_PROGRESS: { title: '维修中', description: '维修记录会在这里更新。', icon: 'ph:wrench' },
  PENDING_CONFIRM: { title: '等待确认', description: '维修结果等待确认。', icon: 'ph:clock' },
  COMPLETED: { title: '维修已完成', description: '这张工单已结束。', icon: 'ph:check-circle' },
  REJECTED: { title: '工单已驳回', description: '如有说明，可在处理记录中查看。', icon: 'ph:info' },
  CANCELLED: { title: '工单已取消', description: '这张工单已结束。', icon: 'ph:info' },
}
const currentProgress = computed(() => {
  const row = detail.value
  if (row && row.status === 'PENDING' && row.assigneeName) {
    return { title: labels.PENDING, description: '', icon: 'ph:clock' }
  }
  return (
    (row && Object.hasOwn(currentStatuses, row.status) && currentStatuses[row.status]) || {
      title: '状态待更新',
      description: '可先查看下方处理记录。',
      icon: 'ph:info',
    }
  )
})
function eventTitle(event: Event) {
  if (Object.hasOwn(actions, event.action)) return actions[event.action]
  return Object.hasOwn(labels, event.toStatus) ? labels[event.toStatus] : '工单状态更新'
}
const recentEvents = computed(() =>
  [...events.value].reverse().sort((a, b) => (Date.parse(b.createdAt) || 0) - (Date.parse(a.createdAt) || 0)),
)
</script>
<template>
  <main class="mx-auto w-[92%] max-w-[1080px] py-5 md:py-7">
    <div v-if="wide || !id" class="mb-5 flex items-center justify-between">
      <h1 class="text-title font-semibold md:text-display">我的工单</h1>
      <RouterLink
        to="/user/report"
        class="flex items-center gap-1 rounded-full bg-primary px-4 py-2 text-body-sm text-primary-on hover:bg-primary-hover"
        ><Icon icon="ph:plus" />我要报修</RouterLink
      >
    </div>
    <RouterLink
      v-else
      class="mb-4 flex items-center gap-1 text-link"
      :to="{ path: '/user/orders', query: route.query }"
      replace
      ><Icon class="rotate-180" icon="ph:caret-right" />返回我的工单</RouterLink
    >
    <div class="order-workspace grid items-start gap-5" :class="wide && (id || !data) ? 'grid-cols-2' : 'grid-cols-1'">
      <section
        v-show="wide || !id"
        class="min-w-0 overflow-hidden rounded-xl border border-line bg-surface shadow-card"
      >
        <div class="px-3 pt-3 md:px-5 md:pt-4">
          <div class="order-status-tabs" role="group" aria-label="工单状态筛选">
            <button
              v-for="tab in tabs"
              :key="tab"
              type="button"
              :aria-pressed="status === tab"
              @click="change('status', tab)"
            >
              {{ labels[tab] || '全部' }}
            </button>
          </div>
        </div>
        <div class="flex items-center gap-2 px-3 py-3 md:px-5">
          <div class="flex min-w-0 flex-1 items-center">
            <el-select
              aria-label="故障分类"
              placeholder="全部分类"
              clearable
              :model-value="category || undefined"
              @change="change('categoryId', $event)"
              ><el-option v-for="cat in data?.categories" :key="cat.id" :value="cat.id" :label="cat.name"
            /></el-select>
          </div>
          <div class="flex min-w-0 flex-1 items-center">
            <el-config-provider :locale="zhCn">
              <el-date-picker
                style="width: 100%"
                type="date"
                aria-label="报修日期"
                placeholder="不限时间"
                value-format="YYYY-MM-DD"
                popper-class="order-date-popper"
                :model-value="date"
                @update:model-value="change('date', typeof $event === 'string' ? $event : undefined)"
              />
            </el-config-provider>
          </div>
          <span v-if="data" class="text-caption text-ink-caption max-[480px]:hidden"
            >共 {{ data.result.total }} 条</span
          >
        </div>
        <div v-if="failed" role="alert" class="p-8 text-center">
          工单加载失败 <button class="text-link" @click="retry++">重试</button
          ><RouterLink v-if="filtered" class="ml-3 text-link" to="/user/orders">清空筛选</RouterLink>
        </div>
        <el-skeleton v-else-if="!data" class="p-6" animated :rows="6" />
        <template v-else-if="data.result.items.length">
          <OrderRow
            v-for="row in data.result.items"
            :key="row.id"
            :row="row"
            keep-filters
            :selected="wide && row.id === id"
          />
          <div class="flex items-center justify-center gap-4 border-t border-line py-4 text-body-sm text-ink-caption">
            <template v-if="data.result.total > 10">
              <el-button :disabled="page === 1" @click="change('page', String(page - 1))">上一页</el-button>
              {{ page }} / {{ Math.ceil(data.result.total / 10) }}
              <el-button :disabled="page * 10 >= data.result.total" @click="change('page', String(page + 1))"
                >下一页</el-button
              > </template
            ><span v-else>已显示全部工单</span>
          </div>
        </template>
        <div v-else class="grid justify-items-center gap-3 border-t border-line py-12 text-ink-secondary">
          <Icon icon="ph:clipboard-text" class="h-9 w-9" />
          <p>{{ filtered ? '没有符合条件的工单' : '还没有报修记录' }}</p>
          <RouterLink class="text-link" :to="filtered ? '/user/orders' : '/user/report'">{{
            filtered ? '清空筛选' : '去报修'
          }}</RouterLink>
        </div>
      </section>
      <section
        v-if="id"
        ref="panel"
        tabindex="-1"
        aria-label="工单详情"
        class="min-w-0 break-words rounded-xl border border-line bg-surface p-4 shadow-card outline-none md:p-6"
      >
        <div v-if="error" role="alert" class="py-6 text-center">
          {{ error }} <button class="text-link" @click="reload++">重试</button>
          <RouterLink
            v-if="wide && route.params.id"
            class="ml-3 text-link"
            :to="{ path: '/user/orders', query: route.query }"
            >返回列表</RouterLink
          >
        </div>
        <el-skeleton v-else-if="!detail" animated :rows="8" />
        <template v-else>
          <div class="flex items-start justify-between gap-3">
            <h2 class="min-w-0 text-title font-semibold">{{ titleOf(detail) }}</h2>
            <el-tag disable-transitions round :type="tagType(detail.status)">{{
              labels[detail.status] || detail.status
            }}</el-tag>
          </div>
          <p class="mt-2 text-caption text-ink-caption">工单号 {{ detail.ticketNo }}</p>
          <dl class="mt-4 grid grid-cols-[auto_minmax(0,1fr)] gap-x-5 gap-y-3 text-body-sm">
            <dt class="text-ink-caption">报修位置</dt>
            <dd>{{ detail.building }} · {{ detail.room }}</dd>
            <dt class="text-ink-caption">故障分类</dt>
            <dd>{{ detail.categoryName }}</dd>
            <dt class="text-ink-caption">优先级</dt>
            <dd>{{ priorities[detail.priority] }}</dd>
            <dt class="text-ink-caption">故障描述</dt>
            <dd class="whitespace-pre-wrap">{{ detail.description }}</dd>
          </dl>
          <section class="mt-6 border-t border-line pt-5" aria-labelledby="repair-progress-title">
            <h3 id="repair-progress-title" class="mb-3 font-semibold">维修进度</h3>
            <div class="progress-current flex items-start gap-3 rounded-control border border-line p-3">
              <span class="progress-symbol grid shrink-0 place-items-center rounded-control bg-surface text-link">
                <Icon :icon="currentProgress.icon" class="h-5 w-5" aria-hidden="true" />
              </span>
              <div class="min-w-0">
                <p class="text-caption text-ink-secondary">当前状态</p>
                <p class="font-semibold">{{ currentProgress.title }}</p>
                <p class="mt-1 text-body-sm text-ink-secondary">
                  {{ detail.assigneeName ? '维修工 · ' + detail.assigneeName : currentProgress.description }}
                </p>
              </div>
            </div>
            <h4 id="repair-history-title" class="mb-1 mt-4 text-body-sm font-semibold text-ink-secondary">处理记录</h4>
            <ol v-if="recentEvents.length" class="progress-history" aria-labelledby="repair-history-title">
              <li v-for="(event, i) in recentEvents" :key="i" class="progress-event">
                <span class="progress-dot" aria-hidden="true"></span>
                <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
                  <strong class="min-w-0 text-body-sm">{{ eventTitle(event) }}</strong>
                  <time
                    v-if="Number.isFinite(Date.parse(event.createdAt))"
                    :datetime="event.createdAt"
                    class="text-caption text-ink-caption"
                    >{{ formatTime(event.createdAt) }}</time
                  >
                </div>
                <p
                  v-if="event.actorName || event.remark"
                  class="mt-1 whitespace-pre-wrap text-body-sm text-ink-secondary"
                >
                  {{ [event.actorName, event.remark].filter(Boolean).join(' · ') }}
                </p>
              </li>
            </ol>
            <p v-else class="py-2 text-body-sm text-ink-caption">暂无处理记录</p>
          </section>
        </template>
      </section>
    </div>
  </main>
</template>

<style scoped>
.order-status-tabs {
  display: inline-grid;
  max-width: 100%;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: var(--bx-space-half);
  padding: var(--bx-space-segment-inset);
  border-radius: var(--bx-radius-group);
  background: var(--bx-color-surface-sunken);
}
@media (min-width: 901px) {
  .order-workspace {
    container-type: inline-size;
  }
  .order-status-tabs {
    display: grid;
    width: min(100%, calc((100cqi - var(--bx-space-5)) / 2 - 2 * var(--bx-space-5) - 2px));
  }
}
.order-status-tabs button {
  min-height: var(--bx-size-control);
  padding-inline: var(--bx-space-3);
  border-radius: var(--bx-radius-picker-option);
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-13);
  white-space: nowrap;
}
.order-status-tabs button:hover {
  color: var(--bx-color-link);
}
.order-status-tabs button[aria-pressed='true'] {
  background: var(--bx-color-surface);
  color: var(--bx-color-link);
  box-shadow: var(--bx-shadow-sm);
  font-weight: var(--bx-font-semibold);
}
.order-status-tabs button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
@media (max-width: 767px) {
  .order-status-tabs {
    display: grid;
    width: 100%;
  }
  .order-status-tabs button {
    min-height: var(--bx-size-touch);
    padding-inline: var(--bx-space-1);
    font-size: var(--bx-text-12);
  }
}

.progress-current {
  background: var(--bx-color-primary-subtle);
}
.progress-symbol {
  width: var(--bx-size-tool);
  height: var(--bx-size-tool);
}
.progress-event {
  position: relative;
  min-width: 0;
  padding-block: var(--bx-space-2);
  padding-inline-start: var(--bx-space-5);
  overflow-wrap: anywhere;
}
.progress-dot {
  position: absolute;
  inset-inline-start: 0;
  top: var(--bx-space-3);
  width: var(--bx-space-2);
  height: var(--bx-space-2);
  border-radius: var(--bx-radius-round);
  background: var(--bx-color-status-off);
}
.progress-event:not(:last-child)::before {
  position: absolute;
  content: '';
  inset-inline-start: var(--bx-space-1);
  top: var(--bx-space-4);
  bottom: calc(-1 * var(--bx-space-4));
  border-inline-start: 1px solid var(--bx-border-divider);
}
.progress-event:first-child .progress-dot {
  background: var(--bx-color-primary);
}
@media (max-width: 359px) {
  :global(.order-date-popper .el-date-picker) {
    width: calc(100vw - var(--bx-space-4));
  }
  :global(.order-date-popper .el-picker-panel__content) {
    width: auto;
    margin-inline: var(--bx-space-3);
  }
}
</style>
