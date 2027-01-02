<script setup lang="ts">
import { computed, h, nextTick, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import {
  faqApi,
  faqRiskNotice,
  knowledgeApi,
  type DraftInput,
  type KbDetail,
  type FaqDetail,
  type KbItem,
  type KbVersion,
  type KnowledgeKind,
  type Page,
} from '@/api/knowledge'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { Icon } from '@iconify/vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import type { CategoryOption } from '@/types/category'
import KnowledgeOperations from './KnowledgeOperations.vue'
import KnowledgeTransferDialog from './KnowledgeTransferDialog.vue'

const indexOpen = ref(false)
const kind: KnowledgeKind = 'faqs'
const categories = ref<CategoryOption[]>([])
const filters = reactive({ q: '', categoryId: '', status: '' })
const page = ref(1)
const pageSize = ref(20)
const pageSizes = [20, 50, 100].map((value) => ({ value, label: `${value} 条/页` }))
const categoryFilters = computed(() => [
  { value: '', label: '全部分类' },
  ...categories.value.map((c) => ({ value: c.id, label: c.name })),
])
const statusFilters = computed(() => [
  { value: '', label: '全部状态' },
  ...['DRAFT', 'PUBLISHED', 'DISABLED'].map((value) => ({ value, label: statusName(value) })),
])
const listing = ref<Page<KbItem>>()
const detail = ref<KbDetail>()
const history = ref<KbVersion[]>([])
const loading = ref(false)
const detailLoading = ref(false)
const busy = ref(false)
const editing = ref(false)
const preview = ref(false)
const listError = ref('')
const detailError = ref('')
const categoryError = ref('')
type FormDraft = DraftInput & { answer: string }
const form = ref<FormDraft>(emptyInput())
const keywords = ref('')
const importOpen = ref(false)
const selectedRow = ref<KbItem>()
const selectedIds = ref<string[]>([])
const selectedEntries = computed(() => (listing.value?.items ?? []).filter((row) => selectedIds.value.includes(row.id)))
const isEnabled = (row: KbItem) => row.status === 'PUBLISHED' && row.activeVersion !== null
const isDisabled = (row: KbItem) => row.status === 'DISABLED' && row.activeVersion === null
const enabledEntries = computed(() => selectedEntries.value.filter(isEnabled))
const disabledEntries = computed(() => selectedEntries.value.filter(isDisabled))
const allSelected = computed(
  () => !!listing.value?.items.length && selectedEntries.value.length === listing.value.items.length,
)
let disposed = false

function clearSelection() {
  selectedIds.value = []
}
function selectAll(checked: boolean | string | number) {
  if (busy.value || loading.value || editing.value) return
  selectedIds.value = checked ? (listing.value?.items ?? []).map((row) => row.id) : []
}
function toggleSelected(row: KbItem, checked: boolean | string | number) {
  if (busy.value || loading.value || editing.value) return
  if (checked) {
    if (!selectedIds.value.includes(row.id)) selectedIds.value = [...selectedIds.value, row.id]
  } else selectedIds.value = selectedIds.value.filter((id) => id !== row.id)
}

const mobileDetail = ref(false)
const detailHeading = ref<HTMLElement>()
const listHeading = ref<HTMLElement>()
let previousRowButton: HTMLElement | undefined
const publicContent = ref<FaqDetail>()
const publicLoading = ref(false)
const publicContentError = ref(false)
const historyLoading = ref(false)
const historyError = ref('')
const previewTitle = ref('')
const previewEdition = ref('')
const previewData = ref<DraftInput>()
const previewAnswer = ref('')
const previewNotice = ref('')
const previewLoading = ref(false)
const previewError = ref(false)
const previewWarning = ref('')
let previewRequest: AbortController | undefined
let previewSequence = 0
async function openPreview(version?: KbVersion) {
  previewRequest?.abort()
  const request = new AbortController()
  previewRequest = request
  const sequence = ++previewSequence
  const candidate = version ?? payload()
  const current = !!version && version.version === detail.value?.published?.version
  const draft = !version || version.version === detail.value?.draft?.version
  previewTitle.value = current ? '当前发布内容预览' : draft ? '草稿预览' : '历史版本预览'
  previewEdition.value = !version
    ? '当前编辑草稿'
    : (current ? '当前发布 v' : draft ? '草稿 v' : '历史版本 v') + version.version
  const isCurrent = () => !request.signal.aborted && sequence === previewSequence
  previewError.value = false
  previewWarning.value = ''
  previewData.value = candidate
  previewAnswer.value = ''
  previewNotice.value = ''
  previewLoading.value = true
  preview.value = true
  try {
    const entry = detail.value?.entry
    if (current && version && entry) {
      const content = await readPublicContent(entry.id, version.version, request.signal)
      if (!isCurrent()) return
      previewNotice.value = faqRiskNotice(content.notice)
      previewAnswer.value = previewNotice.value ? '' : (content.answer ?? '')
      return
    }
    previewAnswer.value = candidate.answer ?? ''
    if (!candidate.approved) previewWarning.value = '草稿尚未核验。'
  } catch {
    if (isCurrent()) previewError.value = true
  } finally {
    if (isCurrent()) previewLoading.value = false
  }
}
const statusNames: Record<string, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  DISABLED: '已停用',
  PENDING: '待同步',
  SYNCED: '已同步',
  FAILED: '同步失败',
}
const maxAnswerLength = 2000
const answerLength = computed(() => Array.from(form.value.answer).length)
const categoryName = (id?: string | null) =>
  categories.value.find((c) => c.id === id)?.name ?? (id ? '分类不可用（' + id + '）' : '未指定分类')
