<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ref, watch } from 'vue'
import type { ApiError } from '@/api/http'
import { knowledgeApi, type KbImportResult } from '@/api/knowledge'
import AdminFileUpload from '@/components/AdminFileUpload.vue'
import AdminImportDialog from '@/components/AdminImportDialog.vue'

const props = defineProps<{ kind: 'faqs' }>()
const open = defineModel<boolean>({ required: true })
const emit = defineEmits<{ imported: [] }>()
const maxBytes = 2 * 1024 * 1024
// The import service validates this exact order for both files and CSV exports.
const csvHeader =
  'id,expectedRevision,title,answer,primaryCategoryId,sortOrder,keywords,sourceReference,verificationNote'
const selected = ref<File>()
const result = ref<KbImportResult>()
const error = ref('')
const sending = ref(false)

function reset() {
  selected.value = undefined
  result.value = undefined
  error.value = ''
}

watch(open, (visible) => {
  if (visible && !sending.value) reset()
})
watch(
  () => props.kind,
  () => {
    if (!sending.value) reset()
  },
)

function setFile(file: File) {
  reset()
  if (!/\.(csv|md)$/i.test(file.name) || file.size === 0 || file.size > maxBytes) {
    error.value = '请选择非空且不超过 2 MiB 的 CSV 或 Markdown 文件。'
    return
  }
  selected.value = file
}

function downloadTemplate() {
  const url = URL.createObjectURL(new Blob(['\uFEFF' + csvHeader + '\r\n'], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = '知识库导入模板.csv'
  link.click()
  window.setTimeout(() => URL.revokeObjectURL(url), 1000)
}

async function submit() {
  if (!selected.value || sending.value) return
  const kind = props.kind
  sending.value = true
  error.value = ''
  try {
    const imported = await knowledgeApi.importFile(kind, selected.value)
    if (kind !== props.kind || !open.value) return
    selected.value = undefined
    result.value = imported
    if (imported.saved > 0) emit('imported')
  } catch (issue) {
    if (kind !== props.kind || !open.value) return
    const problem = issue as ApiError | undefined
    error.value = problem?.message || '导入失败，请重试。'
    if (problem?.traceId) error.value += '（错误编号：' + problem.traceId + '）'
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <AdminImportDialog v-model="open" title="导入常见问题" subtitle="导入仅创建草稿，不会直接发布" :busy="sending">
    <form class="grid min-w-0 gap-3" @submit.prevent="submit">
      <AdminFileUpload
        v-if="!result"
        :file="selected"
        accept=".csv,.md,text/csv,text/markdown"
        input-label="选择 CSV 或 Markdown"
        help="CSV 或 Markdown · UTF-8 · 最大 2 MiB"
        :file-icon="selected?.name.toLowerCase().endsWith('.md') ? 'ph:clipboard-text' : 'ph:file-csv'"
        :disabled="sending"
        :error="error"
        @select="setFile"
      />
      <div v-else class="grid min-w-0 gap-3" role="status">
        <strong class="text-body font-semibold text-ink">
          已保存 {{ result.saved }} / {{ result.total }} 条草稿
        </strong>
        <div v-if="result.issues.length">
          <p class="text-body-sm text-ink-secondary">请修正失败的记录，再单独导入。</p>
          <ul
            class="max-h-40 overflow-y-auto break-words rounded-control border border-line-divider"
            aria-label="导入失败记录"
          >
            <li
              v-for="(issue, index) in result.issues"
              :key="index"
              class="border-b border-line-divider p-3 last:border-0"
            >
              <strong>第 {{ issue.row }} 行</strong>
              <span v-if="issue.field && issue.field !== 'record'"> · {{ issue.field }}</span
              >：{{ issue.message }}
            </li>
          </ul>
        </div>
      </div>
      <div class="user-footer flex flex-wrap items-center gap-2 border-t border-line-divider pt-4">
        <button
          v-if="!result"
          type="button"
          class="mr-auto flex items-center gap-1 text-link"
          @click="downloadTemplate"
        >
          <Icon icon="ph:download-simple" aria-hidden="true" />下载 CSV 模板
        </button>
        <template v-if="result">
          <el-button v-if="result.issues.length" plain class="ml-auto" @click="reset">选择新文件</el-button>
          <el-button type="primary" :class="{ 'ml-auto': !result.issues.length }" @click="open = false">完成</el-button>
        </template>
        <template v-else>
          <el-button plain class="import-cancel" :disabled="sending" @click="open = false">取消</el-button>
          <el-button type="primary" native-type="submit" :disabled="!selected" :loading="sending">导入草稿</el-button>
        </template>
      </div>
    </form>
  </AdminImportDialog>
</template>
