<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AdminPage from '@/components/AdminPage.vue'
import { Icon } from '@iconify/vue'
import { onMounted, onUnmounted, ref, watchPostEffect } from 'vue'
import { useRoute } from 'vue-router'
import { importJobs, type Job } from '@/api/users'
import UserImportDialog from './UserImportDialog.vue'
import UserImportTaskResult from './UserImportTaskResult.vue'
import { importStatuses, isTerminalImport } from './userImportStatus'

const route = useRoute()
const historyHeading = ref<HTMLHeadingElement | null>(null)
const history = ref<Job[]>([])
const page = ref(1)
const total = ref(0)
const loading = ref(true)
const loaded = ref(false)
const historyError = ref(false)
const uploadOpen = ref(false)
const detailOpen = ref(false)
const selected = ref<Job>()
let generation = 0

watchPostEffect(() => {
  const heading = historyHeading.value
  if (!heading || route.hash !== '#import-history') return
  heading.focus({ preventScroll: true })
  heading.scrollIntoView({ block: 'nearest' })
})

async function loadHistory() {
  const request = ++generation
  loading.value = true
  historyError.value = false
  try {
    const result = await importJobs(page.value)
    if (request !== generation) return
    history.value = result.items
    total.value = result.total
    loaded.value = true
  } catch {
    if (request === generation) historyError.value = true
  } finally {
    if (request === generation) loading.value = false
  }
}

function viewJob(job: Job) {
  selected.value = job
  detailOpen.value = true
}

function updateJob(job: Job) {
  history.value = history.value.map((item) => (item.id === job.id ? job : item))
}

onMounted(loadHistory)
onUnmounted(() => generation++)
</script>

