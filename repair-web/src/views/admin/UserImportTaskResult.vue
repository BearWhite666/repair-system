<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { importProgress, importRows, type ImportRow, type Job } from '@/api/users'
import { importStatuses, isTerminalImport } from './userImportStatus'

const props = defineProps<{ job: Job; compact?: boolean; canOpenHistory?: boolean }>()
const emit = defineEmits<{ settled: [job: Job]; updated: [job: Job]; close: [] }>()
const active = ref(props.job)
const rows = ref<ImportRow[]>([])
const rowPage = ref(1)
const rowTotal = ref(0)
const failedOnly = ref(false)
const statusError = ref('')
const rowsError = ref('')
const loadingRows = ref(true)
const terminal = computed(() => isTerminalImport(active.value))
const percent = computed(() =>
  active.value.total ? Math.floor((active.value.processed * 100) / active.value.total) : 0,
)
const reasons: Record<string, string> = {
  COLUMN_COUNT: '列数不符合模板',
  REQUIRED_FIELD: '缺少必填值',
  FIELD_TOO_LONG: '字段超出长度限制',
  INVALID_ROLE: '角色无效',
  INVALID_PERSON_TYPE: '身份与角色不匹配',
  INVALID_START_YEAR: '入学或入职年份无效',
  INVALID_ORG_CODE: '四位组织代码无效或未启用',
  DUPLICATE_SOURCE_PERSON: '名册来源标识已存在，未覆盖账号',
  COLLEGE_SEQUENCE_EXHAUSTED: '所属学院的五位流水已用完',
}
let timer: number | undefined
let generation = 0
let rowsGeneration = 0
let settled = false

async function loadRows() {
  const request = ++rowsGeneration
  loadingRows.value = true
  rowsError.value = ''
  try {
    const result = await importRows(active.value.id, rowPage.value, failedOnly.value)
    if (request !== rowsGeneration) return
    rows.value = result.items
    rowTotal.value = result.total
  } catch {
    if (request === rowsGeneration) rowsError.value = '无法加载逐行结果，请重试。'
  } finally {
    if (request === rowsGeneration) loadingRows.value = false
  }
}

async function update(version: number) {
  try {
    const job = await importProgress(props.job.id)
    if (version !== generation) return
    active.value = job
    emit('updated', job)
    if (isTerminalImport(job)) {
      if (!settled) {
        settled = true
        emit('settled', job)
      }
      void loadRows()
    } else {
      timer = window.setTimeout(() => void update(version), 1200)
    }
  } catch {
    if (version === generation) statusError.value = '无法查询任务进度，请重试。'
  }
}

function retryStatus() {
  window.clearTimeout(timer)
  statusError.value = ''
  void update(++generation)
}

function filterRows() {
  rowPage.value = 1
  void loadRows()
}

onMounted(retryStatus)
onUnmounted(() => {
  window.clearTimeout(timer)
  generation++
  rowsGeneration++
})
</script>

