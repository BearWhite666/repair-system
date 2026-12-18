<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { importJobs, importProgress, importRows, submitImport, type ImportRow, type Job } from '@/api/users'

const template = 'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey'
const maxBytes = 2 * 1024 * 1024
const statuses: Record<Job['status'], string> = {
  QUEUED: '排队中',
  RUNNING: '导入中',
  COMPLETE: '处理完成',
  INTERRUPTED: '处理已中断',
}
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
const selected = ref<File>()
const dragging = ref(false)
const fileInput = ref<HTMLInputElement>()
const active = ref<Job>()
const history = ref<Job[]>([])
const rows = ref<ImportRow[]>([])
const jobPage = ref(1)
const jobTotal = ref(0)
const rowPage = ref(1)
const rowTotal = ref(0)
const failedOnly = ref(false)
const sending = ref(false)
const loadingHistory = ref(false)
const error = ref('')
const historyError = ref('')
const statusError = ref('')
let retryKey: string | undefined
let timer: number | undefined
let generation = 0
let rowGeneration = 0
let historyGeneration = 0
const percent = computed(() =>
  active.value?.total ? Math.floor((active.value.processed * 100) / active.value.total) : 0,
)

function message(issue: unknown) {
  return issue instanceof Error ? issue.message : '操作失败，请重试'
}

function selectFile(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  setFile(file)
}

function onDrop(event: DragEvent) {
  dragging.value = false
  if (!sending.value) setFile(event.dataTransfer?.files[0])
}

function setFile(file?: File) {
  selected.value = undefined
  retryKey = undefined
  error.value = ''
  if (!file) return
  if (!file.name.toLowerCase().endsWith('.csv') || !file.size || file.size > maxBytes) {
    error.value = '请选择非空、大小不超过 2 MiB 的 CSV 文件'
    if (fileInput.value) fileInput.value.value = ''
    return
  }
  selected.value = file
  retryKey = [...crypto.getRandomValues(new Uint8Array(16))].map((v) => v.toString(16).padStart(2, '0')).join('')
}