<template>
  <AdminPage title="导入用户" description="批量添加用户，查看每次导入的处理结果。">
    <template #actions>
      <RouterLink to="/admin/users" class="history-action page-return">返回用户管理</RouterLink>
      <el-button type="primary" class="history-upload" @click="uploadOpen = true">
        <Icon icon="ph:upload-simple" aria-hidden="true" />批量导入
      </el-button>
    </template>

    <section class="import-history" aria-labelledby="import-history">
      <header class="history-header">
        <div class="history-title">
          <h2 id="import-history" ref="historyHeading" tabindex="-1">我的导入记录</h2>
          <span v-if="loaded" class="history-count">{{ total }} 条</span>
        </div>
        <button
          type="button"
          class="history-action"
          :aria-disabled="loading || undefined"
          @click="!loading && loadHistory()"
        >
          <Icon icon="ph:arrow-counter-clockwise" aria-hidden="true" />刷新
        </button>
      </header>
      <div :aria-busy="loading">
        <AppSkeleton v-if="loading && !history.length" variant="list" :rows="4" label="正在加载导入记录…" />
        <div v-if="historyError" class="history-message" role="alert">
          <p>导入记录加载失败。{{ history.length ? '以下保留上次加载的记录。' : '' }}</p>
          <button type="button" class="history-action" @click="loadHistory">重试</button>
        </div>
        <div v-else-if="!loading && !history.length" class="history-message history-empty">
          <Icon icon="ph:clipboard-text" aria-hidden="true" />
          <strong>暂无导入记录</strong>
          <p>点击右上方的「批量导入」添加用户。</p>
        </div>

        <template v-if="history.length">
          <table class="history-table">
            <thead>
              <tr>
                <th scope="col">任务编号</th>
                <th scope="col">状态</th>
                <th scope="col">已处理</th>
                <th scope="col">导入结果</th>
                <th scope="col">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="job in history" :key="job.id">
                <td>
                  <bdi class="history-id" :title="job.id" :aria-label="'任务 ' + job.id">{{ job.id.slice(0, 8) }}</bdi>
                </td>
                <td>
                  <span class="job-status" :data-status="job.status">{{ importStatuses[job.status] }}</span>
                </td>
                <td class="progress-count">{{ job.processed }} / {{ job.total }}</td>
                <td class="job-counts">
                  <span class="text-success-fg">成功 {{ job.success }}</span
                  ><span :class="{ 'has-failures': job.failed > 0 }">失败 {{ job.failed }}</span>
                </td>
                <td>
                  <button type="button" class="history-action" :title="'任务 ' + job.id" @click="viewJob(job)">
                    {{ isTerminalImport(job) ? '查看结果' : '查看进度'
                    }}<Icon icon="ph:caret-right" aria-hidden="true" />
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
          <ul class="history-mobile" aria-label="导入记录">
            <li v-for="job in history" :key="job.id">
              <div class="history-item-title">
                <strong class="history-id" :title="job.id" :aria-label="'任务 ' + job.id">{{
                  job.id.slice(0, 8)
                }}</strong>
                <span class="job-status" :data-status="job.status">{{ importStatuses[job.status] }}</span>
              </div>
              <p>
                已处理 <span class="progress-count">{{ job.processed }} / {{ job.total }}</span>
              </p>
              <div class="history-item-summary">
                <span class="job-counts"
                  ><span class="text-success-fg">成功 {{ job.success }}</span
                  ><span :class="{ 'has-failures': job.failed > 0 }">失败 {{ job.failed }}</span></span
                >
                <button type="button" class="history-action" :title="'任务 ' + job.id" @click="viewJob(job)">
                  {{ isTerminalImport(job) ? '查看结果' : '查看进度' }}<Icon icon="ph:caret-right" aria-hidden="true" />
                </button>
              </div>
            </li>
          </ul>
        </template>
      </div>

      <footer v-if="total > 0" class="history-footer">
        <span>共 {{ total }} 条</span>
        <el-pagination
          v-model:current-page="page"
          :page-size="20"
          :total="total"
          :pager-count="5"
          :disabled="loading"
          layout="prev, pager, next"
          @current-change="loadHistory"
        />
      </footer>
    </section>

    <UserImportDialog v-model="uploadOpen" @submitted="loadHistory" @settled="loadHistory" />
    <el-drawer
      v-model="detailOpen"
      append-to-body
      class="import-task-drawer"
      direction="rtl"
      size="min(100%, 32rem)"
      title="导入结果"
      destroy-on-close
    >
      <template #header="{ titleId }"><h2 :id="titleId">导入结果</h2></template>
      <UserImportTaskResult v-if="detailOpen && selected" :key="selected.id" :job="selected" @updated="updateJob" />
    </el-drawer>
  </AdminPage>
</template>

