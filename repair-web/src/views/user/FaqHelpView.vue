<script setup lang="ts">
import '@/styles/mobile-portal-refinement.css'
import AppSkeleton from '@/components/AppSkeleton.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import KnowledgeQuestionRow from '@/components/KnowledgeQuestionRow.vue'
import { Icon } from '@iconify/vue'
import guideBook from '@/assets/mobile-help-book.svg'
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import {
  faqApi,
  faqRiskNotice,
  type FaqDetail,
  type FaqItem,
  type FaqSearch,
  type ReportSuggestion,
} from '@/api/knowledge'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { useAuthStore } from '@/stores/auth'
import type { CategoryOption } from '@/types/category'
import { createFaqReportDraft, isKnowledgeId, revokeFaqReportDraft } from '@/utils/faqReportDraft'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const canReport = computed(() => auth.user?.roles.includes('REPORTER') === true)
const selectedId = computed(() => (typeof route.params.id === 'string' ? route.params.id : ''))
const categories = ref<CategoryOption[]>([])
const categoryOptions = computed(() => [
  { value: '', label: '全部分类' },
  ...categories.value.map((item) => ({ value: item.id, label: item.name })),
])
const categoryFailure = ref(false)
const category = ref('')
const word = ref('')
const sentWord = ref('')
const sentCategory = ref('')
const page = ref(1)
const pageSize = 20
const searchKey = ref('')
const result = ref<FaqSearch>()
const trace = ref('')
const searchError = ref('')
const inputError = ref('')
const searchLoading = ref(true)
const detail = ref<FaqDetail>()
const detailNotice = computed(() => faqRiskNotice(detail.value?.notice))
const detailError = ref('')
const detailTrace = ref('')
const detailFallback = ref<FaqItem[]>([])
const detailLoading = ref(false)
const feedbackError = ref(false)
const missFeedbackError = ref(false)
let missContext: { key: string; token: string } | undefined
const moving = ref(false)
const heading = ref<HTMLElement>()
const resultsHeading = ref<HTMLElement>()
let readKey = ''
let unresolvedKey = ''
let viewSent: Promise<boolean> | undefined
let searchRequest: AbortController | undefined
let detailRequest: AbortController | undefined
const readIds = new Map<string, string>()
const searched = computed(() => !!sentWord.value || !!sentCategory.value)
const categoryName = (id: string) => categories.value.find((item) => item.id === id)?.name ?? '故障分类'
const visibleList = computed(() => result.value?.items ?? [])
const recommendations = computed(() => result.value?.recommendations ?? [])
const canTransferWord = computed(
  () => !!sentWord.value && !detail.value && !result.value?.total && !searchLoading.value,
)

async function loadCategories() {
  categoryFailure.value = false
  const owner = auth.user?.id
  try {
    const items = await categoryApi.options()
    if (owner === auth.user?.id) categories.value = items
  } catch {
    categoryFailure.value = true
  }
}

async function recordMiss() {
  if (!missContext) return
  const current = missContext
  const session = auth.token
  missFeedbackError.value = false
  try {
    await faqApi.feedback('MISS', current.key, current.token)
  } catch {
    if (missContext === current && auth.token === session) missFeedbackError.value = true
  }
}

async function loadSearch() {
  searchRequest?.abort()
  const request = new AbortController()
  searchRequest = request
  const owner = auth.user?.id
  searchLoading.value = true
  searchError.value = ''
  result.value = undefined
  missContext = undefined
  missFeedbackError.value = false
  trace.value = ''
  try {
    const response = await faqApi.search(
      {
        q: sentWord.value || undefined,
        categoryId: sentCategory.value || undefined,
        page: page.value,
        size: pageSize,
        contextKey: searchKey.value,
      },
      request.signal,
    )
    if (request.signal.aborted || owner !== auth.user?.id) return
    result.value = response.data
    trace.value = response.traceId
    const context = response.data.feedbackContext
    if (context && sentWord.value && !response.data.total && !response.data.degraded) {
      missContext = { key: searchKey.value, token: context }
      void recordMiss()
    }
  } catch (cause) {
    if (request.signal.aborted) return
    searchError.value = (cause as ApiError).message
    trace.value = (cause as ApiError).traceId ?? ''
  } finally {
    if (!request.signal.aborted) searchLoading.value = false
  }
}

function search() {
  const normalized = word.value.trim()
  if (Array.from(normalized).length > 50) {
    inputError.value = '关键词最多 50 个字，请缩短后重试。'
    return
  }
  inputError.value = ''
  const changed = !searchKey.value || normalized !== sentWord.value || category.value !== sentCategory.value
  sentWord.value = normalized
  sentCategory.value = category.value
  page.value = 1
  if (changed) searchKey.value = crypto.randomUUID()
  if (selectedId.value) void router.push({ name: 'user-help', params: { id: '' } })
  void loadSearch()
}

