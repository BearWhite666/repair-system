<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { formatTime } from '@/api/progress'
import type { ApiError } from '@/api/http'
import {
  closeReviewFollowup,
  getReviewSummary,
  listReviewFollowups,
  type FollowupStatus,
  type ReviewFollowup,
  type ReviewSummary,
} from '@/api/ticketReviews'

defineEmits<{ openTicket: [id: string] }>()
const status = ref<FollowupStatus>('OPEN')
const rows = ref<ReviewFollowup[]>([])
const page = ref(1)
const size = 20
const total = ref(0)
const loading = ref(false)
const error = ref('')
const summary = ref<ReviewSummary>()
const summaryError = ref(false)
const retry = ref(0)
const current = ref<ReviewFollowup>()
const result = ref('')
const saving = ref(false)
const saveError = ref('')

function select(next: FollowupStatus) {
  if (status.value === next) return
  page.value = 1
  status.value = next
}
watch(
  [status, page, retry],
  async ([filter, index], _, cleanup) => {
    const request = new AbortController()
    cleanup(() => request.abort())
    rows.value = []
    current.value = undefined
    loading.value = true
    error.value = ''
    try {
      const response = await listReviewFollowups(filter, index, size, request.signal)
      if (request.signal.aborted) return
      total.value = response.total
      const last = Math.max(1, Math.ceil(total.value / size))
      if (index > last) {
        page.value = last
        return
      }
      rows.value = response.rows
    } catch {
      if (!request.signal.aborted) error.value = '回访列表读取失败'
    } finally {
      if (!request.signal.aborted) loading.value = false
    }
  },
  { immediate: true },
)
watch(
  retry,
  async (_, _old, cleanup) => {
    const request = new AbortController()
    cleanup(() => request.abort())
    summary.value = undefined
    summaryError.value = false
    try {
      const response = await getReviewSummary(request.signal)
      if (!request.signal.aborted) summary.value = response
    } catch {
      if (!request.signal.aborted) summaryError.value = true
    }
  },
  { immediate: true },
)

function start(task: ReviewFollowup) {
  current.value = task
  result.value = ''
  saveError.value = ''
}
async function submit() {
  const task = current.value
  const note = result.value.trim()
  if (!task || !note || saving.value) return
  saving.value = true
  saveError.value = ''
  try {
    await closeReviewFollowup(task, note)
    ElMessage.success('已记录回访结果')
    retry.value++
  } catch (e) {
    const failure = e as ApiError
    if (failure.code === 40901) {
      ElMessage.warning('这条回访已更新，正在刷新。')
      retry.value++
    } else {
      saveError.value = failure.message || '保存失败，请重试'
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="max-h-[calc(100dvh-200px)] space-y-4 overflow-y-auto p-1">
    <p v-if="summary" class="text-body-sm text-ink-secondary">
      平均评分 {{ summary.averageScore === null ? '暂无' : summary.averageScore.toFixed(1) + ' / 5' }} ·
      {{ summary.ratedCount }} 单已评价
    </p>
    <p v-else-if="summaryError" class="text-body-sm" role="alert">
      评分统计读取失败 <el-button link type="primary" :disabled="saving" @click="retry++">重试</el-button>
    </p>
    <div class="segments" role="group" aria-label="筛选回访状态">
      <button type="button" :aria-pressed="status === 'OPEN'" :disabled="saving" @click="select('OPEN')">待处理</button>
      <button type="button" :aria-pressed="status === 'CLOSED'" :disabled="saving" @click="select('CLOSED')">
        已处理
      </button>
    </div>
    <p v-if="loading" role="status">正在读取回访…</p>
    <p v-else-if="error" role="alert">{{ error }} <el-button link type="primary" @click="retry++">重试</el-button></p>
    <p v-else-if="!rows.length" class="py-8 text-center text-ink-caption">
      {{ status === 'OPEN' ? '暂无待处理回访' : '暂无已处理回访' }}
    </p>
    <ul v-else class="divide-y divide-line">
      <li v-for="task in rows" :key="task.id" class="space-y-2 py-3">
        <div class="flex flex-wrap items-center gap-2">
          <strong class="break-words">{{ task.title || task.ticketNo }}</strong>
          <el-tag type="warning" round>{{ task.score }} / 5 星</el-tag>
        </div>
        <p class="text-caption text-ink-caption">{{ task.ticketNo }} · {{ formatTime(task.reviewCreatedAt) }}</p>
        <p v-if="task.comment" class="whitespace-pre-wrap break-words text-body-sm">{{ task.comment }}</p>
        <div v-if="task.status === 'CLOSED'" class="space-y-1 rounded-control border border-line p-3 text-body-sm">
          <p class="font-semibold">回访结果</p>
          <p class="whitespace-pre-wrap break-words">{{ task.result }}</p>
          <p v-if="task.handledAt" class="text-caption text-ink-caption">{{ formatTime(task.handledAt) }}</p>
        </div>
        <div v-if="current?.id === task.id" class="space-y-2">
          <label for="followup-result" class="block text-body-sm font-semibold">回访结果（仅管理员可见）</label>
          <el-input
            id="followup-result"
            v-model="result"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            :disabled="saving"
            placeholder="记录回访情况和处理结果"
          />
          <p v-if="saveError" role="alert" class="text-danger-fg">{{ saveError }}</p>
          <el-button :disabled="saving" @click="current = undefined">取消</el-button>
          <el-button type="primary" :disabled="!result.trim()" :loading="saving" @click="submit"
            >保存并完成回访</el-button
          >
        </div>
        <div v-else class="flex flex-wrap gap-2">
          <el-button :disabled="saving" @click="$emit('openTicket', task.ticketId)">查看工单</el-button>
          <el-button v-if="task.status === 'OPEN'" type="primary" :disabled="saving" @click="start(task)">
            处理回访
          </el-button>
        </div>
      </li>
    </ul>
    <el-pagination
      v-if="!error && total > size"
      v-model:current-page="page"
      :page-size="size"
      :total="total"
      :disabled="loading || saving"
      layout="prev, pager, next"
    />
  </div>
</template>
