<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AppCollapse from '@/components/AppCollapse.vue'
import { Icon } from '@iconify/vue'
import star from '@iconify-icons/ph/star-fill'
import phone from '@iconify-icons/ph/phone'
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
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
const size = 4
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

function toggle(task: ReviewFollowup) {
  current.value = current.value?.id === task.id ? undefined : task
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
  <div class="followup-workspace">
    <header class="flex flex-wrap items-center justify-between gap-3">
      <div v-sliding-selection class="segments" role="group" aria-label="筛选回访状态">
        <button type="button" :aria-pressed="status === 'OPEN'" :disabled="saving" @click="select('OPEN')">
          待处理
        </button>
        <button type="button" :aria-pressed="status === 'CLOSED'" :disabled="saving" @click="select('CLOSED')">
          已处理
        </button>
      </div>
      <p v-if="summary" class="text-body-sm text-ink-secondary">
        {{ summary.ratedCount }} 条评价<span v-if="summary.averageScore !== null">
          · 平均 {{ summary.averageScore.toFixed(1) }} 分</span
        >
      </p>
      <div v-else-if="summaryError" class="text-body-sm" role="status">
        评价统计暂不可用 <el-button link type="primary" :disabled="saving" @click="retry++">重试</el-button>
      </div>
    </header>

    <div v-if="loading" class="followup-state">
      <AppSkeleton variant="list" label="正在读取回访" />
    </div>
    <div v-else-if="error" class="followup-state">
      <AdminEmptyState icon="ph:warning-circle" :title="error">
        <el-button @click="retry++">重试</el-button>
      </AdminEmptyState>
    </div>
    <div v-else-if="!rows.length" class="followup-state">
      <AdminEmptyState icon="ph:chat-circle-text" :title="status === 'OPEN' ? '暂无待处理回访' : '暂无已处理回访'" />
    </div>
    <ul v-else aria-label="低分回访记录" class="divide-y divide-line-divider border-y border-line-divider">
      <li v-for="task in rows" :key="task.id" class="py-4">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="min-w-0 flex-1 basis-72 space-y-1">
            <div role="img" :aria-label="task.score + ' / 5 分'" class="flex gap-1 text-title">
              <Icon
                v-for="i in 5"
                :key="i"
                :icon="star"
                aria-hidden="true"
                :class="i <= task.score ? 'text-warning' : 'text-line-divider'"
              />
            </div>
            <p
              class="whitespace-pre-wrap break-words text-title-sm font-semibold text-ink"
              :class="current?.id !== task.id && 'line-clamp-2'"
            >
              {{ task.comment || '未填写评价内容' }}
            </p>
            <div class="flex flex-wrap items-baseline gap-x-3 text-body-sm text-ink-caption">
              <span v-if="task.title" class="truncate">{{ task.title }}</span>
              <span class="break-all">{{ task.ticketNo }}</span><time
                class="whitespace-nowrap"
                :datetime="task.reviewCreatedAt"
                >{{ formatTime(task.reviewCreatedAt) }}</time
              >
            </div>
          </div>
          <div class="ml-auto flex items-center gap-2">
            <el-button type="primary" link :disabled="saving" @click="$emit('openTicket', task.ticketId)"
              >查看工单</el-button
            >
            <el-button
              class="!rounded-pill"
              :type="task.status === 'OPEN' ? 'primary' : 'default'"
              :disabled="saving"
              :aria-expanded="current?.id === task.id"
              :aria-controls="'followup-detail-' + task.id"
              @click="toggle(task)"
            >
              <Icon
                v-if="task.status === 'OPEN' && current?.id !== task.id"
                :icon="phone"
                class="mr-2"
                aria-hidden="true"
              />{{ current?.id === task.id ? '收起' : task.status === 'OPEN' ? '处理回访' : '查看结果' }}
            </el-button>
          </div>
        </div>
        <AppCollapse :id="'followup-detail-' + task.id" :open="current?.id === task.id">
          <section class="mt-3 rounded-control bg-row-hover p-3" aria-label="回访详情">
            <div v-if="task.status === 'CLOSED'">
              <h3 class="text-body font-semibold text-ink">回访结果</h3>
              <p class="mt-1 whitespace-pre-wrap break-words text-body text-ink-secondary">
                {{ task.result || '未记录' }}
              </p>
              <p v-if="task.handledAt" class="mt-2 text-body-sm text-ink-secondary">
                {{ formatTime(task.handledAt) }}
              </p>
            </div>
            <form v-else class="space-y-3" @submit.prevent="current?.id === task.id && submit()">
              <label :for="'followup-result-' + task.id" class="block text-body font-semibold text-ink">回访结果</label>
              <el-input
                :id="'followup-result-' + task.id"
                v-model="result"
                type="textarea"
                :rows="3"
                maxlength="1000"
                show-word-limit
                :disabled="saving || current?.id !== task.id"
                aria-required="true"
                placeholder="填写回访情况及处理结果"
              />
              <p v-if="saveError" role="alert" class="text-body-sm text-danger-fg">{{ saveError }}</p>
              <div class="flex justify-end gap-2">
                <el-button :disabled="saving" @click="current = undefined">取消</el-button>
                <el-button type="primary" native-type="submit" :disabled="!result.trim()" :loading="saving">
                  保存并完成回访
                </el-button>
              </div>
            </form>
          </section>
        </AppCollapse>
      </li>
    </ul>

    <footer v-if="!loading && !error && total > 0" class="flex flex-wrap items-center justify-between gap-2">
      <p class="text-body-sm text-ink-secondary">共 {{ total }} 条{{ status === 'OPEN' ? '待处理' : '已处理' }}回访</p>
      <el-pagination
        v-if="total > size"
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        :disabled="loading || saving"
        :pager-count="5"
        layout="prev, pager, next"
      />
    </footer>
  </div>
</template>

<style scoped src="./admin-segments.css"></style>

<style scoped>
.followup-workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--bx-space-4);
  padding: var(--bx-space-1);
}

.followup-state {
  display: flex;
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-table);
  padding: var(--bx-space-4);
}
</style>
