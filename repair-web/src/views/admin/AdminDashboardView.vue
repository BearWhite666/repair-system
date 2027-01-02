<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import paperPlane from '@iconify-icons/ph/paper-plane-tilt'
import starFill from '@iconify-icons/ph/star-fill'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { computed, inject, onBeforeUnmount, onMounted, ref, watch } from 'vue'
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
const router = useRouter()
const canOpen = inject('adminTicketDirectoryReady', ref(false))
const saved = window.history.state?.dashboard as DashboardQuery | undefined
if (saved) {
  dates.value = [saved.from, saved.to]
  categoryId.value = saved.categoryId ?? ''
  buildingCode.value = saved.buildingCode ?? ''
  workerId.value = saved.workerId ?? ''
}
function openTickets(filters: Record<string, string> = {}) {
  if (!canOpen.value) return
  window.history.replaceState({ ...window.history.state, dashboard: query.value }, '')
  void router.push({ name: 'admin-tickets', query: { ...query.value, ...filters } })
}
const statusForMetric: Record<string, string> = {
  pending: 'NEEDS_DISPATCH',
  processing: 'PROCESSING',
  confirming: 'PENDING_CONFIRM',
}
function openMetric(metric: string) {
  const status = statusForMetric[metric]
  openTickets(status ? { bucket: 'active', status } : {})
}
function categoryFor(label: string) {
  return options.value.categories.find((item) => item.label === label)?.value
}
function openCategory(label: string) {
  const categoryId = categoryFor(label)
  // 目录尚未读到真实分类时保留原名称，不能误跳转到全部工单。
  openTickets(categoryId ? { categoryId } : { categoryName: label })
}
function openDay(event?: MouseEvent) {
  if (event?.detail) inspectPoint(event)
  const day = selected.value?.label
  if (day) openTickets({ from: day, to: day })
}
const activeCategory = ref<string | null>(null)
const expanded = ref(false)
function togglePerformance() {
  expanded.value = !expanded.value
  page.value = 1
}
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
    active.value = null
    activeCategory.value = null
    downloadCtrl?.abort()
    downloading.value = false
    exportError.value = ''
  },
  { flush: 'sync' },
)
watch(
  [mounted, query, page, retryPerf, canAssess],
  async ([ready, q, p, , allowed], _, close) => {
    perf.value = null
    perfError.value = ''
    perfPending.value = false
    if (!ready || !allowed) return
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
  return v
    ? ([
        ['工单总数', v.total, 'ph:clipboard-text', ''],
        ['待派单', v.pending, paperPlane, 'pending'],
        ['处理中', v.processing, 'ph:wrench', 'processing'],
        ['待确认', v.confirming, 'ph:check-circle', 'confirming'],
      ] as const)
    : []
})
const ratings = computed(() => [...(data.value?.ratings ?? [])].sort((a, b) => Number(b.label) - Number(a.label)))
const reviews = computed(() => ratings.value.reduce((sum, item) => sum + item.count, 0))
const colors = [
  'text-secondary',
  'text-chart-mint',
  'text-chart-lilac',
  'text-chart-sky',
  'text-chart-coral',
  'text-ink-caption',
]
const slices = computed(() => {
  let offset = 0
  return data.value?.categories.map((item, i) => {
    const size = (item.count * 100) / Math.max(1, data.value!.total)
    const slice = { ...item, size, offset, color: colors[i % colors.length] }
    offset += size
    return slice
  })
})
const scale = computed(() =>
  Math.max(1, ...(perf.value?.items.flatMap((r) => [r.assignedCount, r.completedCount]) ?? [])),
)
const active = ref<number | null>(null)
const ceiling = computed(() => 4 * Math.ceil(Math.max(1, ...(data.value?.trend.map((t) => t.count) ?? [])) / 4))
const points = computed(() =>
  (data.value?.trend ?? []).map((t, i, list) => ({
    ...t,
    x: list.length === 1 ? 50 : (i * 100) / (list.length - 1),
    y: 100 - (t.count * 100) / ceiling.value,
  })),
)
const line = computed(() => points.value.map((p) => p.x + ',' + p.y).join(' '))
const selected = computed(() => points.value[active.value ?? -1] ?? points.value.at(-1))
function inspectPoint(event: MouseEvent) {
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  active.value = Math.round(
    Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width)) * (points.value.length - 1),
  )
}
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
  <el-config-provider :locale="zhCn"
    ><AdminPage title="工作台">
      <template #actions>
        <el-dropdown trigger="click" @command="exportTickets">
          <el-button type="primary" :loading="downloading" :disabled="pending || !data"
            ><Icon icon="ph:download-simple" aria-hidden="true" />导出工单</el-button
          >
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
          class="!min-w-0 !max-w-full !bg-surface"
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
      <AppSkeleton v-if="pending" variant="dashboard" label="正在加载看板" />
      <AdminEmptyState v-else-if="error" icon="ph:warning-circle" :title="error"
        ><el-button @click="retry++">重试</el-button></AdminEmptyState
      >
      <template v-else-if="data">
        <dl class="mb-4 grid grid-cols-2 gap-kpi-gap lg:grid-cols-4">
          <div
            v-for="[label, value, icon, metric] in cards"
            :key="label"
            class="relative grid gap-1 rounded-group border border-line-divider bg-surface p-card"
            :class="
              canOpen &&
              'journal-card dashboard-card cursor-pointer transition-all duration-medium hover:border-primary-subtle focus-within:border-primary-subtle hover:shadow-popover focus-within:shadow-popover motion-reduce:transition-none'
            "
          >
            <dt class="flex items-center gap-2 text-body-sm text-ink-secondary">
              <Icon :icon="icon" class="hidden h-4 w-4 sm:block" aria-hidden="true" />
              <button
                v-if="canOpen"
                type="button"
                class="cursor-pointer after:absolute after:inset-0 hover:text-primary focus-visible:text-primary"
                :aria-label="label + ' ' + value + ' 张'"
                @click="openMetric(metric)"
              >
                {{ label }}
              </button>
              <span v-else>{{ label }}</span>
            </dt>
            <dd class="text-metric font-bold tabular-nums">
              {{ value }} <span class="text-body font-normal text-ink-secondary">张</span>
            </dd>
          </div>
        </dl>
        <AdminEmptyState v-if="!data.total" icon="ph:clipboard-text" title="当前条件下暂无工单" />
        <div class="grid grid-cols-1 gap-card-gap xl:grid-cols-2">
          <section class="rounded-group border border-line-divider bg-surface p-card xl:col-span-2">
            <header class="flex flex-wrap items-center justify-between gap-3">
              <h2 class="text-title font-semibold">新增工单趋势</h2>
              <div class="flex flex-wrap gap-4 text-body-sm text-ink-secondary">
                <span
                  >今日完成 <b class="text-title text-primary">{{ data.completedToday }}</b> 张</span
                >
                <button
                  type="button"
                  :disabled="!canOpen"
                  class="dashboard-overdue rounded-group enabled:cursor-pointer enabled:hover:text-danger focus-visible:text-danger enabled:active:opacity-75 motion-reduce:transition-none"
                  @click="openTickets({ exception: 'overdue_all' })"
                >
                  超时工单 <b class="text-title text-danger">{{ data.overdue }}</b> 张
                </button>
                <span
                  >平均处理时长 <b class="text-title text-ink">{{ data.avgProcessingHours ?? '—' }}</b>
                  {{ data.avgProcessingHours === null ? '' : '小时' }}</span
                >
              </div>
            </header>
            <div
              v-if="selected && data.total"
              class="relative mx-5 mb-6 ml-12 mt-8 h-36 text-caption text-ink-caption"
              role="slider"
              :class="canOpen && 'cursor-pointer'"
              @click="openDay"
              @keydown.enter.prevent="openDay()"
              @keydown.space.prevent="openDay()"
              aria-label="每日新增工单"
              tabindex="0"
              :aria-valuemin="1"
              :aria-valuemax="points.length"
              :aria-valuenow="(active ?? points.length - 1) + 1"
              :aria-valuetext="selected.label + '：' + selected.count + ' 张'"
              @pointermove="inspectPoint"
              @pointerdown="inspectPoint"
              @pointerleave="active = null"
              @focus="active ??= points.length - 1"
              @blur="active = null"
              @keydown.left.prevent="active = Math.max(0, (active ?? points.length - 1) - 1)"
              @keydown.right.prevent="active = Math.min(points.length - 1, (active ?? points.length - 1) + 1)"
              @keydown.home.prevent="active = 0"
              @keydown.end.prevent="active = points.length - 1"
            >
              <svg class="pointer-events-none absolute h-full w-full overflow-visible" aria-hidden="true">
                <g v-for="i in [0, 1, 2, 3, 4]" :key="i">
                  <line
                    x2="100%"
                    :y1="i * 25 + '%'"
                    :y2="i * 25 + '%'"
                    stroke="currentColor"
                    class="text-line-divider"
                    stroke-dasharray="4 4"
                  />
                  <text x="-8" :y="i * 25 + '%'" text-anchor="end" dy=".35em" fill="currentColor">
                    {{ (ceiling * (4 - i)) / 4 }}
                  </text>
                </g>
              </svg>
              <svg
                viewBox="0 0 100 100"
                preserveAspectRatio="none"
                aria-hidden="true"
                class="absolute h-full w-full overflow-visible text-primary"
              >
                <defs>
                  <linearGradient id="daily-fill" x2="0" y2="1">
                    <stop stop-color="currentColor" stop-opacity=".26" />
                    <stop offset="1" stop-color="currentColor" stop-opacity=".02" />
                  </linearGradient>
                </defs>
                <polygon v-if="points.length > 1" :points="'0,100 ' + line + ' 100,100'" fill="url(#daily-fill)" />
                <polyline
                  :points="line"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2.5"
                  stroke-linejoin="round"
                  vector-effect="non-scaling-stroke"
                />
              </svg>
              <svg class="pointer-events-none absolute h-full w-full overflow-visible" aria-hidden="true">
                <line
                  v-if="active !== null"
                  :x1="selected.x + '%'"
                  :x2="selected.x + '%'"
                  y1="0"
                  y2="100%"
                  stroke="currentColor"
                  stroke-dasharray="4 4"
                  class="text-primary opacity-40"
                />
                <g v-for="(p, i) in points" :key="p.label">
                  <circle
                    v-if="points.length <= 31 || p === selected"
                    :cx="p.x + '%'"
                    :cy="p.y + '%'"
                    :r="active !== null && p === selected ? 5 : 3"
                    stroke-width="2"
                    stroke="currentColor"
                    class="fill-surface text-primary"
                  />
                  <text
                    v-if="i === points.length - 1 || (i % Math.ceil(points.length / 7) === 0 && p.x < 89)"
                    :class="i !== 0 && i !== points.length - 1 ? 'hidden sm:block' : ''"
                    :x="p.x + '%'"
                    y="100%"
                    dy="20"
                    text-anchor="middle"
                    fill="currentColor"
                  >
                    {{ p.label.slice(5) }}
                  </text>
                </g>
                <svg
                  v-if="active !== null"
                  :x="selected.x + '%'"
                  :y="selected.y + '%'"
                  class="overflow-visible"
                  width="1"
                  height="1"
                >
                  <g
                    :transform="
                      'translate(' +
                      (selected.x < 33 ? 0 : selected.x > 67 ? -136 : -68) +
                      ' ' +
                      (selected.y < 32 ? 10 : -38) +
                      ')'
                    "
                  >
                    <rect width="136" height="28" rx="8" class="fill-primary" />
                    <text x="68" y="18" text-anchor="middle" class="fill-primary-on">
                      {{ selected.label }} · {{ selected.count }} 张
                    </text>
                  </g>
                </svg>
              </svg>
            </div>
          </section>
          <section v-if="data.total" class="rounded-group border border-line-divider bg-surface p-card">
            <h2 class="text-title font-semibold">故障分类分布</h2>
            <div class="mt-3 flex flex-wrap items-center justify-around gap-5">
              <div class="relative h-36 w-36">
                <svg viewBox="0 0 100 100" aria-hidden="true" class="-rotate-90">
                  <circle
                    v-for="s in slices"
                    :key="s.label"
                    cx="50"
                    cy="50"
                    r="40"
                    fill="none"
                    pathLength="100"
                    stroke-width="17"
                    stroke="currentColor"
                    :class="[
                      s.color,
                      canOpen && 'dashboard-ring cursor-pointer',
                      activeCategory !== null && activeCategory !== s.label && 'opacity-50',
                      activeCategory === s.label && 'dashboard-ring-active',
                    ]"
                    @pointerenter="activeCategory = s.label"
                    @pointerleave="activeCategory = null"
                    @click="openCategory(s.label)"
                    :stroke-dasharray="s.size + ' 100'"
                    :stroke-dashoffset="-s.offset"
                  >
                    <title>{{ s.label }} · {{ s.count }} 张</title>
                  </circle>
                </svg>
                <div
                  class="pointer-events-none absolute inset-0 flex flex-col items-center justify-center text-ink-secondary"
                >
                  <b class="text-metric text-ink">{{ data.total }}</b>工单
                </div>
              </div>
              <ul class="min-w-36 flex-1 space-y-2">
                <li v-for="s in slices" :key="s.label">
                  <button
                    type="button"
                    :disabled="!canOpen"
                    class="dashboard-legend flex w-full items-center gap-2 rounded-group text-body-sm enabled:cursor-pointer enabled:hover:text-primary focus-visible:text-primary enabled:active:opacity-75"
                    :class="activeCategory === s.label && 'text-primary'"
                    @pointerenter="activeCategory = s.label"
                    @pointerleave="activeCategory = null"
                    @focus="activeCategory = s.label"
                    @blur="activeCategory = null"
                    @click="openCategory(s.label)"
                  >
                    <span class="h-3 w-3 shrink-0 rounded-full bg-current" :class="s.color" /><span class="break-all">{{
                      s.label
                    }}</span
                    ><b class="ml-auto">{{ s.count }}</b>
                  </button>
                </li>
              </ul>
            </div>
          </section>
          <section v-if="data.total" class="rounded-group border border-line-divider bg-surface p-card">
            <h2 class="text-title font-semibold">满意度分布</h2>
            <AdminEmptyState v-if="!reviews" icon="ph:clipboard-text" title="暂无评价" />
            <div v-else class="mt-3 flex min-h-36 flex-wrap items-center justify-around gap-5">
              <div class="text-center text-body-sm text-ink-secondary">
                <span class="sr-only">平均满意度</span
                ><b class="text-metric text-ink">{{ data.satisfaction?.toFixed(2) ?? '—' }}</b>
                <div class="my-2 flex text-title" aria-hidden="true">
                  <Icon
                    v-for="i in 5"
                    :key="i"
                    :icon="starFill"
                    :class="i <= Math.round(data.satisfaction ?? 0) ? 'text-rating' : 'text-line-divider'"
                  />
                </div>
                {{ reviews }} 条评价
              </div>
              <ul class="min-w-36 flex-1 space-y-2">
                <li v-for="r in ratings" :key="r.label" class="flex items-center gap-3 text-body-sm">
                  {{ r.label }} 星
                  <svg
                    class="h-2 min-w-0 flex-1 rounded-pill bg-soft text-secondary"
                    viewBox="0 0 100 1"
                    preserveAspectRatio="none"
                    aria-hidden="true"
                  >
                    <rect height="1" :width="(100 * r.count) / reviews" fill="currentColor" /></svg
                  ><b class="min-w-5 text-right">{{ r.count }}</b>
                </li>
              </ul>
            </div>
          </section>
        </div>
      </template>

      <section class="mt-4 rounded-table border border-line-divider bg-surface p-card">
        <header class="mb-3 flex items-center justify-between">
          <h2 class="text-title font-semibold">维修工绩效</h2>
          <el-button
            v-if="perf && perf.total > 4"
            link
            type="primary"
            :aria-expanded="expanded"
            @click="togglePerformance"
            >{{ expanded ? '收起' : '查看全部' }}<Icon icon="ph:caret-right" :class="expanded && 'rotate-90'"
          /></el-button>
        </header>
        <AdminEmptyState v-if="!canAssess" icon="ph:shield" title="没有查看维修工考核的权限" />
        <AppSkeleton v-else-if="perfPending" variant="table" :columns="7" :rows="3" label="正在加载绩效" />
        <AdminEmptyState v-else-if="perfError" icon="ph:warning-circle" :title="perfError"
          ><el-button @click="retryPerf++">重试</el-button></AdminEmptyState
        >
        <AdminEmptyState v-else-if="!perf?.items.length" icon="ph:users" title="当前条件下暂无绩效记录" />
        <template v-else>
          <div class="overflow-x-auto">
            <table class="w-full whitespace-nowrap text-left text-body-sm tabular-nums">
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
                <tr
                  v-for="r in expanded ? perf.items : perf.items.slice(0, 4)"
                  :key="r.workerId"
                  class="border-t border-line-divider"
                >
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
                    <div class="flex items-center gap-2">
                      <svg
                        v-if="i < 2"
                        class="h-2 w-20 rounded-pill bg-soft"
                        :class="i === 0 ? 'text-primary' : 'text-success'"
                        viewBox="0 0 100 1"
                        preserveAspectRatio="none"
                        aria-hidden="true"
                      >
                        <rect height="1" :width="(100 * (v ?? 0)) / scale" fill="currentColor" />
                      </svg>
                      <Icon v-if="i === 2 && v !== null" :icon="starFill" class="text-rating" aria-hidden="true" />
                      {{ v ?? '—' }}
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <el-pagination
            v-if="expanded && perf.total > 10"
            v-model:current-page="page"
            :page-size="10"
            :total="perf.total"
            layout="prev,pager,next"
            class="mt-4"
          />
        </template>
      </section> </AdminPage
  ></el-config-provider>
</template>

<style scoped src="./card-focus.css"></style>

<style scoped src="./dashboard-interactions.css"></style>