function paginate(next: number) {
  if (page.value === next) return
  page.value = next
  void loadSearch()
}

function readingContext(id: string) {
  const stored = window.history.state?.faqReading as { id?: string; key?: string; unresolved?: string } | undefined
  const valid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
  const key =
    stored?.id === id && stored.key && valid.test(stored.key) ? stored.key : (readIds.get(id) ?? crypto.randomUUID())
  unresolvedKey =
    stored?.id === id && stored.unresolved && valid.test(stored.unresolved) ? stored.unresolved : crypto.randomUUID()
  window.history.replaceState({ ...window.history.state, faqReading: { id, key, unresolved: unresolvedKey } }, '')
  return key
}

async function loadDetail(id: string) {
  detailRequest?.abort()
  const owner = auth.user?.id
  detail.value = undefined
  detailError.value = ''
  detailTrace.value = ''
  detailFallback.value = []
  feedbackError.value = false
  viewSent = undefined
  moving.value = false
  detailLoading.value = false
  if (!id) return
  if (!isKnowledgeId(id)) {
    detailError.value = '该内容已下线或不可用。'
    return
  }
  const request = new AbortController()
  detailRequest = request
  const currentReadKey = readingContext(id)
  readKey = currentReadKey
  detailLoading.value = true
  try {
    const item = await faqApi.detail(id, currentReadKey, request.signal)
    if (request.signal.aborted || auth.user?.id !== owner) return
    detail.value = item
    detailLoading.value = false
    await nextTick()
    if (request.signal.aborted || auth.user?.id !== owner) return
    heading.value?.focus()
    if (item.feedbackContext) void saveView(item, currentReadKey)
  } catch (cause) {
    if (request.signal.aborted) return
    const error = cause as ApiError
    detailError.value = error.code === 40401 ? '该内容已下线或不可用。' : error.message
    detailTrace.value = error.traceId ?? ''
    if (error.status === 401 || error.status === 403 || error.status === 404 || error.code === 40401) return
    try {
      const fresh = await faqApi.search({ contextKey: crypto.randomUUID(), size: 6 }, request.signal)
      if (!request.signal.aborted && auth.user?.id === owner)
        detailFallback.value = fresh.data.items.filter((item) => item.id !== id)
    } catch {
      // 不能验证仍发布的版本时，不显示离线旧步骤。
    }
  } finally {
    if (!request.signal.aborted) detailLoading.value = false
  }
}

function saveView(item: FaqDetail, eventKey: string) {
  const sending = faqApi.feedback('VIEW', eventKey, item.feedbackContext).then(
    () => true,
    () => false,
  )
  viewSent = sending
  void sending.then((ok) => {
    if (detail.value?.id === item.id && readKey === eventKey && viewSent === sending) feedbackError.value = !ok
  })
  return sending
}

function select(item: FaqItem) {
  if (item.id === selectedId.value) return
  const key = crypto.randomUUID()
  readIds.set(item.id, key)
  if (readIds.size > 30) {
    const oldest = readIds.keys().next().value
    if (oldest) readIds.delete(oldest)
  }
  void router.push({ name: 'user-help', params: { id: item.id }, state: { faqReading: { id: item.id, key } } })
}

async function backToList() {
  await router.push({ name: 'user-help', params: { id: '' } })
  await nextTick()
  resultsHeading.value?.focus()
}

async function report(unresolved = false, useWord = false) {
  const userId = auth.user?.id
  if (!canReport.value || userId === undefined || moving.value) return
  moving.value = true
  const session = auth.token
  const opened = detail.value
  const key = readKey
  const unresolvedEvent = unresolvedKey
  const draft: ReportSuggestion =
    unresolved && opened
      ? { ...opened.reportSuggestion }
      : { categoryId: sentCategory.value || undefined, description: useWord ? sentWord.value : undefined }
  async function recordUnresolved(item: FaqDetail) {
    if (!item.feedbackContext) return false
    let viewed = await viewSent
    if (auth.user?.id !== userId || auth.token !== session) return false
    if (!viewed)
      viewed = await faqApi.feedback('VIEW', key, item.feedbackContext).then(
        () => true,
        () => false,
      )
    if (!viewed || auth.user?.id !== userId || auth.token !== session) return false
    return faqApi.feedback('UNRESOLVED', unresolvedEvent, item.feedbackContext).then(
      () => true,
      () => false,
    )
  }
  try {
    const feedback = unresolved && opened ? recordUnresolved(opened) : undefined
    const handoff = createFaqReportDraft(userId, session, draft, feedback)
    await router.push({ name: 'user-report', query: { handoff } })
  } finally {
    moving.value = false
  }
}

