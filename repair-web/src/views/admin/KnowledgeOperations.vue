<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { ref, useId, watch } from 'vue'
import type { ApiError } from '@/api/http'
import { knowledgeApi, type KbIndexItem, type Page } from '@/api/knowledge'
import AdminEmptyState from '@/components/AdminEmptyState.vue'

const props = defineProps<{ active: boolean }>()
const sectionId = useId()

const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
const indexStatus: Record<string, { label: string; type: 'success' | 'warning' | 'danger' }> = {
  SYNCED: { label: '已同步', type: 'success' },
  PENDING: { label: '待同步', type: 'warning' },
  FAILED: { label: '同步失败', type: 'danger' },
}
const indexOperation: Record<string, string> = { UPSERT: '更新索引', DELETE: '移除索引', REMOVE: '移除索引' }

const indexPage = ref(1)
const indexSize = 8
const index = ref<Page<KbIndexItem>>()
const indexLoading = ref(false)
const indexError = ref('')
const indexRefresh = ref(0)
const expanded = ref<string>()
const rebuilding = ref<string>()

function formatTime(value: string) {
  const date = new Date(value)
  return Number.isFinite(+date) ? dateFormat.format(date) : '—'
}

function errorMessage(issue: unknown, fallback: string) {
  const problem = issue as ApiError | null
  const message = problem?.message || fallback
  return problem?.traceId ? message + '（错误编号：' + problem.traceId + '）' : message
}

watch(
  [() => props.active, indexPage, indexRefresh],
  async ([active, page], _, onCleanup) => {
    const controller = new AbortController()
    onCleanup(() => controller.abort())
    const isCurrent = () => !controller.signal.aborted && props.active && page === indexPage.value
    indexLoading.value = false
    indexError.value = ''
    if (!active) return
    indexLoading.value = true
    try {
      const response = await knowledgeApi.index(page, indexSize, controller.signal)
      if (!isCurrent()) return
      index.value = response
      if (expanded.value && !response.items.some((item) => item.jobId === expanded.value)) expanded.value = undefined
      const lastPage = Math.max(1, Math.ceil(response.total / indexSize))
      if (lastPage < page) indexPage.value = lastPage
    } catch (issue) {
      if (isCurrent()) {
        index.value = undefined
        indexError.value = errorMessage(issue, '无法加载索引任务。')
      }
    } finally {
      if (isCurrent()) indexLoading.value = false
    }
  },
  { immediate: true },
)

function refreshIndex() {
  indexRefresh.value++
}

async function rebuild(row: KbIndexItem) {
  if (rebuilding.value || row.status === 'PENDING' || !props.active) return
  rebuilding.value = row.jobId
  try {
    const updated = await knowledgeApi.rebuild(row.entryId)
    const message = '知识条目 #' + row.entryId + '：' + (indexStatus[updated.status]?.label ?? updated.status)
    if (updated.status === 'FAILED') ElMessage.error(message)
    else if (updated.status === 'PENDING') ElMessage.info(message)
    else ElMessage.success(message)
    indexRefresh.value++
  } catch (issue) {
    ElMessage.error(errorMessage(issue, '索引操作未完成，请重试。'))
  } finally {
    rebuilding.value = undefined
  }
}
</script>

