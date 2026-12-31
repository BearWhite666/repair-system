<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import { faqApi, type FaqDetail, type FaqItem, type FaqSearch, type ReportSuggestion } from '@/api/knowledge'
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
  <main class="mx-auto w-[92%] max-w-[1080px] space-y-5 py-6">
    <header class="flex flex-wrap items-start justify-between gap-3">
      <div>
        <h1 class="text-display font-semibold">帮助中心</h1>
        <p class="mt-1 text-body text-ink-secondary">按故障分类或关键词，查找适合你情况的说明。</p>
      </div>
      <el-button v-if="canReport" round :disabled="moving" @click="report()">直接报修</el-button>
    </header>

    <form
      class="grid gap-3 rounded-xl border border-line bg-surface p-4 sm:grid-cols-6 sm:items-end lg:grid"
      :class="{ hidden: selectedId }"
      @submit.prevent="search"
    >
      <div class="grid gap-1 sm:col-span-2">
        <label id="faq-category-label" for="faq-category" class="text-body-sm text-ink-secondary">故障分类</label>
        <el-select
          id="faq-category"
          v-model="category"
          aria-labelledby="faq-category-label"
          placeholder="全部分类"
          @change="search"
        >
          <el-option label="全部分类" value="" />
          <el-option v-for="item in categories" :key="item.id" :label="item.name" :value="item.id" />
        </el-select>
        <button v-if="categoryFailure" type="button" class="text-left text-body-sm text-link" @click="loadCategories">
          重新加载分类
        </button>
      </div>
      <div class="grid gap-1 sm:col-span-3">
        <label for="faq-search" class="text-body-sm text-ink-secondary">搜索关键词</label>
        <el-input id="faq-search" v-model="word" clearable placeholder="例如：照明、网络" @clear="search" />
        <p v-if="inputError" class="text-body-sm text-danger-fg" role="alert">{{ inputError }}</p>
      </div>
      <el-button type="primary" native-type="submit" round class="w-full">搜索</el-button>
    </form>

    <div class="grid min-w-0 gap-4 lg:grid-cols-5">
      <section
        class="min-w-0 rounded-xl border border-line bg-surface p-4 lg:col-span-2 lg:block"
        :class="{ hidden: selectedId }"
        :aria-busy="searchLoading"
        aria-labelledby="faq-results-heading"
      >
        <h2 id="faq-results-heading" ref="resultsHeading" tabindex="-1" class="mb-3 text-title font-semibold">
          {{ searched ? '查找结果' : '热门问题' }}
        </h2>
        <p v-if="searchLoading" role="status" class="text-body text-ink-secondary">正在查找问题…</p>
        <div v-else-if="searchError" role="alert" class="grid gap-2 rounded-control bg-warning-bg p-3 text-warning-fg">
          <p>{{ searchError }}</p>
          <p v-if="trace" class="break-all text-caption">追踪号：{{ trace }}</p>
          <div><el-button round @click="loadSearch">重试</el-button></div>
        </div>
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
              <button
                type="button"
                class="grid min-h-touch w-full min-w-0 gap-1 rounded-control px-3 py-2 text-left hover:bg-row-hover focus-visible:shadow-focus"
                :class="selectedId === item.id ? 'bg-row-selected' : ''"
                :aria-current="selectedId === item.id ? 'true' : undefined"
                @click="select(item)"
              >
                <span class="break-words font-semibold">{{ item.question }}</span>
                <span class="text-caption text-ink-secondary">{{ categoryName(item.categoryId) }}</span>
              </button>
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
                <button
                  type="button"
                  class="min-h-touch break-words text-left text-link focus-visible:shadow-focus"
                  @click="select(item)"
                >
                  {{ item.question }}
                </button>
              </li>
            </ul>
          </div>
        </template>
      </section>

      <section
        class="min-w-0 rounded-xl border border-line bg-surface p-4 lg:col-span-3 lg:block lg:p-6"
        :class="{ hidden: !selectedId }"
        :aria-busy="detailLoading"
        aria-label="问题详情"
      >
        <el-button v-if="selectedId" round class="mb-4 lg:hidden" @click="backToList">返回问题列表</el-button>
        <p v-if="detailLoading" role="status" class="text-body text-ink-secondary">正在核验问题详情…</p>
        <div v-else-if="detailError" role="alert" class="grid gap-3">
          <h2 class="text-title font-semibold">暂时不能查看这个问题</h2>
          <p class="text-body text-ink-secondary">{{ detailError }}</p>
          <p v-if="detailTrace" class="break-all text-caption text-ink-secondary">追踪号：{{ detailTrace }}</p>
          <div class="flex flex-wrap gap-2">
            <el-button round @click="loadDetail(selectedId)">重试</el-button>
            <el-button v-if="canReport" round :disabled="moving" @click="report()">直接报修</el-button>
          </div>
          <div v-if="detailFallback.length">
            <h3 class="font-semibold">其他已核验的热门问题</h3>
            <ul>
              <li v-for="item in detailFallback" :key="item.id">
                <button
                  type="button"
                  class="min-h-touch text-left text-link focus-visible:shadow-focus"
                  @click="select(item)"
                >
                  {{ item.question }}
                </button>
              </li>
            </ul>
          </div>
        </div>
        <article v-else-if="detail" class="grid gap-4">
          <header>
            <p class="mb-1 text-caption text-ink-secondary">来源：FAQ · {{ categoryName(detail.categoryId) }}</p>
            <h2 ref="heading" tabindex="-1" class="break-words text-display font-semibold">{{ detail.question }}</h2>
          </header>
          <p v-if="detail.notice" class="rounded-control bg-warning-bg p-3 text-body text-warning-fg">
            {{ detail.notice }}
          </p>
          <template v-if="detail.selfHelpAllowed && detail.steps.length">
            <h3 class="text-title-sm font-semibold">可以安全确认的信息</h3>
            <ol class="grid list-decimal gap-3 pl-5">
              <li v-for="step in detail.steps" :key="step.actionId" class="pl-2">
                <p class="font-medium">{{ step.title }}</p>
                <p class="mt-1 text-body text-ink-secondary">{{ step.instruction }}</p>
              </li>
            </ol>
          </template>
          <p v-else-if="!detail.notice" class="text-body text-ink-secondary">不建议自行处理，可转人工报修。</p>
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
          <div v-if="canReport" class="border-t border-line pt-4">
            <el-button type="primary" round :loading="moving" @click="report(true)">未解决，去报修</el-button>
          </div>
        </article>
        <AdminEmptyState v-else icon="ph:book-open-text" title="选择一个问题查看详情" />
      </section>
    </div>
  </main>
</template>
