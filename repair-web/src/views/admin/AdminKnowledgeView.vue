<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import {
  actionTemplates,
  knowledgeApi,
  type DraftInput,
  type KbDetail,
  type KbImportResult,
  type KbIndexItem,
  type KbItem,
  type KbStats,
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

const tabs = [
  { key: 'faqs', label: 'FAQ 管理' },
  { key: 'actions', label: '自助动作库' },
  { key: 'stats', label: '索引与统计' },
] as const
const tab = ref<'faqs' | 'actions' | 'stats'>('faqs')
const kind = computed<KnowledgeKind>(() => (tab.value === 'actions' ? 'actions' : 'faqs'))
const isFaq = computed(() => kind.value === 'faqs')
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
const available = ref<KbItem[]>([])
const loading = ref(false)
const detailLoading = ref(false)
const busy = ref(false)
const editing = ref(false)
const choosing = ref('')
const preview = ref(false)
const success = ref('')
const listError = ref('')
const detailError = ref('')
const actionError = ref('')
const categoryError = ref('')
const form = ref<DraftInput>(emptyInput())
const keywords = ref('')
const toolsText = ref('')
const importFile = ref<File>()
const importRef = ref<HTMLInputElement>()
const importResult = ref<KbImportResult>()
const index = ref<Page<KbIndexItem>>()
const stats = ref<KbStats>()
const indexPage = ref(1)
const indexLoading = ref(false)
const statsLoading = ref(false)
const indexError = ref('')
const statsError = ref('')
const from = ref('')
const to = ref('')
const previewing = ref<KbVersion>()
const previewData = ref<DraftInput>()
const previewSteps = ref<string[]>([])
const previewLoading = ref(false)
let previewSequence = 0
async function openPreview(version?: KbVersion) {
  const sequence = ++previewSequence
  const candidate = version ?? payload()
  previewing.value = version
  previewData.value = candidate
  previewSteps.value = []
  previewLoading.value = true
  preview.value = true
  try {
    if (!isFaq.value) {
      if (
        candidate.approved &&
        candidate.actionRisk === 'LOW' &&
        candidate.userDoable &&
        !candidate.tools.length &&
        candidate.actionTemplate
      )
        previewSteps.value = [templateText[candidate.actionTemplate]]
      return
    }
    const actions = await Promise.all(
      candidate.actions.map(async (ref) => ({
        ref,
        detail: await knowledgeApi.detail('actions', ref.actionId),
      })),
    )
    if (sequence !== previewSequence) return
    if (
      !actions.every(({ ref, detail }) => {
        const a = detail.published
        return (
          detail.entry.status === 'PUBLISHED' &&
          a?.version === ref.version &&
          a.approved &&
          a.userDoable &&
          a.actionRisk === 'LOW' &&
          a.tools.length === 0 &&
          !!a.actionTemplate &&
          (a.primaryCategoryId === candidate.primaryCategoryId || a.categoryIds.includes(candidate.primaryCategoryId))
        )
      })
    )
      return
    previewSteps.value = actions.map(({ detail }) => templateText[detail.published!.actionTemplate!])
  } catch {
    /* 无法核验，整套步骤不展示。 */
  } finally {
    if (sequence === previewSequence) previewLoading.value = false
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
const topics: Record<string, string> = {
  LIGHTING: '照明',
  NETWORK: '网络',
  PLUMBING: '水管',
  FURNITURE: '家具',
  OTHER: '其他未命中',
}
const templates = Object.entries(actionTemplates)
const templateText: Record<string, string> = {
  OBSERVE_LOCATION: '从安全位置记录问题所在楼栋、楼层和房间号。',
  OBSERVE_VISIBLE_STATUS: '从安全距离记录已能看到的现象，不触碰设备。',
  READ_VISIBLE_LABEL: '仅记录原本清晰可见的设备标识，不靠近或移开遮挡。',
}
const categoryName = (id?: string | null) =>
  categories.value.find((c) => c.id === id)?.name ?? (id ? '分类不可用（' + id + '）' : '未指定分类')
const statusName = (value: string) => statusNames[value] ?? value
const count = (type: string) =>
  stats.value?.groups.filter((g) => g.eventType === type).reduce((sum, g) => sum + g.count, 0) ?? 0
const missed = computed(() => {
  const groups = new Map<string, number>()
  for (const row of stats.value?.groups ?? []) {
    if (row.eventType !== 'MISS') continue
    const topic = row.topicCode ?? 'OTHER'
    groups.set(topic, (groups.get(topic) ?? 0) + row.count)
  }
  return [...groups].sort((a, b) => b[1] - a[1])
})
let listRequest: AbortController | undefined
let searchTimer: ReturnType<typeof setTimeout> | undefined
let composing = false
let detailRequest: AbortController | undefined
let statSequence = 0
let optionSequence = 0

function emptyInput(): DraftInput {
  return {
    title: '',
    primaryCategoryId: '',
    categoryIds: [],
    sortOrder: 0,
    keywords: [],
    actions: [],
    sourceReference: '',
    verificationNote: '',
    actionTemplate: 'OBSERVE_LOCATION',
    actionRisk: 'LOW',
    tools: [],
    userDoable: false,
    approved: false,
  }
}
function explain(cause: unknown) {
  const error = cause as ApiError
  return error.message + (error.traceId ? ' · 追踪号：' + error.traceId : '')
}
function resetEditor() {
  form.value = emptyInput()
  keywords.value = ''
  toolsText.value = ''
  editing.value = false
  actionError.value = ''
  preview.value = false
  previewSequence++
  choosing.value = ''
}
async function loadCategories() {
  categoryError.value = ''
  try {
    categories.value = await categoryApi.options()
  } catch (cause) {
    categoryError.value = explain(cause)
  }
}
async function loadList() {
  listRequest?.abort()
  const request = new AbortController()
  listRequest = request
  loading.value = true
  listError.value = ''
  try {
    const result = await knowledgeApi.page(
      kind.value,
      {
        page: page.value,
        size: pageSize.value,
        q: filters.q.trim() || undefined,
        status: filters.status || undefined,
        categoryId: filters.categoryId || undefined,
      },
      request.signal,
    )
    if (!request.signal.aborted) listing.value = result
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
async function select(row: KbItem) {
  if (busy.value) return
  detailRequest?.abort()
  const request = new AbortController()
  detailRequest = request
  resetEditor()
  detail.value = undefined
  history.value = []
  detailError.value = ''
  detailLoading.value = true
  try {
    const currentKind = kind.value
    const item = await knowledgeApi.detail(currentKind, row.id, request.signal)
    if (request.signal.aborted) return
    detail.value = item
    const versions = await knowledgeApi.versions(currentKind, row.id, request.signal)
    if (!request.signal.aborted) history.value = versions
  } catch (cause) {
    if (!request.signal.aborted) detailError.value = explain(cause)
  } finally {
    if (!request.signal.aborted) detailLoading.value = false
  }
}
async function loadActions() {
  const sequence = ++optionSequence
  available.value = []
  try {
    let currentPage = 1
    const rows: KbItem[] = []
    while (true) {
      const result = await knowledgeApi.page('actions', { status: 'PUBLISHED', page: currentPage, size: 100 })
      if (sequence !== optionSequence) return
      rows.push(...result.items.filter((r) => r.activeVersion !== null))
      if (!result.items.length || rows.length >= result.total || currentPage * result.size >= result.total) break
      currentPage++
    }
    available.value = rows
  } catch (cause) {
    if (sequence === optionSequence) actionError.value = '无法加载动作库：' + explain(cause)
  }
}
function startNew() {
  if (busy.value) return
  detailRequest?.abort()
  detailLoading.value = false
  detail.value = undefined
  history.value = []
  detailError.value = ''
  resetEditor()
  editing.value = true
  if (isFaq.value) void loadActions()
}
function startEdit() {
  if (!detail.value || busy.value) return
  const base = detail.value.draft ?? detail.value.published
  form.value = base
    ? {
        ...emptyInput(),
        ...base,
        categoryIds: [...base.categoryIds],
        keywords: [...base.keywords],
        actions: base.actions.map((a) => ({ ...a })),
        tools: [...base.tools],
      }
    : emptyInput()
  form.value.approved = false
  keywords.value = form.value.keywords.join('、')
  toolsText.value = form.value.tools.join('、')
  editing.value = true
  if (isFaq.value) void loadActions()
}
function addAction() {
  const row = available.value.find((a) => a.id === choosing.value)
  if (!row || row.activeVersion === null || form.value.actions.some((a) => a.actionId === row.id)) return
  form.value.actions.push({ actionId: row.id, version: row.activeVersion })
  choosing.value = ''
}
function moveAction(position: number, delta: number) {
  const other = position + delta
  if (other < 0 || other >= form.value.actions.length) return
  const actions = form.value.actions
  ;[actions[position], actions[other]] = [actions[other], actions[position]]
}
function actionName(id: string) {
  return available.value.find((r) => r.id === id)?.title ?? '动作 ' + id + '（需重新核验）'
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
    categoryIds: isFaq.value ? [] : f.categoryIds,
    sortOrder: f.sortOrder,
    keywords: tokens(keywords.value),
    actions: isFaq.value ? f.actions : [],
    sourceReference: f.sourceReference.trim(),
    verificationNote: f.verificationNote.trim(),
    actionTemplate: isFaq.value ? undefined : f.actionTemplate,
    actionRisk: isFaq.value ? undefined : f.actionRisk,
    tools: isFaq.value ? [] : tokens(toolsText.value),
    userDoable: !isFaq.value && f.userDoable,
    approved: f.approved,
  }
}
async function refreshAfter(item: KbDetail) {
  detail.value = item
  resetEditor()
  await loadList()
  try {
    history.value = await knowledgeApi.versions(kind.value, item.entry.id)
  } catch (cause) {
    detailError.value = explain(cause)
  }
}
async function save() {
  if (busy.value) return
  const input = payload()
  actionError.value = ''
  if (!input.title || !input.primaryCategoryId || !input.sourceReference || !input.verificationNote) {
    actionError.value = '请填写名称、故障分类、来源和核验说明。'
    return
  }
  busy.value = true
  try {
    const item = await knowledgeApi.save(kind.value, input, detail.value?.entry)
    success.value = '草稿已保存，当前发布内容未改变。'
    await refreshAfter(item)
  } catch (cause) {
    actionError.value = explain(cause)
  } finally {
    busy.value = false
  }
}
async function move(operation: 'publish' | 'disable' | 'restore', sourceVersion?: number) {
  const entry = detail.value?.entry
  if (!entry || busy.value) return
  const label = { publish: '发布', disable: '停用', restore: '恢复发布历史版本' }[operation]
  try {
    await ElMessageBox.confirm(
      operation === 'disable'
        ? '停用后用户将不再看到该内容，历史统计保留。'
        : '系统将重新校验来源、分类、引用与安全资格。',
      label + '确认',
      { confirmButtonText: label, cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  if (detail.value?.entry.id !== entry.id || detail.value.entry.revision !== entry.revision || busy.value) return
  busy.value = true
  actionError.value = ''
  try {
    const item = await knowledgeApi.move(kind.value, entry, operation, sourceVersion)
    success.value = '操作成功。发布状态与索引同步状态分别显示。'
    await refreshAfter(item)
  } catch (cause) {
    actionError.value = explain(cause)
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
    await knowledgeApi.remove(kind.value, entry)
    detail.value = undefined
    history.value = []
    resetEditor()
    success.value = '草稿已删除。'
    await loadList()
  } catch (cause) {
    actionError.value = explain(cause)
  } finally {
    busy.value = false
  }
}
function selectFile(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0]
  importResult.value = undefined
  actionError.value = ''
  if (!file || file.size > 2 * 1024 * 1024 || !/\.(csv|md)$/i.test(file.name)) {
    importFile.value = undefined
    actionError.value = '请选择不超过 2 MiB 的 CSV 或 Markdown 文件。'
    return
  }
  importFile.value = file
}
async function upload() {
  if (!importFile.value || busy.value) return
  busy.value = true
  actionError.value = ''
  try {
    importResult.value = await knowledgeApi.importFile(kind.value, importFile.value)
    importFile.value = undefined
    if (importRef.value) importRef.value.value = ''
    await loadList()
  } catch (cause) {
    actionError.value = explain(cause)
  } finally {
    busy.value = false
  }
}
function dates() {
  const start = from.value ? new Date(from.value + 'T00:00:00').toISOString() : undefined
  const end = to.value ? new Date(to.value + 'T00:00:00').toISOString() : undefined
  if (start && end && start >= end) throw new Error('结束日期必须晚于起始日期。')
  return { from: start, to: end }
}
async function loadStats() {
  const sequence = ++statSequence
  statsLoading.value = true
  statsError.value = ''
  try {
    const value = await knowledgeApi.stats(dates())
    if (sequence === statSequence) stats.value = value
  } catch (cause) {
    if (sequence === statSequence) {
      stats.value = undefined
      statsError.value = explain(cause)
    }
  } finally {
    if (sequence === statSequence) statsLoading.value = false
  }
}
async function loadIndex() {
  indexLoading.value = true
  indexError.value = ''
  try {
    index.value = await knowledgeApi.index(indexPage.value, pageSize.value)
  } catch (cause) {
    index.value = undefined
    indexError.value = explain(cause)
  } finally {
    indexLoading.value = false
  }
}
async function rebuild(entryId: string) {
  if (busy.value) return
  busy.value = true
  indexError.value = ''
  try {
    await knowledgeApi.rebuild(entryId)
    await loadIndex()
  } catch (cause) {
    indexError.value = explain(cause)
  } finally {
    busy.value = false
  }
}
async function download(exportKind: KnowledgeKind | 'stats') {
  if (busy.value) return
  busy.value = true
  actionError.value = ''
  try {
    const range = exportKind === 'stats' ? dates() : { from: undefined, to: undefined }
    const blob = await knowledgeApi.exportFile(exportKind, range.from, range.to)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'knowledge-' + exportKind + '.csv'
    link.click()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (cause) {
    actionError.value = explain(cause)
  } finally {
    busy.value = false
  }
}
watch(tab, () => {
  clearTimeout(searchTimer)
  searchTimer = undefined
  detailRequest?.abort()
  listRequest?.abort()
  optionSequence++
  detailLoading.value = false
  detail.value = undefined
  history.value = []
  listing.value = undefined
  importFile.value = undefined
  importResult.value = undefined
  detailError.value = ''
  success.value = ''
  resetEditor()
  if (tab.value === 'stats') {
    void loadStats()
    void loadIndex()
  } else search()
})
onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  listRequest?.abort()
  detailRequest?.abort()
  optionSequence++
  statSequence++
})
void loadCategories()
void loadList()
</script>

<template>
  <AdminDirectoryLayout
    title="知识库"
    count-label="项"
    selection-unit="项"
    :total="tab === 'stats' ? (index?.total ?? 0) : (listing?.total ?? 0)"
    :selected="0"
    :page="page"
    :page-size="pageSize"
    :page-sizes="pageSizes"
    :table-visible="tab !== 'stats'"
    @update:page-size="pageSize = $event"
    @page-size-change="search"
    @page-change="paginate"
  >
    <template v-if="tab !== 'stats'" #actions>
      <el-button type="primary" :disabled="busy" @click="startNew"
        ><Icon icon="ph:plus" />{{ isFaq ? '新建 FAQ' : '新建动作' }}</el-button
      >
    </template>
    <template #segments>
      <nav class="segments" aria-label="知识库功能">
        <button
          v-for="item in tabs"
          :key="item.key"
          type="button"
          :disabled="busy"
          :aria-pressed="tab === item.key"
          @click="tab = item.key"
        >
          {{ item.label }}
        </button>
      </nav>
    </template>
    <template #notices>
      <p v-if="success" role="status" class="mb-3 rounded-control bg-success-bg p-3 text-success-fg">{{ success }}</p>
      <p v-if="categoryError" role="alert" class="mb-3 text-danger-fg">
        {{ categoryError }} <button class="text-link" type="button" @click="loadCategories">重试分类</button>
      </p>
      <p v-if="actionError" role="alert" class="mb-3 break-words rounded-control bg-danger-bg p-3 text-danger-fg">
        {{ actionError }}
      </p>
    </template>
    <template v-if="tab !== 'stats'" #filters>
      <form class="tools" aria-label="知识库筛选" @submit.prevent="search">
        <el-input
          id="kb-filter"
          v-model="filters.q"
          clearable
          placeholder="搜索名称"
          aria-label="搜索名称"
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
      <div class="grid min-w-0 gap-4 lg:grid-cols-5">
        <section class="min-w-0 border-b border-line p-4 lg:col-span-2 lg:border-b-0 lg:border-r">
          <h2 class="mb-3 text-title font-semibold">{{ isFaq ? '问题列表' : '观察动作' }}</h2>
          <p v-if="loading" role="status" class="text-ink-secondary">正在加载…</p>
          <div v-else-if="listError" role="alert" class="grid gap-2 text-danger-fg">
            <p>{{ listError }}</p>
            <el-button round @click="loadList">重试</el-button>
          </div>
          <ul v-else-if="listing?.items.length" class="divide-y divide-line">
            <li v-for="row in listing.items" :key="row.id">
              <button
                type="button"
                class="grid min-h-touch w-full gap-1 rounded-control px-3 py-2 text-left hover:bg-row-hover focus-visible:shadow-focus"
                :class="{ 'bg-row-selected': detail?.entry.id === row.id }"
                :disabled="busy"
                @click="select(row)"
              >
                <span class="flex flex-wrap items-center justify-between gap-2"
                  ><span class="break-words font-medium">{{ row.title }}</span
                  ><el-tag size="small" :type="row.status === 'PUBLISHED' ? 'success' : 'info'">{{
                    statusName(row.status)
                  }}</el-tag></span
                >
                <span class="text-caption text-ink-secondary"
                  >{{ categoryName(row.primaryCategoryId) }} ·
                  {{ row.activeVersion ? '发布 v' + row.activeVersion : '未发布'
                  }}{{ row.draftVersion ? ' · 草稿 v' + row.draftVersion : '' }}</span
                >
              </button>
            </li>
          </ul>
          <AdminEmptyState v-else icon="ph:book-open-text" :title="isFaq ? '暂无问题' : '暂无自助动作'"
            ><el-button round :disabled="busy" @click="startNew">新建条目</el-button></AdminEmptyState
          >
        </section>
        <section class="min-w-0 p-4 lg:col-span-3 lg:p-6" :aria-busy="detailLoading">
          <p v-if="detailLoading" role="status">正在加载详情…</p>
          <p v-if="detailError" role="alert" class="mb-3 text-danger-fg">
            {{ detailError }} <el-button v-if="detail" round @click="select(detail.entry)">重试读取</el-button>
          </p>
          <div v-if="editing" class="grid gap-4">
            <h2 class="text-title font-semibold">
              {{ detail ? '编辑草稿' : isFaq ? '新建 FAQ 草稿' : '新建自助动作草稿' }}
            </h2>
            <el-form label-position="top" :disabled="busy" @submit.prevent="save">
              <el-form-item :label="isFaq ? '问题标题' : '动作名称'"
                ><el-input v-model="form.title" maxlength="100"
              /></el-form-item>
              <el-form-item label="主要故障分类"
                ><el-select v-model="form.primaryCategoryId" placeholder="选择启用分类"
                  ><el-option
                    v-for="item in categories"
                    :key="item.id"
                    :label="item.name"
                    :value="item.id" /></el-select
              ></el-form-item>
              <el-form-item v-if="!isFaq" label="其他适用分类"
                ><el-select v-model="form.categoryIds" multiple placeholder="可选"
                  ><el-option
                    v-for="item in categories"
                    :key="item.id"
                    :label="item.name"
                    :value="item.id"
                    :disabled="item.id === form.primaryCategoryId" /></el-select
              ></el-form-item>
              <el-form-item label="关键词（用顿号分隔）"><el-input v-model="keywords" /></el-form-item>
              <el-form-item label="排序"><el-input-number v-model="form.sortOrder" :min="0" /></el-form-item>
              <template v-if="isFaq">
                <el-form-item label="按顺序引用已发布动作">
                  <div class="flex w-full flex-wrap gap-2">
                    <el-select v-model="choosing" class="min-w-0 flex-1" placeholder="选择动作"
                      ><el-option
                        v-for="row in available"
                        :key="row.id"
                        :label="row.title + ' · v' + row.activeVersion"
                        :value="row.id" /></el-select
                    ><el-button :disabled="!choosing" round @click="addAction">添加</el-button>
                  </div>
                  <ol class="mt-3 grid w-full gap-2">
                    <li
                      v-for="(action, i) in form.actions"
                      :key="action.actionId"
                      class="flex flex-wrap items-center justify-between gap-1 rounded-control bg-soft p-2"
                    >
                      <span>{{ i + 1 }}. {{ actionName(action.actionId) }} · v{{ action.version }}</span>
                      <span
                        ><el-button size="small" :disabled="i === 0" @click="moveAction(i, -1)">上移</el-button
                        ><el-button size="small" :disabled="i === form.actions.length - 1" @click="moveAction(i, 1)"
                          >下移</el-button
                        ><el-button size="small" @click="form.actions.splice(i, 1)">移除</el-button></span
                      >
                    </li>
                  </ol>
                  <p class="mt-2 text-body-sm text-ink-secondary">
                    发布时校验每个动作的当前版本和安全资格。无合格动作时只提供转报修。
                  </p>
                </el-form-item>
              </template>
              <template v-else>
                <el-form-item label="受控观察模板"
                  ><el-select v-model="form.actionTemplate"
                    ><el-option v-for="[key, label] in templates" :key="key" :label="label" :value="key"
                  /></el-select>
                  <p v-if="form.actionTemplate" class="mt-2 text-body-sm text-ink-secondary">
                    {{ templateText[form.actionTemplate] }}
                  </p></el-form-item
                >
                <el-form-item label="风险"
                  ><el-select v-model="form.actionRisk" @change="form.userDoable = false"
                    ><el-option label="低风险观察" value="LOW" /><el-option
                      label="专业处理（不对报修人开放）"
                      value="PROFESSIONAL" /></el-select
                ></el-form-item>
                <el-form-item label="所需工具（无工具留空）"
                  ><el-input v-model="toolsText" @input="form.userDoable = false"
                /></el-form-item>
                <el-checkbox v-model="form.userDoable" :disabled="form.actionRisk !== 'LOW' || !!toolsText.trim()"
                  >允许报修人安全观察</el-checkbox
                >
              </template>
              <el-form-item label="内部来源（不对外显示）"
                ><el-input v-model="form.sourceReference" maxlength="255"
              /></el-form-item>
              <el-form-item label="核验说明"
                ><el-input v-model="form.verificationNote" type="textarea" maxlength="500" show-word-limit
              /></el-form-item>
              <el-checkbox v-model="form.approved">管理员已核对来源及安全边界</el-checkbox>
              <div class="mt-4 flex flex-wrap gap-2">
                <el-button round @click="openPreview()">预览对外内容</el-button
                ><el-button round :disabled="busy" @click="resetEditor">取消编辑</el-button
                ><el-button round type="primary" native-type="submit" :loading="busy">保存草稿</el-button>
              </div>
            </el-form>
          </div>
          <div v-else-if="detail" class="grid gap-4">
            <header>
              <h2 class="break-words text-title font-semibold">{{ detail.entry.title }}</h2>
              <p class="mt-1 text-caption text-ink-secondary">
                {{ statusName(detail.entry.status) }} · 修订 {{ detail.entry.revision }}
              </p>
            </header>
            <section
              v-for="[label, version] in [
                ['当前发布', detail.published],
                ['未发布草稿', detail.draft],
              ] as const"
              :key="label"
              class="rounded-control border border-line p-3"
            >
              <h3 class="font-semibold">{{ label }}</h3>
              <div v-if="version" class="mt-2 grid gap-1">
                <p>v{{ version.version }} · {{ version.title }}</p>
                <p class="text-body-sm text-ink-secondary">
                  {{ categoryName(version.primaryCategoryId) }} · {{ version.approved ? '已核验' : '未核验' }}
                </p>
                <p class="break-words text-body-sm text-ink-secondary">内部来源：{{ version.sourceReference }}</p>
                <el-button round class="justify-self-start" @click="openPreview(version)">预览</el-button>
              </div>
              <p v-else class="mt-2 text-ink-secondary">暂无</p>
            </section>
            <div class="flex flex-wrap gap-2">
              <el-button round :disabled="busy" @click="startEdit">编辑草稿</el-button>
              <el-button
                v-if="detail.draft"
                round
                type="primary"
                :disabled="busy || !detail.draft.approved"
                @click="move('publish')"
                >发布草稿</el-button
              >
              <el-button v-if="detail.entry.status === 'PUBLISHED'" round :disabled="busy" @click="move('disable')"
                >停用</el-button
              >
              <el-button
                v-if="detail.entry.status === 'DRAFT'"
                round
                type="danger"
                plain
                :disabled="busy"
                @click="remove"
                >删除草稿</el-button
              >
            </div>
            <section class="border-t border-line pt-4">
              <h3 class="font-semibold">版本历史</h3>
              <p v-if="!history.length" class="mt-2 text-body-sm text-ink-secondary">暂无版本历史</p>
              <ul v-else class="divide-y divide-line">
                <li
                  v-for="version in history"
                  :key="version.version"
                  class="flex flex-wrap items-center justify-between gap-2 py-3"
                >
                  <div>
                    <p>{{ version.title }} · v{{ version.version }}</p>
                    <p class="text-caption text-ink-secondary">
                      {{
                        version.publishedAt ? '已发布 · ' + new Date(version.publishedAt).toLocaleString() : '未曾发布'
                      }}
                    </p>
                  </div>
                  <div>
                    <el-button round size="small" @click="openPreview(version)">预览</el-button
                    ><el-button
                      v-if="version.publishedAt && version.version !== detail.entry.activeVersion"
                      round
                      size="small"
                      :disabled="busy"
                      @click="move('restore', version.version)"
                      >恢复旧版</el-button
                    >
                  </div>
                </li>
              </ul>
            </section>
          </div>
          <AdminEmptyState v-else-if="!detailLoading" icon="ph:note-pencil" title="选择条目查看详情，或新建草稿" />
        </section>
      </div>
    </template>
    <template #default>
      <section v-if="tab !== 'stats'" class="mt-4 grid gap-3 rounded-xl border border-line bg-surface p-4">
        <h2 class="text-title font-semibold">导入与导出</h2>
        <p class="text-body-sm text-ink-secondary">
          导入只生成草稿，合法行独立保存，失败行可修正重试；请先核验再发布。可导出现有内容作为 CSV 字段格式参考。
        </p>
        <div class="flex flex-wrap items-center gap-2">
          <input
            ref="importRef"
            type="file"
            accept=".csv,.md"
            :disabled="busy"
            aria-label="选择导入文件"
            class="max-w-full text-body"
            @change="selectFile"
          /><el-button round :disabled="!importFile || busy" @click="upload">导入草稿</el-button
          ><el-button round :disabled="busy" @click="download(kind)">导出内容</el-button>
        </div>
        <div v-if="importResult" class="rounded-control bg-soft p-3">
          <p>
            合计 {{ importResult.total }} 条，已保存 {{ importResult.saved }} 条，问题
            {{ importResult.issues.length }} 项。
          </p>
          <ul class="mt-2">
            <li v-for="(issue, i) in importResult.issues" :key="i" class="break-words text-body-sm">
              行 {{ issue.row }} · {{ issue.field }}：{{ issue.message }}
            </li>
          </ul>
        </div>
      </section>
      <el-dialog v-model="preview" width="min(620px,94vw)" :destroy-on-close="true" @closed="previewSequence++">
        <template #header
          ><AdminDialogHeading
            id="kb-preview-title"
            title="对外内容预览"
            subtitle="仅展示当前可核验的安全观察模板"
            icon="ph:eye"
        /></template>
        <div v-if="previewData" class="grid gap-3">
          <p class="text-caption text-ink-secondary">
            {{ previewing ? '历史版本 v' + previewing.version : '当前草稿' }} ·
            {{ categoryName(previewData.primaryCategoryId) }}
          </p>
          <h3 class="break-words text-title font-semibold">{{ previewData.title }}</h3>
          <p v-if="previewLoading" role="status">正在核验引用…</p>
          <ol v-else-if="previewSteps.length" class="grid list-decimal gap-2 pl-5">
            <li v-for="(step, i) in previewSteps" :key="i">{{ step }}</li>
          </ol>
          <p v-else class="rounded-control bg-warning-bg p-3 text-warning-fg">
            无可确认的安全自助步骤，正式内容仅引导人工报修。
          </p>
        </div>
        <template #footer><el-button round @click="preview = false">关闭预览</el-button></template>
      </el-dialog>
    </template>
    <template #table-status>
      <section class="grid gap-3 rounded-xl border border-line bg-surface p-4">
        <header class="flex flex-wrap items-center justify-between gap-2">
          <h2 class="text-title font-semibold">检索反馈统计</h2>
          <el-button round :disabled="busy" @click="download('stats')">导出统计</el-button>
        </header>
        <form class="flex flex-wrap items-end gap-3" @submit.prevent="loadStats">
          <label class="grid gap-1 text-body-sm"
            >起始日期<input
              v-model="from"
              type="date"
              class="min-h-control rounded-control border border-line bg-field px-3 text-ink"
          /></label>
          <label class="grid gap-1 text-body-sm"
            >结束日期（不含当天）<input
              v-model="to"
              type="date"
              class="min-h-control rounded-control border border-line bg-field px-3 text-ink"
          /></label>
          <el-button round type="primary" native-type="submit" :loading="statsLoading">查询统计</el-button>
        </form>
        <p v-if="statsError" role="alert" class="text-danger-fg">{{ statsError }}</p>
        <div v-if="stats" class="grid gap-3">
          <p class="text-caption text-ink-secondary">
            {{ new Date(stats.from).toLocaleString() }} 至 {{ new Date(stats.to).toLocaleString() }}
          </p>
          <div class="grid gap-3 sm:grid-cols-3">
            <div
              v-for="[key, label] in [
                ['VIEW', '命中阅读'],
                ['UNRESOLVED', '未解决'],
                ['MISS', '未命中'],
              ]"
              :key="key"
              class="rounded-control bg-soft p-4"
            >
              <p class="text-body-sm text-ink-secondary">{{ label }}</p>
              <p class="text-metric font-semibold">{{ count(key) }}</p>
            </div>
          </div>
          <h3 class="font-semibold">未命中主题（脱敏统计）</h3>
          <ul v-if="missed.length" class="divide-y divide-line">
            <li v-for="[topic, amount] in missed" :key="topic" class="flex justify-between gap-2 py-2">
              <span>{{ topics[topic] ?? '其他未命中' }}</span><span>{{ amount }}</span>
            </li>
          </ul>
          <AdminEmptyState v-else icon="ph:chart-bar" title="所选时段暂无未命中主题" />
        </div>
      </section>
      <section class="mt-4 grid gap-3 rounded-xl border border-line bg-surface p-4">
        <header class="flex flex-wrap items-center justify-between gap-2">
          <h2 class="text-title font-semibold">索引同步任务</h2>
          <el-button round :loading="indexLoading" @click="loadIndex">刷新</el-button>
        </header>
        <p class="text-body-sm text-ink-secondary">用户内容以当前已发布数据为准；索引状态只反映搜索投影是否同步。</p>
        <p v-if="indexError" role="alert" class="text-danger-fg">{{ indexError }}</p>
        <div v-if="index?.items.length" class="overflow-x-auto">
          <table class="w-full text-left text-body">
            <thead class="bg-table-head">
              <tr>
                <th class="p-3">条目</th>
                <th class="p-3">目标修订</th>
                <th class="p-3">同步状态</th>
                <th class="p-3">尝试次数</th>
                <th class="p-3">更新时间</th>
                <th class="p-3">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-line">
              <tr v-for="row in index.items" :key="row.jobId">
                <td class="p-3">{{ row.entryId }}</td>
                <td class="p-3">{{ row.targetRevision }}</td>
                <td class="p-3">
                  <el-tag :type="row.status === 'FAILED' ? 'danger' : row.status === 'SYNCED' ? 'success' : 'info'">{{
                    statusName(row.status)
                  }}</el-tag>
                  <p v-if="row.errorCode" class="text-caption text-ink-secondary">{{ row.errorCode }}</p>
                </td>
                <td class="p-3">{{ row.attempts }}</td>
                <td class="p-3">{{ new Date(row.updatedAt).toLocaleString() }}</td>
                <td class="p-3">
                  <el-button round size="small" :disabled="busy" @click="rebuild(row.entryId)">{{
                    row.status === 'FAILED' ? '重试' : '重建'
                  }}</el-button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <AdminEmptyState v-else-if="!indexLoading && !indexError" icon="ph:database" title="暂无索引任务" />
        <el-pagination
          v-if="(index?.total ?? 0) > pageSize"
          layout="prev, pager, next"
          :current-page="indexPage"
          :page-size="pageSize"
          :total="index?.total"
          @current-change="
            (value: number) => {
              indexPage = value
              loadIndex()
            }
          "
        />
      </section>
    </template>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>