<template>
  <section
    class="flex min-h-0 w-full min-w-0 flex-col gap-4 sm:gap-6"
    aria-label="索引同步任务"
    :aria-busy="indexLoading"
  >
    <div
      class="tasks min-h-0 overflow-y-auto overscroll-contain rounded-table border border-line-divider bg-surface"
      tabindex="0"
      role="region"
      aria-label="同步任务列表"
    >
      <AdminEmptyState v-if="indexError" error icon="ph:cloud-slash" :title="indexError" class="p-card">
        <el-button round @click="refreshIndex">重试</el-button>
      </AdminEmptyState>
      <ul v-else-if="index?.page === indexPage && index.items.length" class="divide-y divide-line-divider">
        <li v-for="row in index.items" :key="row.jobId">
          <button
            type="button"
            class="flex w-full items-center gap-2 px-3 py-3 sm:gap-6 sm:px-6 text-left text-body-sm hover:bg-surface-popover aria-expanded:hover:bg-surface focus-visible:outline-offset-[-2px]"
            :aria-expanded="expanded === row.jobId"
            :aria-controls="sectionId + '-job-' + row.jobId"
            :aria-label="(expanded === row.jobId ? '收起' : '查看') + '知识条目 #' + row.entryId + '详情'"
            @click="expanded = expanded === row.jobId ? undefined : row.jobId"
          >
            <span class="flex min-w-0 flex-1 flex-col gap-1 sm:grid sm:grid-cols-[36%_1fr] sm:items-center sm:gap-2">
              <span class="break-all text-body font-semibold text-ink">知识条目 #{{ row.entryId }}</span>
              <time class="text-ink-secondary" :datetime="row.updatedAt">更新于 {{ formatTime(row.updatedAt) }}</time>
            </span>
            <el-tag :type="indexStatus[row.status]?.type ?? 'info'" class="shrink-0 sm:w-20" effect="light">{{
              indexStatus[row.status]?.label ?? row.status
            }}</el-tag>
            <Icon
              icon="ph:caret-down"
              aria-hidden="true"
              class="size-4 shrink-0 text-ink-secondary"
              :class="{ 'rotate-180': expanded === row.jobId }"
            />
          </button>
          <div
            v-if="expanded === row.jobId"
            :id="sectionId + '-job-' + row.jobId"
            class="mx-2 mb-3 rounded-control bg-surface-popover px-3 py-3 text-body-sm text-ink sm:mx-4 sm:px-5"
          >
            <div class="flex flex-wrap items-center justify-between gap-3">
              <dl
                class="grid w-full min-w-0 grid-cols-2 gap-3 break-all sm:w-auto sm:flex-1 sm:grid-cols-[1fr_1fr_1fr_1.6fr] [&_dd]:mt-1 [&_dd]:font-semibold"
              >
                <div>
                  <dt class="text-ink-secondary">目标修订</dt>
                  <dd>{{ row.targetRevision }}</dd>
                </div>
                <div>
                  <dt class="text-ink-secondary">尝试次数</dt>
                  <dd>{{ row.attempts }}</dd>
                </div>
                <div>
                  <dt class="text-ink-secondary">执行操作</dt>
                  <dd>{{ indexOperation[row.operation] ?? row.operation }}</dd>
                </div>
                <div v-if="row.errorCode" class="col-span-2 sm:col-span-1">
                  <dt class="text-ink-secondary">错误码</dt>
                  <dd>{{ row.errorCode }}</dd>
                </div>
              </dl>
              <el-button
                v-if="row.status !== 'PENDING'"
                plain
                type="primary"
                :disabled="indexLoading || (!!rebuilding && rebuilding !== row.jobId)"
                :loading="rebuilding === row.jobId"
                @click="rebuild(row)"
              >
                {{ row.status === 'FAILED' ? '重试同步' : '重建索引' }}
              </el-button>
            </div>
          </div>
        </li>
      </ul>
      <AppSkeleton v-else-if="indexLoading" variant="list" :rows="3" label="正在加载索引任务…" />
      <AdminEmptyState v-else icon="ph:clipboard-text" title="暂无索引同步任务" />
    </div>
    <footer class="grid shrink-0 grid-cols-2 items-center gap-2 sm:grid-cols-[1fr_auto_1fr]">
      <el-button class="justify-self-start" plain :loading="indexLoading" :disabled="!!rebuilding" @click="refreshIndex"
        ><Icon icon="ph:arrow-clockwise" class="mr-2 size-4" aria-hidden="true" />刷新</el-button
      >
      <el-config-provider v-if="index" :locale="zhCn">
        <el-pagination
          v-if="index.total > indexSize"
          v-model:current-page="indexPage"
          class="col-span-2 row-start-2 justify-self-center sm:col-span-1 sm:col-start-2 sm:row-start-1"
          :page-size="indexSize"
          :total="index.total"
          layout="prev,slot,next"
          :disabled="indexLoading"
        >
          <span class="px-3 text-body tabular-nums">{{ indexPage }} / {{ Math.ceil(index.total / indexSize) }}</span>
        </el-pagination>
        <span class="col-start-2 row-start-1 justify-self-end text-body-sm text-ink-secondary sm:col-start-3"
          >共 {{ index.total }} 条</span
        >
      </el-config-provider>
    </footer>
  </section>
</template>
<style scoped>
.tasks {
  scrollbar-width: none;
}
.tasks::-webkit-scrollbar {
  display: none;
}
</style>
<style>
.knowledge-index-dialog .el-pagination :is(.btn-prev, .btn-next) {
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-control);
}
</style>