function downloadTemplate() {
  const url = URL.createObjectURL(new Blob(['\uFEFF' + template + '\r\n'], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = '用户导入模板.csv'
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

async function loadHistory() {
  const request = ++historyGeneration
  loadingHistory.value = true
  historyError.value = ''
  try {
    const result = await importJobs(jobPage.value)
    if (request !== historyGeneration) return
    history.value = result.items
    jobTotal.value = result.total
  } catch (issue) {
    if (request === historyGeneration) historyError.value = message(issue)
  } finally {
    if (request === historyGeneration) loadingHistory.value = false
  }
}

async function loadRows(id: string) {
  const request = ++rowGeneration
  const result = await importRows(id, rowPage.value, failedOnly.value)
  if (request === rowGeneration && active.value?.id === id) {
    rows.value = result.items
    rowTotal.value = result.total
  }
}

async function update(id: string, version: number) {
  try {
    const job = await importProgress(id)
    if (version !== generation) return
    active.value = job
    statusError.value = ''
    if (job.status === 'COMPLETE' || job.status === 'INTERRUPTED') {
      await loadRows(id)
      await loadHistory()
      return
    }
    timer = window.setTimeout(() => void update(id, version), 1200)
  } catch (issue) {
    if (version === generation) statusError.value = message(issue)
  }
}

function open(job: Job) {
  window.clearTimeout(timer)
  active.value = job
  rows.value = []
  rowTotal.value = 0
  rowPage.value = 1
  statusError.value = ''
  void update(job.id, ++generation)
}

async function changeRows(resetPage = false) {
  if (!active.value) return
  if (resetPage) rowPage.value = 1
  try {
    await loadRows(active.value.id)
  } catch (issue) {
    statusError.value = message(issue)
  }
}

async function submit() {
  if (!selected.value || !retryKey || sending.value) return
  sending.value = true
  error.value = ''
  try {
    const job = await submitImport(selected.value, retryKey)
    selected.value = undefined
    if (fileInput.value) fileInput.value.value = ''
    retryKey = undefined
    jobPage.value = 1
    open(job)
    await loadHistory()
  } catch (issue) {
    error.value = message(issue)
  } finally {
    sending.value = false
  }
}

onMounted(loadHistory)
onUnmounted(() => {
  window.clearTimeout(timer)
  generation++
})
</script>

<template>
  <main class="flex w-full min-w-0 flex-col gap-4 p-4 md:p-6">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="text-2xl font-semibold">导入用户</h1>
        <p class="mt-1">上传一份 CSV，后台处理全部记录。</p>
      </div>
      <RouterLink class="underline" to="/admin/users">返回用户管理</RouterLink>
    </header>
    <el-card shadow="never" class="!rounded-lg !border-line">
      <form class="grid gap-3" @submit.prevent="submit">
        <p>文件上限 2 MiB，不限人数。填写身份、入学或入职年份及学校提供的四位组织代码，不填学号、工号或密码。</p>
        <div><el-button size="large" @click="downloadTemplate">下载 CSV 模板</el-button></div>
        <label
          class="csv-upload"
          :class="{ 'is-dragging': dragging, 'is-invalid': error, 'is-disabled': sending }"
          @dragover.prevent="dragging = !sending"
          @dragleave="dragging = false"
          @drop.prevent="onDrop"
        >
          <input
            ref="fileInput"
            type="file"
            accept=".csv,text/csv"
            aria-label="选择 CSV"
            :aria-describedby="error ? 'csv-help csv-error' : 'csv-help'"
            :aria-invalid="Boolean(error)"
            :disabled="sending"
            @change="selectFile"
          />
          <Icon icon="ph:upload-simple" aria-hidden="true" />
          <strong>{{ selected ? '更换 CSV 文件' : '选择 CSV 文件' }}</strong>
          <span id="csv-help">{{ selected?.name || '也可以拖到这里，单个文件不超过 2 MiB' }}</span>
        </label>
        <p v-if="error" id="csv-error" class="csv-error" role="alert">{{ error }}</p>
        <div>
          <el-button size="large" type="primary" native-type="submit" :disabled="!selected" :loading="sending"
            >开始导入</el-button
          >
        </div>
      </form>
    </el-card>
    <el-card v-if="active" shadow="never" class="!rounded-lg !border-line">
      <h2 class="text-lg font-semibold">导入结果</h2>
      <p role="status" class="my-2">
        {{ statuses[active.status] }} · {{ active.processed }}/{{ active.total }} · 成功 {{ active.success }} · 失败
        {{ active.failed }}
      </p>
      <el-progress :percentage="percent" />
      <p v-if="active.status === 'INTERRUPTED'" class="mt-2">
        还有 {{ active.unprocessed }} 行未处理。错误编号：{{ active.traceId }}
      </p>
      <p v-if="statusError" role="alert" class="mt-2">
        {{ statusError }} <el-button text @click="open(active)">重试查询</el-button>
      </p>
      <template v-if="active.status === 'COMPLETE' || active.status === 'INTERRUPTED'">
        <p class="my-2">仅重传修正后的失败行。新用户首次登录必须改密。</p>
        <el-checkbox v-model="failedOnly" @change="changeRows(true)">只看失败行</el-checkbox>
        <table class="import-results">
          <thead>
            <tr>
              <th scope="col">行号</th>
              <th scope="col">状态</th>
              <th scope="col">结果详情</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in rows" :key="row.line">
              <td>{{ row.line }}</td>
              <td>{{ row.status === 'SUCCESS' ? '成功' : '失败' }}</td>
              <td>
                {{ row.code ? reasons[row.code] || '请核对该行数据' : row.employeeNo || '—' }}
              </td>
            </tr>
            <tr v-if="!rows.length">
              <td colspan="3">暂无记录</td>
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
            @current-change="changeRows()"
          />
        </div>
      </template>
    </el-card>
    <el-card shadow="never" class="!rounded-lg !border-line">
      <h2 class="text-lg font-semibold">我的导入记录</h2>
      <p v-if="historyError" role="alert">{{ historyError }} <el-button text @click="loadHistory">重试</el-button></p>
      <div class="hidden overflow-x-auto md:block">
        <el-table
          v-loading="loadingHistory"
          :data="history"
          row-key="id"
          :aria-busy="loadingHistory"
          :empty-text="loadingHistory ? '正在加载导入记录…' : '暂无导入记录'"
        >
          <el-table-column label="任务" min-width="78"
            ><template #default="{ row }">{{ row.id.slice(0, 8) }}</template></el-table-column
          >
          <el-table-column label="状态" min-width="72"
            ><template #default="{ row }">{{ statuses[row.status as Job['status']] }}</template></el-table-column
          >
          <el-table-column label="进度" min-width="72"
            ><template #default="{ row }">{{ row.processed }}/{{ row.total }}</template></el-table-column
          >
          <el-table-column label="操作" min-width="72"
            ><template #default="{ row }"
              ><el-button text @click="open(row)">查看结果</el-button></template
            ></el-table-column
          >
        </el-table>
      </div>
      <div class="md:hidden">
        <p v-if="loadingHistory && !history.length" class="mt-3" role="status">正在加载导入记录…</p>
        <p v-else-if="!history.length && !historyError" class="mt-3">暂无导入记录</p>
        <ul v-else-if="history.length" class="import-history-list" aria-label="导入记录">
          <li v-for="item in history" :key="item.id">
            <div class="history-heading">
              <strong
                >任务 <bdi>{{ item.id.slice(0, 8) }}</bdi></strong
              >
              <span>{{ statuses[item.status] }}</span>
            </div>
            <div class="history-action">
              <span>进度 {{ item.processed }}/{{ item.total }}</span>
              <el-button @click="open(item)">查看结果</el-button>
            </div>
          </li>
        </ul>
      </div>
      <div class="pagination-bar">
        <span>共 {{ jobTotal }} 条</span>
        <el-pagination
          v-model:current-page="jobPage"
          :page-size="20"
          :total="jobTotal"
          layout="prev, pager, next"
          :pager-count="5"
          @current-change="loadHistory"
        />
      </div>
    </el-card>
  </main>
</template>

<style scoped>
.csv-upload {
  position: relative;
  display: grid;
  min-height: 120px;
  place-content: center;
  justify-items: center;
  gap: var(--bx-space-1);
  padding: var(--bx-space-3);
  border: 1px dashed var(--bx-border-input);
  border-radius: var(--bx-radius-lg);
  background: var(--bx-color-bg);
  color: var(--bx-text-secondary);
  text-align: center;
  overflow-wrap: anywhere;
}
.csv-upload svg {
  width: 24px;
  height: 24px;
}
.csv-upload span {
  font-size: var(--bx-text-12);
}
.csv-upload input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}
.csv-upload:focus-within {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
.csv-upload:hover {
  border-color: var(--bx-border-input-hover);
}
.csv-upload.is-dragging {
  border-color: var(--bx-border-focus);
  background: var(--bx-color-primary-subtle);
}
.csv-upload.is-disabled {
  border-color: var(--bx-border-default);
  background: var(--bx-color-surface-sunken);
  color: var(--bx-text-disabled);
}
.csv-upload.is-disabled input {
  cursor: not-allowed;
}
.csv-upload.is-invalid {
  border-color: var(--bx-border-danger);
}
.csv-error {
  color: var(--bx-color-danger-fg);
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
.import-history-list {
  margin-top: var(--bx-space-3);
}
.import-history-list li {
  border-top: 1px solid var(--bx-border-divider);
  padding: var(--bx-space-2) 0;
}
.import-history-list li:last-child {
  border-bottom: 1px solid var(--bx-border-divider);
}
.history-heading,
.history-action {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--bx-space-1) var(--bx-space-2);
}
.history-heading bdi {
  white-space: nowrap;
}
.history-action {
  color: var(--bx-text-secondary);
}
.history-action :deep(.el-button) {
  min-height: 44px;
}
.pagination-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-2);
  margin-top: var(--bx-space-3);
  color: var(--bx-text-secondary);
}
</style>
