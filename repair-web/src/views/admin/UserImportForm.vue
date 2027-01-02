<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ref } from 'vue'
import AdminFileUpload from '@/components/AdminFileUpload.vue'
import { submitImport, type Job } from '@/api/users'
import UserImportTaskResult from './UserImportTaskResult.vue'

const emit = defineEmits<{ close: []; busy: [value: boolean]; submitted: [job: Job]; settled: [job: Job] }>()
const checked = ref(false)
const csvColumns: Record<string, string> = {
  username: '用户名',
  displayName: '姓名',
  personType: '身份类型',
  startYear: '入学或入职年份',
  orgCode: '组织代码',
  phone: '电话',
  building: '楼栋',
  role: '角色',
  sourcePersonKey: '名册来源标识',
}
const template = Object.keys(csvColumns).join(',')
const maxBytes = 2 * 1024 * 1024
const selected = ref<File>()
const active = ref<Job>()
const sending = ref(false)
const error = ref('')
let retryKey: string | undefined
function message(issue: unknown) {
  return issue instanceof Error ? issue.message : '操作失败，请重试'
}

const rowCount = ref<number>()

// Count CSV records, not physical lines: a quoted field can include line breaks.
function countRecords(body: string) {
  let total = 0
  let quoted = false
  let hasContent = false
  let fieldStart = true
  for (let index = 0; index < body.length; index++) {
    const ch = body[index]
    if (ch === '"' && (quoted || fieldStart)) {
      if (quoted && body[index + 1] === '"') index++
      else quoted = !quoted
      hasContent = true
      fieldStart = false
    } else if (!quoted && (ch === '\n' || ch === '\r')) {
      if (hasContent) total++
      hasContent = false
      fieldStart = true
    } else if (!quoted && ch === ',') {
      fieldStart = true
      hasContent = true
    } else if (!/\s/.test(ch)) {
      hasContent = true
      fieldStart = false
    }
  }
  return quoted ? undefined : total + Number(hasContent)
}

async function setFile(file?: File) {
  rowCount.value = undefined
  checked.value = false
  selected.value = undefined
  retryKey = undefined
  error.value = ''
  if (!file) return
  if (!file.name.toLowerCase().endsWith('.csv') || !file.size || file.size > maxBytes) {
    error.value = '请选择非空、大小不超过 2 MiB 的 CSV 文件'
    return
  }
  selected.value = file
  try {
    const text = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())
    if (selected.value !== file) return
    const [first, ...rest] = text.split(/\r\n|\n|\r/)
    const fields = first.split(',').map((field) => field.replace(/^"|"$/g, ''))
    if (fields.join(',') !== template) {
      const missing = template.split(',').filter((k) => !fields.includes(k))
      if (missing.length > 2) error.value = '首行缺少 ' + missing.length + ' 列，请下载模板后重新填写。'
      else if (missing.length)
        error.value = '首行缺少' + missing.map((key) => '「' + csvColumns[key] + '」').join('、') + '列，请按模板补齐。'
      else error.value = '首行列顺序与模板不一致，请按模板调整。'
      return
    }
    if (!rest.some((line) => line.trim())) {
      error.value = '文件里只有表头，请添加用户后重新选择'
      return
    }
    rowCount.value = countRecords(rest.join('\n'))
    checked.value = true
  } catch {
    if (selected.value === file) error.value = '无法读取文件，请另存为 UTF-8 CSV 后重试'
    return
  }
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

async function submit() {
  if (!selected.value || !checked.value || !retryKey || sending.value) return
  sending.value = true
  emit('busy', true)
  error.value = ''
  try {
    const job = await submitImport(selected.value, retryKey)
    selected.value = undefined
    checked.value = false
    rowCount.value = undefined
    retryKey = undefined
    active.value = job
    emit('submitted', job)
  } catch (issue) {
    error.value = message(issue)
  } finally {
    sending.value = false
    emit('busy', false)
  }
}
</script>

<template>
  <div class="embedded flex w-full min-w-0 flex-col gap-4">
    <el-card v-if="!active" shadow="never" class="upload-card !rounded-table !border-line">
      <form class="grid gap-3" @submit.prevent="submit">
        <AdminFileUpload
          :file="selected"
          accept=".csv,text/csv"
          input-label="选择 CSV"
          help="CSV 格式 · UTF-8 编码 · 最大 2 MiB"
          :disabled="sending"
          :error="error"
          @select="setFile"
        />
        <div
          v-if="!error && selected && checked"
          role="status"
          class="rounded-control bg-success-bg p-3 text-body-sm text-success-fg"
        >
          <strong>{{ rowCount === undefined ? '表头初检通过' : '检测到 ' + rowCount + ' 条记录' }}</strong>
          <p>提交后由系统逐条校验，最终人数以导入结果为准。</p>
        </div>
        <div class="user-footer flex flex-wrap items-center gap-2 border-t border-line-divider pt-4">
          <button type="button" class="mr-auto flex items-center gap-1 text-link" @click="downloadTemplate">
            <Icon icon="ph:download-simple" />下载模板
          </button>
          <el-button plain class="import-cancel" :disabled="sending" @click="emit('close')">取消</el-button>
          <el-button type="primary" native-type="submit" :disabled="!selected || !checked" :loading="sending">{{
            checked && rowCount ? '导入 ' + rowCount + ' 条' : '确认导入'
          }}</el-button>
        </div>
      </form>
    </el-card>
    <el-card v-else shadow="never" class="!rounded-table !border-line">
      <UserImportTaskResult
        :job="active"
        compact
        :can-open-history="!sending"
        @settled="emit('settled', $event)"
        @close="emit('close')"
      />
    </el-card>
  </div>
</template>

<style scoped>
.embedded .upload-card {
  border: 0;
  background: transparent;
}
.embedded .upload-card :deep(.el-card__body) {
  padding: 0;
}
</style>