const statusName = (value: string) => statusNames[value] ?? value
const displayVersion = computed(() => detail.value?.published ?? detail.value?.draft ?? history.value[0])
const publicNotice = computed(() => faqRiskNotice(publicContent.value?.notice))
const publicAnswer = computed(() => (publicNotice.value ? '' : (publicContent.value?.answer ?? '')))
const statusType = (status: string) => (status === 'PUBLISHED' ? 'success' : status === 'DRAFT' ? 'warning' : 'info')
const dateLabel = (iso: string) => new Date(iso).toLocaleString('zh-CN', { dateStyle: 'short', timeStyle: 'short' })
const canUseMore = computed(() => !!detail.value && (!!detail.value.draft || detail.value.entry.status === 'PUBLISHED'))

let listRequest: AbortController | undefined
let searchTimer: ReturnType<typeof setTimeout> | undefined
let composing = false
let detailRequest: AbortController | undefined
let publicRequest: AbortController | undefined
let historyRequest: AbortController | undefined

function emptyInput(): FormDraft {
  return {
    title: '',
    primaryCategoryId: '',
    sortOrder: 0,
    keywords: [],
    answer: '',
    sourceReference: '',
    verificationNote: '',
    approved: false,
  }
}
function explain(cause: unknown) {
  const error = cause as Partial<ApiError> | undefined
  return (error?.message || '操作失败，请重试。') + (error?.traceId ? ' · 追踪号：' + error.traceId : '')
}
function resetEditor() {
  form.value = emptyInput()
  keywords.value = ''
  editing.value = false
  closePreview()
}
async function loadCategories() {
  categoryError.value = ''
  try {
    categories.value = await categoryApi.options()
  } catch (cause) {
    categoryError.value = explain(cause)
  }
}
async function loadList(): Promise<Page<KbItem> | undefined> {
  clearSelection()
  listRequest?.abort()
  const request = new AbortController()
  listRequest = request
  loading.value = true
  listError.value = ''
  try {
    const requestedPage = page.value
    const requestedSize = pageSize.value
    const result = await knowledgeApi.page(
      kind,
      {
        page: requestedPage,
        size: requestedSize,
        q: filters.q.trim() || undefined,
        status: filters.status || undefined,
        categoryId: filters.categoryId || undefined,
      },
      request.signal,
    )
    if (request.signal.aborted) return
    const lastPage = Math.max(1, Math.ceil(result.total / requestedSize))
    if (requestedPage > lastPage) {
      page.value = lastPage
      return loadList()
    }
    listing.value = result
    return result
  } catch (cause) {
    if (!request.signal.aborted) {
      listing.value = undefined
      listError.value = explain(cause)
    }
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}
function search() {
  clearTimeout(searchTimer)
  searchTimer = undefined
  page.value = 1
  void loadList()
}
function scheduleSearch() {
  if (composing) return
  clearSelection()
  clearTimeout(searchTimer)
  listRequest?.abort()
  loading.value = true
  page.value = 1
  searchTimer = setTimeout(search, 300)
}
function finishComposition() {
  composing = false
  scheduleSearch()
}
function paginate(value: number) {
  if (searchTimer) {
    search()
    return
  }
  page.value = value
  void loadList()
}
function closePreview() {
  preview.value = false
  previewSequence++
  previewRequest?.abort()
}
function clearDetail() {
  detailRequest?.abort()
  publicRequest?.abort()
  historyRequest?.abort()
  detailLoading.value = false
  publicLoading.value = false
  historyLoading.value = false
  detail.value = undefined
  history.value = []
  publicContent.value = undefined
  detailError.value = ''
  publicContentError.value = false
  historyError.value = ''
}
function showDetailOnMobile() {
  mobileDetail.value = true
  void nextTick(() => {
    if (window.matchMedia('(max-width: 1023px)').matches) detailHeading.value?.focus()
  })
}
function returnToList() {
  resetEditor()
  mobileDetail.value = false
  if (!detail.value) {
    clearDetail()
    selectedRow.value = undefined
  }
  void nextTick(() => {
    if (previousRowButton?.isConnected) previousRowButton.focus()
    else listHeading.value?.focus()
  })
}
function cancelEditing() {
  if (detail.value) resetEditor()
  else returnToList()
}
async function readPublicContent(id: string, version: number, signal: AbortSignal) {
  const content = await faqApi.detail(id, crypto.randomUUID(), signal)
  if (content.version !== version) throw new Error('Published FAQ version changed')
  return content
}
async function loadPublicContent() {
  publicRequest?.abort()
  const item = detail.value
  publicContent.value = undefined
  publicContentError.value = false
  publicLoading.value = false
  if (!item?.published) return
  const request = new AbortController()
  publicRequest = request
  publicLoading.value = true
  try {
    const content = await readPublicContent(item.entry.id, item.published.version, request.signal)
    if (!request.signal.aborted) publicContent.value = content
  } catch {
    if (!request.signal.aborted) publicContentError.value = true
  } finally {
    if (!request.signal.aborted) publicLoading.value = false
  }
}
async function loadHistory() {
  historyRequest?.abort()
  const item = detail.value
  if (!item) return
  const request = new AbortController()
  historyRequest = request
  history.value = []
  historyError.value = ''
  historyLoading.value = true
  try {
    const versions = await knowledgeApi.versions(kind, item.entry.id, request.signal)
    if (!request.signal.aborted) history.value = versions
  } catch (cause) {
    if (!request.signal.aborted) historyError.value = explain(cause)
  } finally {
    if (!request.signal.aborted) historyLoading.value = false
  }
}
async function select(row: KbItem, origin?: Event) {
  if (busy.value) return
  if (origin?.currentTarget instanceof HTMLElement) previousRowButton = origin.currentTarget
  await loadDetail(row, true)
}
async function loadDetail(row: KbItem, reveal: boolean) {
  clearDetail()
  const request = new AbortController()
  detailRequest = request
  selectedRow.value = row
  resetEditor()
  if (reveal) showDetailOnMobile()
  detailLoading.value = true
  try {
    const item = await knowledgeApi.detail(kind, row.id, request.signal)
    if (request.signal.aborted) return
    detail.value = item
    void loadPublicContent()
    void loadHistory()
  } catch (cause) {
    if (!request.signal.aborted) detailError.value = explain(cause)
  } finally {
    if (!request.signal.aborted) detailLoading.value = false
  }
}
function useMore(command: string) {
  if (command === 'publish') void move('publish')
  else if (command === 'disable') void move('disable')
  else if (command === 'remove') void remove()
}
function startNew() {
  if (busy.value) return
  clearSelection()
  clearDetail()
  selectedRow.value = undefined
  previousRowButton = undefined
  resetEditor()
  editing.value = true
  showDetailOnMobile()
}
function startEdit() {
  if (!detail.value || busy.value) return
  const base = detail.value.draft ?? detail.value.published ?? history.value[0]
  if (!base) return
  clearSelection()
  form.value = {
    ...emptyInput(),
    ...base,
    keywords: [...base.keywords],
    answer: base.answer ?? '',
  }
  keywords.value = form.value.keywords.join('、')
  editing.value = true
}
function tokens(input: string) {
  return [
    ...new Set(
      input
        .split(/[、,，;；\n]/)
        .map((s) => s.trim())
        .filter(Boolean),
    ),
  ]
}
function payload(): DraftInput {
  const f = form.value
  return {
    title: f.title.trim(),
    primaryCategoryId: f.primaryCategoryId,
    sortOrder: f.sortOrder,
    keywords: tokens(keywords.value),
    answer: f.answer.trim() || null,
    sourceReference: f.sourceReference.trim(),
    verificationNote: f.verificationNote.trim(),
    approved: f.approved,
  }
}
async function refreshAfter(item: KbDetail) {
  detail.value = item
  selectedRow.value = item.entry
  resetEditor()
  await Promise.all([loadList(), loadPublicContent(), loadHistory()])
}
async function save() {
  if (busy.value) return
  if (answerLength.value > maxAnswerLength) {
    ElMessage.warning('解决说明最多 2000 字符。')
    return
  }
  const input = payload()
  if (!input.title || !input.primaryCategoryId || !input.sourceReference || !input.verificationNote) {
    ElMessage.warning('请填写名称、故障分类、来源和核验说明。')
    return
  }
  busy.value = true
  try {
    const item = await knowledgeApi.save(kind, input, detail.value?.entry)
    ElMessage.success('草稿已保存。')
    await refreshAfter(item)
  } catch (cause) {
    ElMessage.error(explain(cause))
  } finally {
    busy.value = false
  }
}
async function move(operation: 'publish' | 'disable' | 'restore', sourceVersion?: number) {
  const entry = detail.value?.entry
  if (!entry || busy.value) return
  if (operation === 'publish' && (!detail.value?.draft?.answer?.trim() || !detail.value.draft.approved)) {
    ElMessage.warning('请填写并核验解决说明后再发布。')
    return
  }
  const label = { publish: '发布', disable: '停用', restore: '恢复发布历史版本' }[operation]
  try {
    await ElMessageBox.confirm(
      operation === 'disable'
        ? '停用后用户将不再看到该内容，历史统计保留。'
        : '系统将重新校验来源、分类、解决说明及安全边界。',
      label + '确认',
      { confirmButtonText: label, cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  if (detail.value?.entry.id !== entry.id || detail.value.entry.revision !== entry.revision || busy.value) return
  busy.value = true
  try {
    const item = await knowledgeApi.move(kind, entry, operation, sourceVersion)
    ElMessage.success({ publish: '已发布。', disable: '已停用。', restore: '已恢复旧版。' }[operation])
    await refreshAfter(item)
  } catch (cause) {
    ElMessage.error(explain(cause))
  } finally {
    busy.value = false
  }
}
async function remove() {
  const entry = detail.value?.entry
  if (!entry || busy.value) return
  try {
    await ElMessageBox.confirm('仅从未发布且未被引用的草稿可以删除。', '删除草稿', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  if (detail.value?.entry.id !== entry.id || detail.value.entry.revision !== entry.revision || busy.value) return
  busy.value = true
  try {
    await knowledgeApi.remove(kind, entry)
    clearDetail()
    selectedRow.value = undefined
    previousRowButton = undefined
    returnToList()
    ElMessage.success('草稿已删除。')
    await loadList()
  } catch (cause) {
    ElMessage.error(explain(cause))
  } finally {
    busy.value = false
  }
}
async function refreshSelection() {
  const row = selectedRow.value
  const result = await loadList()
  if (!row) return
  const refreshed = result?.items.find((item) => item.id === row.id)
  if (refreshed || !result) {
    await loadDetail(refreshed ?? row, false)
  } else {
    clearDetail()
    selectedRow.value = undefined
    previousRowButton = undefined
    mobileDetail.value = false
    resetEditor()
  }
}
async function refreshAfterImport() {
  if (busy.value) return
  busy.value = true
  try {
    await refreshSelection()
  } finally {
    busy.value = false
  }
}

function selectionKey() {
  return JSON.stringify(selectedEntries.value.map(({ id, revision, status }) => [id, revision, status]))
}
async function batchStatus(operation: 'restore' | 'disable') {
  if (busy.value || loading.value || editing.value) return
  const eligible = operation === 'restore' ? isDisabled : isEnabled
  const targets = selectedEntries.value.filter(eligible).map((row) => ({ ...row }))
  if (!targets.length) return
  const currentKind = kind
  const currentPage = page.value
  const currentSize = pageSize.value
  const currentSelection = selectionKey()
  const stillSelected = () =>
    !disposed && page.value === currentPage && pageSize.value === currentSize && selectionKey() === currentSelection
  const skipped = selectedEntries.value.length - targets.length
  const label = operation === 'restore' ? '批量启用' : '批量停用'
  busy.value = true
  try {
    try {
      await ElMessageBox.confirm(
        '本次操作 ' +
          targets.length +
          ' 项' +
          (skipped ? '，跳过 ' + skipped + ' 项不符合状态条件的条目。' : '。') +
          (operation === 'restore' ? '恢复最近一次发布版，保留未发布草稿。' : '停用后不再对用户提供该内容。'),
        label,
        {
          type: operation === 'disable' ? 'warning' : 'info',
          confirmButtonText: '确认' + (operation === 'restore' ? '启用' : '停用'),
          cancelButtonText: '取消',
        },
      )
    } catch {
      return
    }
    if (!stillSelected()) {
      if (!disposed) ElMessage.warning('选择范围已变化，请重新选择。')
      return
    }
    let completed = 0
    const failures: string[] = []
    for (const row of targets) {
      try {
        if (!stillSelected()) throw new Error('选择范围已变化，未执行')
        const actual = await knowledgeApi.detail(currentKind, row.id)
        if (actual.entry.revision !== row.revision || !eligible(actual.entry)) {
          throw new Error('状态或版本已更新，请重新选择')
        }
        let sourceVersion: number | undefined
        if (operation === 'restore') {
          const versions = await knowledgeApi.versions(currentKind, row.id)
          sourceVersion = versions
            .filter((version) => !!version.publishedAt)
            .reduce<number | undefined>(
              (latest, version) => (latest === undefined || version.version > latest ? version.version : latest),
              undefined,
            )
          if (sourceVersion === undefined) throw new Error('没有可恢复的历史发布版本')
        }
        if (!stillSelected()) throw new Error('选择范围已变化，未执行')
        await knowledgeApi.move(currentKind, actual.entry, operation, sourceVersion)
        completed++
      } catch (cause) {
        failures.push(row.title + '（#' + row.id + '）：' + explain(cause))
      }
    }
    if (disposed) return
    const report =
      label +
      '：成功 ' +
      completed +
      ' 项，失败 ' +
      failures.length +
      ' 项' +
      (skipped ? '，跳过 ' + skipped + ' 项' : '') +
      '。'
    if (failures.length) ElMessage.warning(report)
    else ElMessage.success(report)
    if (!disposed) await refreshSelection()
    if (failures.length) {
      try {
        await ElMessageBox.alert(
          h('div', { class: 'grid gap-2' }, [
            h('p', report),
            h(
              'ul',
              { class: 'grid max-h-64 gap-2 overflow-y-auto text-body-sm' },
              failures.map((failure) => h('li', { class: 'break-words' }, failure)),
            ),
          ]),
          label + '失败明细',
          { confirmButtonText: '知道了' },
        )
      } catch {
        // 关闭反馈不影响已经完成的操作。
      }
    }
  } finally {
    busy.value = false
  }
}
async function download(exportKind: KnowledgeKind) {
  if (busy.value) return
  busy.value = true
  try {
    const blob = await knowledgeApi.exportFile(exportKind)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'knowledge-' + exportKind + '.csv'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (cause) {
    ElMessage.error(explain(cause))
  } finally {
    busy.value = false
  }
}
onBeforeUnmount(() => {
  disposed = true
  clearTimeout(searchTimer)
  listRequest?.abort()
  detailRequest?.abort()
  publicRequest?.abort()
  historyRequest?.abort()
  previewRequest?.abort()
})
void loadCategories()
void loadList()
</script>

<template>
  <AdminDirectoryLayout
    title="知识库"
    count-label="项"
    selection-unit="项"
    :total="listing?.total ?? 0"
    :selected="selectedEntries.length"
    :page="page"
    :page-size="pageSize"
    :page-sizes="pageSizes"
    :table-card="false"
    @clear-selection="clearSelection"
    @update:page-size="pageSize = $event"
    @page-size-change="search"
    @page-change="paginate"
  >
    <template #actions>
      <el-button :disabled="busy" @click="download(kind)">
        <Icon icon="ph:download-simple" aria-hidden="true" />导出
      </el-button>
      <el-button :disabled="busy || editing" @click="importOpen = true">
        <Icon icon="ph:upload-simple" aria-hidden="true" />导入
      </el-button>
      <el-button :disabled="busy" @click="indexOpen = true">
        <Icon icon="ph:arrows-clockwise" aria-hidden="true" />索引同步
      </el-button>
      <el-button type="primary" :disabled="busy" @click="startNew">
        <Icon icon="ph:plus" aria-hidden="true" />新建问题
      </el-button>
    </template>
    <template #notices>
      <p v-if="categoryError" role="alert" class="mb-3 text-danger-fg">
        {{ categoryError }} <button class="text-link" type="button" @click="loadCategories">重试分类</button>
      </p>
    </template>
    <template #selection>
      <button type="button" class="enable" :disabled="busy || !disabledEntries.length" @click="batchStatus('restore')">
        <Icon icon="ph:check-circle" />批量启用<small>{{ disabledEntries.length }}</small>
      </button>
      <button type="button" class="disable" :disabled="busy || !enabledEntries.length" @click="batchStatus('disable')">
        <Icon icon="ph:prohibit" />批量停用<small>{{ enabledEntries.length }}</small>
      </button>
    </template>
    <template #filters>
      <form class="tools" aria-label="知识库筛选" @submit.prevent="search">
        <el-input
          id="kb-filter"
          v-model="filters.q"
          clearable
          placeholder="搜索问题名称"
          aria-label="搜索问题名称"
          class="search"
          @input="scheduleSearch"
          @compositionstart="composing = true"
          @compositionend="finishComposition"
        >
          <template #prefix><Icon icon="ph:magnifying-glass" /></template>
        </el-input>
        <DirectorySelect v-model="filters.categoryId" label="故障分类" :options="categoryFilters" @change="search" />
        <DirectorySelect v-model="filters.status" label="状态" :options="statusFilters" @change="search" />
      </form>
    </template>
    <template #table>
      <div class="grid min-w-0 gap-4 lg:grid-cols-[minmax(0,35.5%)_minmax(0,1fr)] lg:gap-5">
        <section
          class="min-w-0 rounded-table border border-line bg-surface px-3 py-4 lg:px-4"
          :class="{ 'hidden lg:block': mobileDetail }"
          aria-labelledby="kb-list-title"
        >
          <header class="mb-3 flex flex-wrap items-center justify-between gap-2 px-2">
            <div class="flex items-center gap-2">
              <el-checkbox
                class="kb-list-checkbox"
                aria-label="全选本页"
                :model-value="allSelected"
                :indeterminate="selectedEntries.length > 0 && !allSelected"
                :disabled="busy || loading || editing || !listing?.items.length"
                @change="selectAll"
              />
              <h2 id="kb-list-title" ref="listHeading" tabindex="-1" class="text-title font-semibold">问题列表</h2>
            </div>
            <span v-if="listing && !loading" class="text-body-sm text-ink-caption">共 {{ listing.total }} 项</span>
          </header>
          <p v-if="loading" role="status" class="px-2 py-4 text-center text-ink-secondary">正在加载…</p>
          <AdminEmptyState v-else-if="listError" error icon="ph:cloud-slash" :title="listError">
            <el-button round @click="loadList">重试</el-button>
          </AdminEmptyState>
          <ul v-else-if="listing?.items.length" class="divide-y divide-line">
            <li
              v-for="row in listing.items"
              :key="row.id"
              class="grid grid-cols-[auto_minmax(0,1fr)] items-center gap-2 pl-2"
            >
              <el-checkbox
                class="kb-list-checkbox"
                :model-value="selectedIds.includes(row.id)"
                :aria-label="'选择' + row.title"
                :disabled="busy || editing"
                @change="(value: boolean | string | number) => toggleSelected(row, value)"
              />
              <button
                type="button"
                class="grid min-h-touch w-full grid-cols-[minmax(0,1fr)_auto] items-start gap-3 rounded-control border-l-4 px-3 py-3 text-left focus-visible:shadow-focus"
                :class="
                  selectedRow?.id === row.id
                    ? 'border-l-primary bg-primary-subtle'
                    : 'border-transparent hover:bg-row-hover'
                "
                :aria-pressed="selectedRow?.id === row.id"
                :disabled="busy"
                @click="select(row, $event)"
              >
                <span class="min-w-0">
                  <strong class="block break-words font-semibold">{{ row.title }}</strong>
                  <span class="mt-1 block break-words text-body-sm text-ink-caption">
                    {{ categoryName(row.primaryCategoryId)
                    }}{{
                      row.activeVersion
                        ? ' · 发布 v' + row.activeVersion
                        : row.draftVersion
                          ? ' · 草稿 v' + row.draftVersion
                          : ''
                    }}
                  </span>
                </span>
                <el-tag size="small" :type="statusType(row.status)">{{ statusName(row.status) }}</el-tag>
              </button>
            </li>
          </ul>
          <AdminEmptyState v-else icon="ph:book-open-text" title="暂无问题" />
        </section>
        <section
          ref="detailHeading"
          tabindex="-1"
          class="min-w-0 rounded-table border border-line bg-surface p-4 lg:p-6"
          :class="{ 'hidden lg:block': !mobileDetail }"
          aria-label="问题详情"
          :aria-busy="detailLoading"
        >
          <div v-if="mobileDetail" class="mb-3 lg:hidden">
            <el-button round :disabled="busy" @click="returnToList">
              <Icon icon="ph:arrow-left" aria-hidden="true" />返回列表
            </el-button>
          </div>
          <p v-if="detailLoading" role="status" class="py-4 text-center text-ink-caption">正在加载详情…</p>
          <AdminEmptyState v-if="detailError && !editing && !detail" error icon="ph:cloud-slash" :title="detailError">
            <el-button v-if="selectedRow" round @click="select(selectedRow)">重试</el-button>
          </AdminEmptyState>
          <p v-else-if="detailError" role="alert" class="text-body-sm text-danger-fg">{{ detailError }}</p>
          <div v-if="editing" class="grid gap-4">
            <h2 class="text-title font-semibold">
              {{ detail ? '编辑草稿' : '新建问题' }}
            </h2>
            <el-form label-position="top" :disabled="busy" @submit.prevent="save">
              <el-form-item label="问题标题"
                ><el-input v-model="form.title" maxlength="100" @input="form.approved = false"
              /></el-form-item>
              <el-form-item label="主要故障分类"
                ><el-select v-model="form.primaryCategoryId" placeholder="选择启用分类" @change="form.approved = false"
                  ><el-option
                    v-for="item in categories"
                    :key="item.id"
                    :label="item.name"
                    :value="item.id" /></el-select
              ></el-form-item>
              <el-form-item label="解决说明" :error="answerLength > maxAnswerLength ? '最多 2000 字符' : ''">
                <el-input
                  v-model="form.answer"
                  type="textarea"
                  :rows="6"
                  placeholder="输入解决方法或处理说明"
                  aria-label="解决说明"
                  @input="form.approved = false"
                />
                <span class="ml-auto text-body-sm text-ink-caption">{{ answerLength }} / {{ maxAnswerLength }}</span>
              </el-form-item>
              <el-form-item label="关键词（用顿号分隔）"
                ><el-input v-model="keywords" @input="form.approved = false"
              /></el-form-item>
              <el-form-item label="排序"><el-input-number v-model="form.sortOrder" :min="0" /></el-form-item>
              <el-form-item label="内部来源（不对外显示）"
                ><el-input v-model="form.sourceReference" maxlength="255" @input="form.approved = false"
              /></el-form-item>
              <el-form-item label="核验说明"
                ><el-input
                  v-model="form.verificationNote"
                  type="textarea"
                  maxlength="500"
                  show-word-limit
                  @input="form.approved = false"
              /></el-form-item>
              <el-checkbox v-model="form.approved">管理员已核对来源及安全边界</el-checkbox>
              <div class="mt-4 flex flex-wrap gap-2">
                <el-button round @click="openPreview()">预览草稿</el-button
                ><el-button round :disabled="busy" @click="cancelEditing">取消编辑</el-button
                ><el-button round type="primary" native-type="submit" :loading="busy">保存草稿</el-button>
              </div>
            </el-form>
          </div>
          <div v-else-if="detail" :key="detail.entry.id" class="grid gap-5">
            <header class="grid gap-3">
              <div class="flex flex-wrap items-start justify-between gap-3">
                <div class="flex min-w-0 flex-wrap items-center gap-2">
                  <h2 class="min-w-0 break-words text-display font-bold">
                    {{ displayVersion?.title ?? detail.entry.title }}
                  </h2>
                  <el-tag size="small" :type="statusType(detail.entry.status)">{{
                    statusName(detail.entry.status)
                  }}</el-tag>
                </div>
                <div class="flex flex-wrap items-center gap-2">
                  <el-button
                    round
                    :disabled="busy || !displayVersion"
                    class="!ml-0"
                    @click="openPreview(displayVersion)"
                    >预览</el-button
                  >
                  <el-button round type="primary" :disabled="busy || !displayVersion" class="!ml-0" @click="startEdit">
                    {{ detail.draft ? '编辑草稿' : '编辑' }}
                  </el-button>
                  <el-dropdown v-if="canUseMore" trigger="click" @command="useMore">
                    <el-button round :disabled="busy" aria-label="更多操作">
                      <Icon icon="ph:dots-three" aria-hidden="true" class="size-5" />
                    </el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item
                          v-if="detail.draft"
                          command="publish"
                          :disabled="!detail.draft.approved || !detail.draft.answer?.trim()"
                        >
                          发布草稿
                        </el-dropdown-item>
                        <el-dropdown-item v-if="detail.entry.status === 'PUBLISHED'" command="disable"
                          >停用</el-dropdown-item
                        >
                        <el-dropdown-item v-if="detail.entry.status === 'DRAFT'" command="remove"
                          >删除草稿</el-dropdown-item
                        >
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>
              </div>
              <div class="flex flex-wrap items-center justify-between gap-2 text-body-sm text-ink-caption">
                <p>
                  {{ categoryName(displayVersion?.primaryCategoryId ?? detail.entry.primaryCategoryId) }}
                  <template v-if="displayVersion">
                    · v{{ displayVersion.version }}
                    <template> · {{ displayVersion.approved ? '已核验' : '未核验' }}</template>
                    ·
                    <time :datetime="displayVersion.publishedAt ?? displayVersion.createdAt">
                      {{ dateLabel(displayVersion.publishedAt ?? displayVersion.createdAt) }}
                    </time>
                  </template>
                </p>
                <span v-if="detail.published && detail.draft" class="text-warning-fg"
                  >未发布 v{{ detail.draft.version }}</span
                >
              </div>
            </header>
            <section v-if="detail.published" aria-label="当前解决说明" class="border-t border-line pt-4">
              <p v-if="publicLoading" role="status" class="text-ink-secondary">正在读取解决说明…</p>
              <div v-else-if="publicContentError" role="alert" class="flex flex-wrap items-center gap-2 text-danger-fg">
                暂无法读取当前解决说明 <el-button round size="small" @click="loadPublicContent">重试</el-button>
              </div>
              <template v-else>
                <p v-if="publicNotice" class="mb-2 break-words text-warning-fg">{{ publicNotice }}</p>
                <p v-if="publicAnswer" class="whitespace-pre-wrap break-words text-body">{{ publicAnswer }}</p>
                <p v-else-if="!publicNotice" class="text-ink-secondary">暂无解决说明，可提交报修。</p>
              </template>
            </section>
            <section v-else-if="displayVersion" aria-label="解决说明" class="border-t border-line pt-4">
              <p v-if="displayVersion.answer" class="whitespace-pre-wrap break-words text-body">
                {{ displayVersion.answer }}
              </p>
              <p v-else class="text-ink-secondary">暂无解决说明，可提交报修。</p>
            </section>
            <details v-if="displayVersion" class="group space-y-2 rounded-control border border-line p-3">
              <summary
                class="flex cursor-pointer list-none items-center justify-between gap-2 text-title-sm font-semibold"
              >
                来源与核验 <Icon icon="ph:caret-down" aria-hidden="true" class="group-open:rotate-180" />
              </summary>
              <dl class="grid gap-3 break-words text-body-sm">
                <div>
                  <dt class="font-semibold">来源</dt>
                  <dd class="text-ink-secondary">{{ displayVersion.sourceReference }}</dd>
                </div>
                <div>
                  <dt class="font-semibold">核验说明</dt>
                  <dd class="text-ink-secondary">{{ displayVersion.verificationNote }}</dd>
                </div>
              </dl>
            </details>
            <details class="group space-y-2 rounded-control border border-line p-3">
              <summary
                class="flex cursor-pointer list-none items-center justify-between gap-2 text-title-sm font-semibold"
              >
                版本历史 <Icon icon="ph:caret-down" aria-hidden="true" class="group-open:rotate-180" />
              </summary>
              <p v-if="historyLoading" role="status" class="text-ink-secondary">正在加载版本…</p>
              <div v-else-if="historyError" role="alert" class="flex flex-wrap items-center gap-2 text-danger-fg">
                {{ historyError }} <el-button round size="small" @click="loadHistory">重试</el-button>
              </div>
              <ul v-else-if="history.length" class="divide-y divide-line">
                <li
                  v-for="version in history"
                  :key="version.version"
                  class="flex flex-wrap items-center justify-between gap-2 py-3"
                >
                  <div class="min-w-0">
                    <p class="break-words font-semibold">v{{ version.version }} · {{ version.title }}</p>
                    <p class="text-body-sm text-ink-caption">
                      {{ version.publishedAt ? '发布于 ' + dateLabel(version.publishedAt) : '未曾发布' }}
                    </p>
                  </div>
                  <div class="flex flex-wrap items-center gap-2">
                    <el-button round size="small" class="!ml-0" @click="openPreview(version)">预览</el-button>
                    <el-button
                      v-if="version.publishedAt && version.version !== detail.entry.activeVersion"
                      round
                      size="small"
                      class="!ml-0"
                      :disabled="busy"
                      @click="move('restore', version.version)"
                      >恢复旧版</el-button
                    >
                  </div>
                </li>
              </ul>
              <p v-else class="text-body-sm text-ink-secondary">暂无版本历史</p>
            </details>
          </div>
          <AdminEmptyState v-else-if="!detailLoading && !detailError" icon="ph:note-pencil" title="选择问题查看详情" />
        </section>
      </div>
    </template>
    <template #default>
      <el-dialog
        v-model="indexOpen"
        title="索引同步"
        class="knowledge-index-dialog"
        align-center
        width="min(696px,94vw)"
        destroy-on-close
      >
        <KnowledgeOperations :active="indexOpen" />
      </el-dialog>
      <KnowledgeTransferDialog v-model="importOpen" :kind="kind" @imported="refreshAfterImport" />
      <el-dialog v-model="preview" width="min(620px,94vw)" :destroy-on-close="true" @close="closePreview">
        <template #header>
          <AdminDialogHeading
            id="kb-preview-title"
            :title="previewTitle"
            :subtitle="
              previewData ? previewEdition + ' · ' + categoryName(previewData.primaryCategoryId) : previewEdition
            "
            icon="ph:eye"
          />
        </template>
        <div v-if="previewData" class="grid gap-3">
          <h3 class="break-words text-title font-semibold">{{ previewData.title }}</h3>
          <p v-if="previewLoading" role="status">正在读取解决说明…</p>
          <p v-else-if="previewError" role="alert" class="text-danger-fg">暂无法读取解决说明。</p>
          <template v-else>
            <p v-if="previewWarning" class="text-warning-fg">{{ previewWarning }}</p>
            <p v-if="previewNotice" class="break-words text-warning-fg">{{ previewNotice }}</p>
            <p v-if="previewAnswer" class="whitespace-pre-wrap break-words text-body">{{ previewAnswer }}</p>
            <p v-else-if="!previewNotice" class="text-ink-secondary">暂无解决说明，可提交报修。</p>
          </template>
        </div>
        <template #footer><el-button round @click="closePreview">关闭预览</el-button></template>
      </el-dialog>
    </template>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped>
.kb-list-checkbox {
  --el-checkbox-input-width: var(--bx-space-5);
  --el-checkbox-input-height: var(--bx-space-5);
  width: var(--bx-space-8);
  min-height: var(--bx-space-8);
  margin-inline-end: 0;
  justify-content: center;
}
</style>

<style>
.el-dialog.knowledge-index-dialog {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.knowledge-index-dialog .el-dialog__body {
  display: flex;
  min-height: 0;
}
</style>
