<script setup lang="ts">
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
      <div class="segments" role="group" aria-label="筛选回访状态">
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
      <AdminEmptyState icon="ph:clock" title="正在读取回访" />
    </div>
    <div v-else-if="error" class="followup-state">
      <AdminEmptyState icon="ph:warning-circle" :title="error">
        <el-button @click="retry++">重试</el-button>
      </AdminEmptyState>
    </div>
    <div v-else-if="!rows.length" class="followup-state">
      <AdminEmptyState icon="ph:chat-circle-text" :title="status === 'OPEN' ? '暂无待处理回访' : '暂无已处理回访'" />
    </div>
    <div v-else class="user-table-card">
      <table class="followup-table" aria-label="低分回访记录">
        <thead>
          <tr>
            <th scope="col">工单与评价</th>
            <th scope="col">评分</th>
            <th scope="col" class="text-right">操作</th>
          </tr>
        </thead>
        <tbody v-for="task in rows" :key="task.id">
          <tr>
            <td class="followup-ticket">
              <p class="text-body font-semibold text-ink">{{ task.title || task.ticketNo }}</p>
              <p class="text-body-sm text-ink-secondary">
                {{ task.title ? task.ticketNo + ' · ' : '' }}{{ formatTime(task.reviewCreatedAt) }}
              </p>
              <p v-if="task.comment && current?.id !== task.id" class="line-clamp-2 text-body-sm text-ink">
                {{ task.comment }}
              </p>
            </td>
            <td class="whitespace-nowrap">
              <el-tag type="warning" round>{{ task.score }} / 5 分</el-tag>
            </td>
            <td class="text-right">
              <div class="followup-actions">
                <el-button :disabled="saving" @click="$emit('openTicket', task.ticketId)">查看工单</el-button>
                <el-button
                  :type="task.status === 'OPEN' ? 'primary' : 'default'"
                  :disabled="saving"
                  :aria-expanded="current?.id === task.id"
                  :aria-controls="current?.id === task.id ? 'followup-detail' : undefined"
                  @click="toggle(task)"
                >
                  {{ current?.id === task.id ? '收起' : task.status === 'OPEN' ? '处理回访' : '查看结果' }}
                </el-button>
              </div>
            </td>
          </tr>
          <tr v-if="current?.id === task.id" class="followup-detail-row">
            <td colspan="3">
              <section id="followup-detail" class="followup-detail" aria-label="回访详情">
                <div v-if="task.comment">
                  <h3 class="text-body font-semibold text-ink">用户评价</h3>
                  <p class="mt-1 whitespace-pre-wrap break-words text-body text-ink-secondary">
                    {{ task.comment }}
                  </p>
                </div>
                <div v-if="task.status === 'CLOSED'">
                  <h3 class="text-body font-semibold text-ink">回访结果</h3>
                  <p class="mt-1 whitespace-pre-wrap break-words text-body text-ink-secondary">
                    {{ task.result || '未记录' }}
                  </p>
                  <p v-if="task.handledAt" class="mt-2 text-body-sm text-ink-secondary">
                    {{ formatTime(task.handledAt) }}
                  </p>
                </div>
                <form v-else class="space-y-3" @submit.prevent="submit">
                  <label for="followup-result" class="block text-body font-semibold text-ink">回访结果</label>
                  <el-input
                    id="followup-result"
                    v-model="result"
                    type="textarea"
                    :rows="3"
                    maxlength="1000"
                    show-word-limit
                    :disabled="saving"
                    aria-required="true"
                    aria-describedby="followup-result-note"
                    placeholder="填写回访情况及处理结果"
                  />
                  <p id="followup-result-note" class="text-body-sm text-ink-secondary">仅管理员可见</p>
                  <p v-if="saveError" role="alert" class="text-body-sm text-danger-fg">{{ saveError }}</p>
                  <div class="flex justify-end gap-2">
                    <el-button :disabled="saving" @click="current = undefined">取消</el-button>
                    <el-button type="primary" native-type="submit" :disabled="!result.trim()" :loading="saving">
                      保存并完成回访
                    </el-button>
                  </div>
                </form>
              </section>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <footer v-if="!loading && !error && total > 0" class="flex flex-wrap items-center justify-between gap-2">
      <p class="text-body-sm text-ink-secondary">共 {{ total }} 条{{ status === 'OPEN' ? '待处理' : '已处理' }}回访</p>
      <el-pagination
        v-if="total > size"
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        :disabled="loading || saving"
        layout="prev, pager, next"
      />
    </footer>
  </div>
</template>

<style scoped src="./admin-segments.css"></style>
<style scoped src="./directory.css"></style>
<style scoped>
.followup-workspace {
  display: grid;
  gap: var(--bx-space-4);
  overflow-y: auto;
  max-height: calc(100dvh - 12.5rem);
  padding: var(--bx-space-1);
}

.followup-state {
  display: flex;
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-table);
  padding: var(--bx-space-4);
}

.followup-table :is(th, td) {
  padding-inline: var(--bx-space-3);
}

.followup-ticket {
  width: 100%;
  padding-block: var(--bx-space-3);
}

.followup-ticket p + p {
  margin-top: var(--bx-space-1);
}

.followup-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--bx-space-2);
  min-width: max-content;
}

.followup-actions :deep(.el-button + .el-button) {
  margin-inline-start: 0;
}

.followup-detail-row {
  background: var(--bx-color-row-hover);
}

.followup-detail {
  display: grid;
  gap: var(--bx-space-4);
  padding: var(--bx-space-3);
}

@media (max-width: 560px) {
  .followup-actions {
    align-items: flex-end;
    flex-direction: column;
    padding-block: var(--bx-space-2);
  }
}
</style>