<style scoped>
.import-history {
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-table);
  background: var(--bx-color-surface);
}
.history-header,
.history-footer,
.history-title,
.history-item-title,
.history-item-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--bx-space-2);
}
.history-header,
.history-footer {
  justify-content: space-between;
  padding: var(--bx-space-4) var(--bx-space-5);
}
.history-title h2 {
  font-size: var(--bx-text-18);
  font-weight: var(--bx-font-semibold);
}
#import-history {
  scroll-margin-block-start: var(--bx-space-4);
}
.history-count,
.job-status {
  padding: var(--bx-space-1) var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  font-size: var(--bx-text-12);
  font-weight: var(--bx-font-semibold);
}
.history-count,
.job-status {
  background: var(--bx-color-neutral-bg);
  color: var(--bx-color-neutral-fg);
}
.job-status[data-status='RUNNING'] {
  color: var(--bx-color-link);
  background: var(--bx-color-primary-subtle);
}
.job-status[data-status='COMPLETE'] {
  color: var(--bx-color-success-fg);
  background: var(--bx-color-success-bg);
}
.job-status[data-status='INTERRUPTED'] {
  color: var(--bx-color-warning-fg);
  background: var(--bx-color-warning-bg);
}
.history-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--bx-space-1);
  min-height: var(--bx-size-pager);
  padding-inline: var(--bx-space-3);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-field);
  color: var(--bx-text-primary);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-semibold);
}
.history-action[href] {
  min-height: var(--bx-space-10);
  padding-inline: var(--bx-space-4);
}
.history-action:not([aria-disabled='true']):hover {
  background: var(--bx-color-soft);
  border-color: var(--bx-border-input-hover);
}
.history-action[aria-disabled='true'] {
  color: var(--bx-text-disabled);
  cursor: wait;
}
.history-action:focus-visible,
#import-history:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
.history-message {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--bx-space-3);
  padding: var(--bx-space-5);
  border-top: 1px solid var(--bx-border-divider);
  color: var(--bx-text-secondary);
}
.history-empty {
  display: grid;
  justify-items: center;
  text-align: center;
  padding-block: var(--bx-space-8);
}
.history-empty svg {
  width: var(--bx-space-6);
  height: var(--bx-space-6);
  color: var(--bx-color-link);
}
.history-empty strong {
  color: var(--bx-text-primary);
}
.history-table {
  width: 100%;
  text-align: left;
  color: var(--bx-text-primary);
}
.history-table th,
.history-table td {
  padding: var(--bx-space-3);
  border-block: 1px solid var(--bx-border-divider);
}
.history-table th {
  background: var(--bx-color-surface-sunken);
  font-weight: var(--bx-font-semibold);
  color: var(--bx-text-secondary);
}
.history-table :is(th, td):first-child {
  padding-inline-start: var(--bx-space-5);
}
.history-table :is(th, td):last-child {
  padding-inline-end: var(--bx-space-5);
  text-align: right;
}
.history-id {
  font-weight: var(--bx-font-semibold);
  overflow-wrap: anywhere;
}
.history-id,
.progress-count,
.job-counts {
  font-variant-numeric: tabular-nums;
}
.job-counts {
  color: var(--bx-text-secondary);
}
.job-counts span {
  display: inline-block;
  margin-inline-end: var(--bx-space-2);
}
.has-failures {
  color: var(--bx-color-danger-fg);
}
.history-footer {
  color: var(--bx-text-secondary);
}
.history-mobile {
  display: none;
}
:global(.import-task-drawer.el-drawer) {
  background: var(--bx-color-surface);
}
:global(.import-task-drawer .el-drawer__header) {
  margin: 0;
  padding: var(--bx-space-6) var(--bx-space-6) var(--bx-space-2);
  color: var(--bx-text-primary);
  font-size: var(--bx-text-20);
  font-weight: var(--bx-font-semibold);
}
:global(.import-task-drawer .el-drawer__body) {
  padding: var(--bx-space-2) var(--bx-space-6) var(--bx-space-6);
}
:global(.import-task-drawer .el-drawer__close-btn) {
  display: grid;
  min-width: var(--bx-size-touch);
  min-height: var(--bx-size-touch);
  place-items: center;
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-surface-sunken);
}
:global(.import-task-drawer .el-drawer__close-btn:focus-visible) {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
@media (max-width: 767px) {
  .history-table {
    display: none;
  }
  .history-mobile {
    display: grid;
  }
  .history-mobile li {
    display: grid;
    gap: var(--bx-space-1);
    min-width: 0;
    border-top: 1px solid var(--bx-border-divider);
    padding: var(--bx-space-3) var(--bx-space-4);
  }
  .history-mobile li p {
    color: var(--bx-text-secondary);
  }
  .history-item-title,
  .history-item-summary {
    justify-content: space-between;
  }
  .history-action,
  .history-action[href],
  .history-upload {
    min-height: var(--bx-size-touch);
  }
  .history-header,
  .history-footer {
    padding-inline: var(--bx-space-4);
  }
  :global(.import-task-drawer .el-drawer__header),
  :global(.import-task-drawer .el-drawer__body) {
    padding-inline: var(--bx-space-4);
  }
}
</style>
