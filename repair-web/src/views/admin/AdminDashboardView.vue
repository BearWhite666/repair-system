<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import AdminPage from '@/components/AdminPage.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import {
  dashboardOptions,
  dashboardOverview,
  dashboardPerformance,
  downloadDashboard,
  type DashboardQuery,
  type DashboardOptions,
  type Overview,
  type PerformancePage,
} from '@/api/dashboard'

const auth = useAuthStore()
const canAssess = computed(() => auth.user?.permissions?.includes('ASSESSMENT_VIEW') === true)
function campusDate(d: Date) {
  return new Intl.DateTimeFormat('sv-SE', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(d)
}
const now = new Date()
const dates = ref<[string, string]>([campusDate(new Date(now.getTime() - 29 * 86400000)), campusDate(now)])
const categoryId = ref(''),
  buildingCode = ref(''),
  workerId = ref('')
const query = computed<DashboardQuery>(() => ({
  from: dates.value[0],
  to: dates.value[1],
  ...(categoryId.value && { categoryId: categoryId.value }),
  ...(buildingCode.value && { buildingCode: buildingCode.value }),
  ...(workerId.value && { workerId: workerId.value }),
}))
const tab = ref<'overview' | 'performance'>('overview')
const options = ref<DashboardOptions>({ categories: [], buildings: [], workers: [] }),
  optionError = ref(''),
  retryOptions = ref(0)
const data = ref<Overview | null>(null),
  pending = ref(false),
  error = ref(''),
  retry = ref(0)
const perf = ref<PerformancePage | null>(null),
  perfPending = ref(false),
  perfError = ref(''),
  page = ref(1),
  retryPerf = ref(0)
const mounted = ref(false)
onMounted(() => {
  mounted.value = true
})
watch(
  [mounted, retryOptions],
  async ([ready], _, close) => {
    if (!ready) return
    const ctrl = new AbortController()
    close(() => ctrl.abort())
    optionError.value = ''
    try {
      const v = await dashboardOptions(ctrl.signal)
      if (!ctrl.signal.aborted) options.value = v
    } catch {
      if (!ctrl.signal.aborted) optionError.value = '筛选选项加载失败'
    }
  },
  { immediate: true },
)
watch(
  [mounted, query, retry],
  async ([ready, q], _, close) => {
    if (!ready) return
    const ctrl = new AbortController()
    close(() => ctrl.abort())
    data.value = null
    error.value = ''
    pending.value = true
    try {
      const v = await dashboardOverview(q, ctrl.signal)
      if (!ctrl.signal.aborted) data.value = v
    } catch (e) {
      if (!ctrl.signal.aborted) error.value = e instanceof Error ? e.message : '看板加载失败'
    } finally {
      if (!ctrl.signal.aborted) pending.value = false
    }
  },
  { immediate: true },
)
watch(
  query,
  () => {
    page.value = 1
    downloadCtrl?.abort()
    downloading.value = false
    exportError.value = ''
  },
  { flush: 'sync' },
)
watch(
  [mounted, tab, query, page, retryPerf, canAssess],
  async ([ready, mode, q, p, , allowed], _, close) => {
    perf.value = null
    perfError.value = ''
    perfPending.value = false
    if (!ready || mode !== 'performance' || !allowed) return
    const ctrl = new AbortController()
    close(() => ctrl.abort())
    perfPending.value = true
    try {
      const v = await dashboardPerformance(q, p, ctrl.signal)
      if (!ctrl.signal.aborted) perf.value = v
    } catch (e) {
      if (!ctrl.signal.aborted)
        perfError.value =
          (e as { status?: number }).status === 404
            ? '维修工考核尚未接入'
            : e instanceof Error
              ? e.message
              : '绩效暂时不可用'
    } finally {
      if (!ctrl.signal.aborted) perfPending.value = false
    }
  },
  { immediate: true },
)
const cards = computed(() => {
  const v = data.value
  if (!v) return []
  return [
    ['工单总数', v.total, '张'],
    ['待派单', v.pending, '张'],
    ['处理中', v.processing, '张'],
    ['待确认', v.confirming, '张'],
    ['今日完成', v.completedToday, '张'],
    ['超时工单', v.overdue, '张'],
    ['平均处理时长', v.avgProcessingHours, '小时'],
    ['平均满意度', v.satisfaction, '星'],
  ] as const
})
const groups = computed(() =>
  data.value
    ? [
        { title: '故障分类分布', items: data.value.categories, max: Math.max(1, data.value.total), suffix: '' },
        {
          title: '满意度分布',
          items: data.value.ratings,
          max: Math.max(
            1,
            data.value.ratings.reduce((a, b) => a + b.count, 0),
          ),
          suffix: ' 星',
        },
      ]
    : [],
)
const maxTrend = computed(() => Math.max(1, ...(data.value?.trend.map((x) => x.count) ?? [])))
let downloadCtrl: AbortController | undefined
const downloading = ref(false),
  exportError = ref('')
async function exportTickets(format: 'csv' | 'xlsx') {
  if (downloading.value) return
  const ctrl = new AbortController()
  downloadCtrl = ctrl
  const q = query.value
  downloading.value = true
  exportError.value = ''
  try {
    const blob = await downloadDashboard(q, format, ctrl.signal)
    if (ctrl.signal.aborted) return
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = '工单_' + q.from + '_' + q.to + '.' + format
    document.body.appendChild(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e) {
    if (!ctrl.signal.aborted) exportError.value = e instanceof Error ? e.message : '导出失败'
  } finally {
    if (downloadCtrl === ctrl) downloading.value = false
  }
}
onBeforeUnmount(() => downloadCtrl?.abort())
</script>

<template>
  <AdminPage title="工作台">
    <template #actions>
      <el-dropdown trigger="click" @command="exportTickets">
        <el-button type="primary" :loading="downloading" :disabled="pending || !data">导出工单</el-button>
        <template #dropdown
          ><el-dropdown-menu
            ><el-dropdown-item command="xlsx">Excel 工作簿</el-dropdown-item
            ><el-dropdown-item command="csv">CSV 文件</el-dropdown-item></el-dropdown-menu
          ></template
        >
      </el-dropdown>
    </template>
    <div class="mb-4 flex flex-wrap items-center gap-3">
      <el-date-picker
        v-model="dates"
        type="daterange"
        value-format="YYYY-MM-DD"
        :clearable="false"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        aria-label="工单创建日期范围"
      />
      <DirectorySelect
        v-model="categoryId"
        label="故障分类"
        :options="[{ value: '', label: '全部分类' }, ...options.categories]"
        search-placeholder="搜索分类"
      />
      <DirectorySelect
        v-model="buildingCode"
        label="楼栋"
        :options="[{ value: '', label: '全部楼栋' }, ...options.buildings]"
        search-placeholder="搜索楼栋"
      />
      <DirectorySelect
        v-model="workerId"
        label="维修工"
        :options="[{ value: '', label: '全部维修工' }, ...options.workers]"
        search-placeholder="搜索维修工"
      />
    </div>
    <p v-if="optionError" role="alert" class="mb-3 text-warning-fg">
      {{ optionError }} <el-button text @click="retryOptions++">重试</el-button>
    </p>
    <p v-if="exportError" role="alert" class="mb-3 text-danger-fg">{{ exportError }}</p>
    <div class="mb-4 inline-flex gap-1 rounded-group bg-soft p-1" aria-label="工作台视图">
      <button
        type="button"
        :aria-pressed="tab === 'overview'"
        class="rounded-control px-4 py-2"
        :class="tab === 'overview' && 'bg-surface font-semibold'"
        @click="tab = 'overview'"
      >
        运行概览
      </button>
      <button
        type="button"
        :aria-pressed="tab === 'performance'"
        class="rounded-control px-4 py-2"
        :class="tab === 'performance' && 'bg-surface font-semibold'"
        @click="tab = 'performance'"
      >
        维修工绩效
      </button>
    </div>
    <template v-if="tab === 'overview'">
      <AdminEmptyState v-if="pending" icon="ph:clock" title="正在加载看板" />
      <AdminEmptyState v-else-if="error" icon="ph:warning-circle" :title="error"
        ><el-button @click="retry++">重试</el-button></AdminEmptyState
      >
      <template v-else-if="data">
        <dl class="mb-6 grid grid-cols-2 gap-kpi-gap lg:grid-cols-4">
          <div
            v-for="([label, value, unit], i) in cards"
            :key="label"
            class="rounded-group border border-line-divider bg-surface p-card"
          >
            <dt class="text-body text-ink-secondary">{{ label }}</dt>
            <dd class="mt-2 text-metric font-bold tabular-nums" :class="i === 0 && 'text-link'">
              {{ value ?? '—' }}
              <span v-if="value !== null" class="text-body font-normal text-ink-caption">{{ unit }}</span>
            </dd>
          </div>
        </dl>
        <AdminEmptyState v-if="!data.total" icon="ph:clipboard-text" title="当前条件下暂无工单" />
        <div v-else class="grid gap-card-gap lg:grid-cols-2">
          <section class="rounded-group border border-line-divider bg-surface p-card lg:col-span-2">
            <h2 class="mb-4 text-title font-semibold">新增工单趋势</h2>
            <div role="list" aria-label="每日新增工单" class="flex items-end gap-1 overflow-x-auto">
              <div
                v-for="point in data.trend"
                :key="point.label"
                role="listitem"
                :title="point.label + '：' + point.count + ' 张'"
                :aria-label="point.label + '：' + point.count + ' 张'"
                class="flex min-w-6 flex-1 flex-col items-center justify-end gap-1"
              >
                <span class="text-body tabular-nums">{{ point.count }}</span>
                <svg
                  class="h-20 w-full text-primary"
                  viewBox="0 0 10 100"
                  preserveAspectRatio="none"
                  aria-hidden="true"
                >
                  <rect
                    x="0"
                    width="10"
                    :y="100 - (100 * point.count) / maxTrend"
                    :height="(100 * point.count) / maxTrend"
                    fill="currentColor"
                  />
                </svg>
                <span class="text-caption text-ink-caption">{{ point.label.slice(8) }}</span>
              </div>
            </div>
            <p class="mt-3 text-body text-ink-secondary">
              {{ data.trend[0]?.label }} 至 {{ data.trend.at(-1)?.label }}
            </p>
          </section>
          <section
            v-for="group in groups"
            :key="group.title"
            class="rounded-group border border-line-divider bg-surface p-card"
          >
            <h2 class="mb-4 text-title font-semibold">{{ group.title }}</h2>
            <AdminEmptyState v-if="!group.items.some((x) => x.count)" icon="ph:clipboard-text" title="暂无评价" />
            <ul v-else class="space-y-3">
              <li v-for="item in group.items" :key="item.label" class="grid gap-1">
                <div class="flex justify-between gap-3 text-body">
                  <span>{{ item.label }}{{ group.suffix }}</span
                  ><strong>{{ item.count }}</strong>
                </div>
                <svg
                  class="h-2 w-full rounded-pill bg-soft text-primary"
                  viewBox="0 0 100 1"
                  preserveAspectRatio="none"
                  aria-hidden="true"
                >
                  <rect x="0" y="0" height="1" :width="(100 * item.count) / group.max" fill="currentColor" />
                </svg>
              </li>
            </ul>
          </section>
        </div>
      </template>
    </template>
    <section v-else class="rounded-table border border-line-divider bg-surface p-card">
      <h2 class="mb-4 text-title font-semibold">维修工绩效</h2>
      <AdminEmptyState v-if="!canAssess" icon="ph:shield" title="没有查看维修工考核的权限" />
      <AdminEmptyState v-else-if="perfPending" icon="ph:clock" title="正在加载绩效" />
      <AdminEmptyState v-else-if="perfError" icon="ph:warning-circle" :title="perfError"
        ><el-button @click="retryPerf++">重试</el-button></AdminEmptyState
      >
      <AdminEmptyState v-else-if="!perf?.items.length" icon="ph:users" title="当前条件下暂无绩效记录" />
      <template v-else>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-body">
            <caption class="sr-only">
              按考核事件统计的绩效
            </caption>
            <thead class="bg-table-head">
              <tr>
                <th
                  v-for="t in ['维修工', '派单', '完工', '满意度', '评价数', 'SLA 样本', '考核分']"
                  :key="t"
                  scope="col"
                  class="px-cell-x py-cell-y"
                >
                  {{ t }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in perf.items" :key="r.workerId" class="border-t border-line-divider">
                <th scope="row" class="px-cell-x py-cell-y">{{ r.workerName }}</th>
                <td
                  v-for="(v, i) in [
                    r.assignedCount,
                    r.completedCount,
                    r.satisfaction,
                    r.reviewCount,
                    r.slaSampleCount,
                    r.score,
                  ]"
                  :key="i"
                  class="px-cell-x py-cell-y"
                >
                  {{ v ?? '—' }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <el-pagination
          v-if="perf.total > 10"
          v-model:current-page="page"
          :page-size="10"
          :total="perf.total"
          layout="prev,pager,next"
          class="mt-4"
        />
      </template>
    </section>
  </AdminPage>
</template>