<template>
  <section :class="{ 'task-drawer-content': !compact }">
    <h2 v-if="compact" class="text-lg font-semibold">导入结果</h2>
    <p role="status" :class="compact ? 'my-2' : 'task-status'">
      <template v-if="!compact"
        ><bdi class="task-number">{{ active.id }}</bdi> ·
      </template>
      <span :class="{ 'text-success-fg': active.status === 'COMPLETE' }">{{ importStatuses[active.status] }}</span> ·
      {{ active.processed }}/{{ active.total
      }}<template v-if="compact">
        · <span class="text-success-fg">成功 {{ active.success }}</span> · 失败 {{ active.failed }}
      </template>
    </p>
    <dl v-if="!compact" class="task-summary">
      <div>
        <dt><span class="text-success-fg">成功</span></dt>
        <dd class="text-success-fg">{{ active.success }}</dd>
      </div>
      <div>
        <dt>失败</dt>
        <dd :class="{ 'text-danger-fg': active.failed > 0 }">{{ active.failed }}</dd>
      </div>
      <div>
        <dt>未处理</dt>
        <dd>{{ active.unprocessed }}</dd>
      </div>
    </dl>
    <el-progress v-if="compact || !terminal" :percentage="percent" />
    <p v-if="active.status === 'INTERRUPTED'" class="task-notice mt-2">
      还有 {{ active.unprocessed }} 行未处理。<template v-if="active.traceId">错误编号：{{ active.traceId }}</template>
    </p>
    <p v-if="statusError" role="alert" class="mt-2">
      {{ statusError }} <el-button text @click="retryStatus">重试查询</el-button>
    </p>
    <template v-if="terminal">
      <RouterLink
        v-if="compact && canOpenHistory"
        class="all-import-records"
        to="/admin/users/import#import-history"
        @click="emit('close')"
      >
        查看全部记录 <Icon icon="ph:caret-right" aria-hidden="true" />
      </RouterLink>
      <p v-if="compact" class="my-2">仅重传修正后的失败行。新用户首次登录必须改密。</p>
      <p v-else-if="active.failed" class="task-notice">修正失败行后，仅重新导入这些行。</p>
      <div class="task-results-heading" :class="{ 'task-results-heading--compact': compact }">
        <h3 v-if="!compact">逐行结果</h3>
        <el-checkbox v-if="compact || active.failed" v-model="failedOnly" @change="filterRows">只看失败行</el-checkbox>
      </div>
      <p v-if="rowsError" role="alert">{{ rowsError }} <el-button text @click="loadRows">重试明细</el-button></p>
      <table class="import-results" :aria-busy="loadingRows">
        <thead>
          <tr>
            <th scope="col">行号</th>
            <th scope="col">状态</th>
            <th scope="col">结果详情</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in loadingRows || rowsError ? [] : rows" :key="row.line">
            <td>{{ row.line }}</td>
            <td
              :class="{
                'text-success-fg': row.status === 'SUCCESS',
                'text-danger-fg': !compact && row.status !== 'SUCCESS',
              }"
            >
              {{ row.status === 'SUCCESS' ? '成功' : '失败' }}
            </td>
            <td>{{ row.code ? reasons[row.code] || '请核对该行数据' : row.employeeNo || '—' }}</td>
          </tr>
          <tr v-if="loadingRows || (!rows.length && !rowsError)">
            <td colspan="3">
              <AppSkeleton v-if="loadingRows" variant="table" :columns="3" :rows="3" label="正在加载逐行结果…" />
              <span v-else>暂无记录</span>
            </td>
          </tr>
        </tbody>
      </table>
      <div class="pagination-bar">
        <span>共 {{ rowTotal }} 条</span>
        <el-pagination
          v-model:current-page="rowPage"
          :page-size="20"
          :total="rowTotal"
          layout="prev, pager, next"
          :pager-count="5"
          @current-change="loadRows"
        />
      </div>
    </template>
  </section>
</template>

<style scoped>
.all-import-records {
  display: inline-flex;
  min-height: var(--bx-size-touch);
  align-items: center;
  gap: var(--bx-space-1);
  color: var(--bx-color-link);
  font-size: var(--bx-text-14);
}
.all-import-records:hover {
  text-decoration: underline;
}
.all-import-records:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
.task-drawer-content {
  color: var(--bx-text-primary);
}
.task-status {
  color: var(--bx-text-secondary);
  overflow-wrap: anywhere;
}
.task-number {
  font-variant-numeric: tabular-nums;
}
.task-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--bx-space-2);
  margin-block: var(--bx-space-4);
}
.task-summary > div {
  min-width: 0;
  padding: var(--bx-space-3);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface-sunken);
}
.task-summary dt {
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-12);
}
.task-summary dd {
  margin-top: var(--bx-space-1);
  font-size: var(--bx-text-20);
  font-weight: var(--bx-font-semibold);
  overflow-wrap: anywhere;
}
.task-notice {
  margin-block: var(--bx-space-3);
  overflow-wrap: anywhere;
}
.task-drawer-content .task-notice {
  padding: var(--bx-space-3);
  border-radius: var(--bx-radius-control);
  color: var(--bx-color-warning-fg);
  background: var(--bx-color-warning-bg);
}
.task-results-heading {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: var(--bx-space-2);
}
.task-results-heading h3 {
  font-weight: var(--bx-font-semibold);
}
.import-results {
  width: 100%;
  table-layout: fixed;
  text-align: left;
}
.import-results th,
.import-results td {
  padding: var(--bx-space-2) var(--bx-space-compact);
  border-bottom: 1px solid var(--bx-border-divider);
  overflow-wrap: anywhere;
  vertical-align: top;
}
.import-results th {
  color: var(--bx-text-secondary);
}
.import-results th:nth-child(-n + 2) {
  width: 4.5rem;
}
.task-drawer-content .import-results th {
  background: var(--bx-color-surface-sunken);
}
.task-drawer-content .import-results th:nth-child(-n + 2) {
  width: var(--bx-space-16);
}
.pagination-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-2);
  margin-top: var(--bx-space-3);
  color: var(--bx-text-secondary);
}
.task-drawer-content .pagination-bar {
  justify-content: space-between;
}
</style>