onBeforeUnmount(() => {
  searchRequest?.abort()
  detailRequest?.abort()
})
watch(
  () => auth.token,
  () => {
    revokeFaqReportDraft()
    readIds.clear()
    word.value = ''
    category.value = ''
    sentWord.value = ''
    sentCategory.value = ''
    searchKey.value = ''
    detailRequest?.abort()
    detail.value = undefined
    search()
  },
)
watch(selectedId, (id) => void loadDetail(id), { immediate: true })
void loadCategories()
searchKey.value = crypto.randomUUID()
void loadSearch()
</script>

<template>
  <main class="mobile-help mx-auto w-[92%] max-w-[1080px] space-y-4 py-6">
    <header class="mobile-help-heading flex flex-wrap items-center justify-between gap-3">
      <RouterLink
        :to="selectedId ? { name: 'user-help', params: { id: '' } } : '/user/home'"
        class="mobile-help-back hidden"
        aria-label="返回"
        ><Icon icon="ph:arrow-left"
      /></RouterLink>
      <h1 class="text-display font-bold">帮助中心</h1>
      <el-button v-if="canReport" type="primary" round class="!h-10 !px-4" :disabled="moving" @click="report()">
        <Icon icon="ph:plus" aria-hidden="true" class="mr-1" />直接报修
      </el-button>
    </header>

    <div v-if="!selectedId" class="mobile-help-hero min-[821px]:hidden">
      <h2>遇到什么问题？</h2>
      <img :src="guideBook" alt="" class="mobile-help-book" />
    </div>
    <form
      class="mobile-help-search flex-wrap items-center gap-3"
      :class="selectedId ? 'hidden lg:flex' : 'flex'"
      aria-label="搜索帮助问题"
      @submit.prevent="search"
    >
      <div class="grid w-full gap-1 sm:w-80">
        <label for="faq-search" class="sr-only">搜索关键词</label>
        <el-input id="faq-search" v-model="word" clearable placeholder="搜索问题关键词" @clear="search">
          <template #prefix><Icon icon="ph:magnifying-glass" aria-hidden="true" /></template>
        </el-input>
        <p v-if="inputError" class="text-body-sm text-danger-fg" role="alert">{{ inputError }}</p>
      </div>
      <DirectorySelect
        v-model="category"
        class="min-w-32"
        label="故障分类"
        :options="categoryOptions"
        @change="search"
      />
      <el-button native-type="submit" round class="!h-control !px-4">
        <Icon icon="ph:magnifying-glass" aria-hidden="true" class="mr-1" />搜索
      </el-button>
      <el-button v-if="categoryFailure" type="primary" link @click="loadCategories">重新加载分类</el-button>
    </form>

    <div class="grid min-w-0 gap-4 lg:grid-cols-[minmax(0,35fr)_minmax(0,65fr)]">
      <section
        class="mobile-help-results min-w-0 rounded-table border border-line bg-surface p-4"
        :class="selectedId ? 'hidden lg:block' : 'block'"
        :aria-busy="searchLoading"
        aria-labelledby="faq-results-heading"
      >
        <h2 id="faq-results-heading" ref="resultsHeading" tabindex="-1" class="mb-3 text-title font-semibold">
          {{ searched ? '查找结果' : '热门问题' }}
        </h2>
        <AppSkeleton v-if="searchLoading" variant="list" :rows="4" label="正在查找问题…" />
        <AdminEmptyState v-else-if="searchError" error icon="ph:cloud-slash" :title="searchError">
          <p v-if="trace" class="break-all text-caption text-ink-secondary">追踪号：{{ trace }}</p>
          <el-button round @click="loadSearch">重试</el-button>
        </AdminEmptyState>
        <template v-else>
          <p v-if="missFeedbackError" role="status" class="mb-2 text-body-sm text-ink-secondary">
            反馈未保存，不影响浏览。<button type="button" class="text-link" @click="recordMiss">重试反馈</button>
          </p>
          <div
            v-if="result?.degraded"
            role="status"
            class="mb-3 grid gap-2 rounded-control bg-warning-bg p-3 text-warning-fg"
          >
            <p>检索暂不可用，当前显示{{ visibleList.length ? '已核验的关键词' : '已核验的热门' }}结果。</p>
            <p v-if="trace" class="break-all text-caption">追踪号：{{ trace }}</p>
            <div><el-button round @click="loadSearch">重试</el-button></div>
          </div>
          <p
            v-else-if="result?.fallbackReason === 'CATEGORY_UNAVAILABLE'"
            role="status"
            class="mb-3 text-body-sm text-ink-secondary"
          >
            所选分类已不可用，可改选其他分类。
          </p>
          <ul v-if="visibleList.length" class="divide-y divide-line">
            <li v-for="item in visibleList" :key="item.id">
              <KnowledgeQuestionRow
                :title="item.question"
                :meta="categoryName(item.categoryId)"
                mobile-icon
                :selected="selectedId === item.id"
                @select="select(item)"
              />
            </li>
          </ul>
          <AdminEmptyState
            v-else
            icon="ph:magnifying-glass"
            :title="searched ? '未找到匹配的问题' : '暂无已发布的问题'"
          >
            <el-button v-if="canReport && canTransferWord" round :disabled="moving" @click="report(false, true)">
              带入搜索内容去报修
            </el-button>
          </AdminEmptyState>
          <el-pagination
            v-if="(result?.total ?? 0) > pageSize"
            class="mt-4"
            small
            layout="prev, pager, next"
            :pager-count="5"
            :current-page="page"
            :page-size="pageSize"
            :total="result?.total"
            @current-change="paginate"
          />
          <div v-if="recommendations.length" class="mt-4 border-t border-line pt-3">
            <h3 class="text-body font-semibold">
              {{ result?.recommendationScope === 'OTHER_CATEGORIES' ? '其他分类热门问题' : '热门推荐' }}
            </h3>
            <ul class="mt-2">
              <li v-for="item in recommendations" :key="item.id">
                <KnowledgeQuestionRow
                  :title="item.question"
                  :meta="categoryName(item.categoryId)"
                  :selected="selectedId === item.id"
                  @select="select(item)"
                />
              </li>
            </ul>
          </div>
        </template>
      </section>

      <section
        class="min-w-0 rounded-table border border-line bg-surface p-4 lg:p-6"
        :class="selectedId ? 'block' : 'hidden lg:block'"
        :aria-busy="detailLoading"
        aria-label="问题详情"
      >
        <el-button v-if="selectedId" round class="mb-4 lg:hidden" @click="backToList">返回问题列表</el-button>
        <AppSkeleton v-if="detailLoading" variant="text" :rows="4" label="正在核验问题详情…" />
        <div v-else-if="detailError" class="grid gap-3">
          <AdminEmptyState error icon="ph:cloud-slash" :title="detailError">
            <p v-if="detailTrace" class="break-all text-caption text-ink-secondary">追踪号：{{ detailTrace }}</p>
            <div class="flex flex-wrap justify-center gap-2">
              <el-button round @click="loadDetail(selectedId)">重试</el-button>
              <el-button v-if="canReport" round :disabled="moving" @click="report()">直接报修</el-button>
            </div>
          </AdminEmptyState>
          <div v-if="detailFallback.length">
            <h3 class="font-semibold">其他已核验的热门问题</h3>
            <ul>
              <li v-for="item in detailFallback" :key="item.id">
                <KnowledgeQuestionRow
                  :title="item.question"
                  :meta="categoryName(item.categoryId)"
                  :selected="selectedId === item.id"
                  @select="select(item)"
                />
              </li>
            </ul>
          </div>
        </div>
        <article v-else-if="detail" class="grid gap-4">
          <header>
            <el-tag size="small" type="info" effect="light" class="mb-2">{{ categoryName(detail.categoryId) }}</el-tag>
            <h2 ref="heading" tabindex="-1" class="break-words text-display font-semibold focus:outline-none">
              {{ detail.question }}
            </h2>
          </header>
          <p v-if="detailNotice" class="rounded-control bg-warning-bg p-3 text-body text-warning-fg">
            {{ detailNotice }}
          </p>
          <p v-if="detail.answer && !detailNotice" class="whitespace-pre-wrap break-words text-body">
            {{ detail.answer }}
          </p>
          <p v-else-if="!detailNotice" class="text-body text-ink-secondary">暂无解决说明，可提交报修。</p>
          <div v-if="feedbackError" class="text-body-sm text-ink-secondary" role="status">
            反馈未保存，不影响报修。
            <button
              type="button"
              class="min-h-touch text-link focus-visible:shadow-focus"
              @click="saveView(detail, readKey)"
            >
              重试反馈
            </button>
          </div>
          <div v-if="canReport" class="flex justify-end border-t border-line pt-4">
            <el-button type="primary" round :loading="moving" @click="report(true)">未解决，去报修</el-button>
          </div>
        </article>
        <AdminEmptyState v-else icon="ph:book-open-text" title="选择一个问题查看详情" />
      </section>
    </div>
  </main>
</template>
