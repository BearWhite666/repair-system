<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import starFill from '@iconify-icons/ph/star-fill'
import UserAvatar from '@/components/UserAvatar.vue'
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
const workloadKeys = ['assignedCount', 'completedCount'] as const
const scale = computed(() => Math.max(1, ...rows.value.flatMap((r) => [r.assignedCount, r.completedCount])))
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
      <p v-if="exportError" role="alert" class="mb-3 text-danger-fg">{{ exportError }}</p>
    </template>
    <template #table-status>
      <AdminEmptyState v-if="error" icon="ph:warning-circle" :title="error"
        ><el-button @click="load()">重试</el-button></AdminEmptyState
      >
      <AppSkeleton v-else variant="table" :rows="4" label="正在读取考核数据…" :columns="7" framed />
    </template>
    <template #table>
      <AdminEmptyState v-if="!rows.length" icon="ph:users" title="没有匹配的维修工" />
      <div v-else class="overflow-x-auto p-4">
        <h2 class="mb-3 text-title font-semibold">维修工绩效</h2>
        <table class="tabular-nums">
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
                <div class="flex items-center gap-3">
                  <UserAvatar :name="r.workerName" :identity="r.workerId" class="shrink-0" />
                  <div class="whitespace-nowrap">
                    <strong>{{ r.workerName }}</strong><small>{{ r.employeeNo }}</small>
                  </div>
                </div>
              </td>
              <td v-for="key in workloadKeys" :key="key">
                <div class="flex items-center gap-2">
                  <svg
                    aria-hidden="true"
                    class="h-2 w-20 shrink-0 rounded-pill bg-soft"
                    :class="key === 'assignedCount' ? 'text-primary' : 'text-success'"
                  >
                    <rect height="100%" rx="4" :width="(r[key] / scale) * 100 + '%'" class="fill-current" /></svg
                  >{{ r[key] }}
                </div>
              </td>
              <td>
                {{ display(r.overdueRate, '%') }}
              </td>
              <td
                :class="{
                  'text-success-fg': r.reworkRate === 0,
                  'font-semibold text-warning-fg': r.reworkRate === 100,
                }"
              >
                {{ display(r.reworkRate, '%') }}
              </td>
              <td>
                <span class="inline-flex items-center gap-1"
                  ><Icon v-if="r.satisfaction != null" :icon="starFill" class="text-warning" aria-label="星级" />{{
                    r.satisfaction?.toFixed(2) ?? '—'
                  }}</span
                >
              </td>
              <td>{{ display(r.avgProcessingHours, ' 小时') }}</td>
              <td>
                <strong :class="r.score == null ? 'text-ink-caption' : 'text-link'">{{ display(r.score) }}</strong>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
