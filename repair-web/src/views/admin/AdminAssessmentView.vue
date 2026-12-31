<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { exportPerformance, monthRange, performancePage, shanghaiMonth } from '@/api/assessment'
import type { PerformanceRow } from '@/api/assessment'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'

const month = ref(shanghaiMonth())
const keyword = ref('')
const page = ref(1)
const pageSize = ref(20)
const sizes = [10, 20, 50].map((value) => ({ value, label: value + ' 条 / 页' }))
const rows = ref<PerformanceRow[]>([])
const total = ref(0)
const loading = ref(true)
const exporting = ref(false)
const error = ref('')
const exportError = ref('')
let composing = false
let timer: ReturnType<typeof setTimeout> | undefined
let current: AbortController | undefined
let download: AbortController | undefined
const filters = computed(() => {
  const range = monthRange(month.value)
  return range ? { ...range, q: keyword.value.trim() || undefined } : null
})
const display = (n: number | null, unit = '') =>
  n == null ? '—' : n.toLocaleString('zh-CN', { maximumFractionDigits: 2 }) + unit

function invalidate() {
  clearTimeout(timer)
  current?.abort()
  download?.abort()
  loading.value = true
  error.value = ''
  exportError.value = ''
  exporting.value = false
  rows.value = []
  total.value = 0
}

async function load(next = page.value) {
  invalidate()
  page.value = next
  if (!filters.value) {
    loading.value = false
    error.value = '请选择有效月份'
    return
  }
  const request = new AbortController()
  current = request
  try {
    const result = await performancePage(filters.value, next, pageSize.value, request.signal)
    if (request.signal.aborted) return
    rows.value = result.items
    total.value = result.total
  } catch (e) {
    if (!request.signal.aborted) error.value = e instanceof Error ? e.message : '考核数据加载失败'
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

function queueSearch() {
  invalidate()
  if (!composing) timer = setTimeout(() => void load(1), 300)
}

function beginComposition() {
  composing = true
  invalidate()
}
function endComposition() {
  composing = false
  queueSearch()
}

async function saveCsv() {
  const filter = filters.value
  if (!filter || loading.value || exporting.value || error.value) return
  const request = new AbortController()
  download = request
  exporting.value = true
  exportError.value = ''
  try {
    const data = await exportPerformance(filter, request.signal)
    if (request.signal.aborted) return
    const url = URL.createObjectURL(data)
    const a = document.createElement('a')
    a.href = url
    a.download = '维修工考核-' + month.value + '.csv'
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e) {
    if (!request.signal.aborted) exportError.value = e instanceof Error ? e.message : '导出未完成'
  } finally {
    if (!request.signal.aborted) exporting.value = false
  }
}

onMounted(() => void load(1))
onBeforeUnmount(() => {
  clearTimeout(timer)
  current?.abort()
  download?.abort()
})
</script>

<template>
  <AdminDirectoryLayout
    title="维修工考核"
    count-label="位维修工"
    selection-unit="人"
    :total="total"
    :selected="0"
    :page="page"
    :page-size="pageSize"
    :page-sizes="sizes"
    :table-visible="!loading && !error"
    @update:page-size="pageSize = $event"
    @page-size-change="load(1)"
    @page-change="load"
  >
    <template #actions>
      <el-button type="primary" :disabled="loading || !!error || !total" :loading="exporting" @click="saveCsv">
        <Icon icon="ph:download-simple" aria-hidden="true" />导出 CSV
      </el-button>
    </template>
    <template #filters>
      <div class="mb-3 flex flex-wrap items-center gap-2">
        <el-input v-model="month" type="month" aria-label="考核月份" class="w-full sm:max-w-48" @change="load(1)" />
        <el-input
          v-model="keyword"
          clearable
          maxlength="64"
          placeholder="搜索姓名或工号"
          aria-label="搜索维修工姓名或工号"
          class="w-full sm:max-w-72"
          @input="queueSearch"
          @compositionstart="beginComposition"
          @compositionend="endComposition"
        >
          <template #prefix><Icon icon="ph:magnifying-glass" aria-hidden="true" /></template>
        </el-input>
      </div>
      <details class="mb-3 text-body-sm text-ink-secondary">
        <summary class="cursor-pointer text-link">统计口径</summary>
        <div class="mt-2 space-y-1">
          <p>派单和完工按各自发生月份归人，同一人同一单各算一次。超时率只计算有依据的派单，不把待处理当作准时。</p>
          <p>返工按该维修工的完工单统计。满意度取本月收到的真实评价；平均耗时从本轮派单或退回算到完工。</p>
          <p>评分 = 准时比例 × 40 + 未返工比例 × 30 + 平均星级 × 6。缺少任一项样本不出分，分数不会触发奖惩。</p>
        </div>
      </details>
      <p v-if="exportError" role="alert" class="mb-3 text-danger-fg">{{ exportError }}</p>
    </template>
    <template #table-status>
      <AdminEmptyState v-if="error" icon="ph:warning-circle" :title="error"
        ><el-button @click="load()">重试</el-button></AdminEmptyState
      >
      <p v-else role="status" class="py-4 text-ink-caption">正在读取考核数据…</p>
    </template>
    <template #table>
      <AdminEmptyState v-if="!rows.length" icon="ph:users" title="没有匹配的维修工" />
      <div v-else class="overflow-x-auto">
        <table>
          <caption class="sr-only">
            维修工月度考核
          </caption>
          <thead>
            <tr>
              <th scope="col" class="!pl-4">维修工</th>
              <th scope="col">派单</th>
              <th scope="col">完工</th>
              <th scope="col">超时率</th>
              <th scope="col">返工率</th>
              <th scope="col">满意度</th>
              <th scope="col">平均耗时</th>
              <th scope="col">评分</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.workerId">
              <td class="!pl-4">
                <strong>{{ r.workerName }}</strong><small>{{ r.employeeNo }}</small>
              </td>
              <td>{{ r.assignedCount }}</td>
              <td>{{ r.completedCount }}</td>
              <td>
                {{ display(r.overdueRate, '%') }}<small>{{ r.slaSampleCount }} 单可判</small>
              </td>
              <td>{{ display(r.reworkRate, '%') }}</td>
              <td>
                {{ display(r.satisfaction, ' 星') }}<small>{{ r.reviewCount }} 条评价</small>
              </td>
              <td>{{ display(r.avgProcessingHours, ' 小时') }}</td>
              <td>
                <strong class="text-link">{{ display(r.score) }}</strong>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
