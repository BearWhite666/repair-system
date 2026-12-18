<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElMessage, type ButtonInstance, type FormInstance, type FormRules } from 'element-plus'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import type { Category, CategoryStatus } from '@/types/category'
import { landingRoute } from '@/router/landing'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const rows = ref<Category[]>([])
const page = ref(1)
const size = ref(20)
const total = ref(0)
const loading = ref(false)
const busy = ref(false)
const loadError = ref('')
const editor = ref(false)
const selected = ref<Category>()
const confirmRow = ref<Category>()
const action = ref<'delete' | 'ENABLED' | 'DISABLED'>('DISABLED')
const dialogError = ref('')
const fieldError = ref('')
const stale = ref(false)
const referenced = ref(false)
const navOpen = ref(false)
const summary = ref<HTMLElement>()
const formRef = ref<FormInstance>()
const confirmCancel = ref<ButtonInstance>()
const form = reactive({ name: '', description: '', sortOrder: 0, status: 'ENABLED' as CategoryStatus })
const confirmTitle = computed(() => actionName.value + '分类“' + (confirmRow.value?.name ?? '') + '”')
const actionName = computed(() => (action.value === 'delete' ? '删除' : action.value === 'ENABLED' ? '启用' : '停用'))
let requestId = 0

const rules: FormRules = {
  name: [
    {
      validator: (_rule, value: string, done) => {
        const n = [...value.trim()].length
        done(n < 1 || n > 64 ? new Error('名称需为 1–64 字') : undefined)
      },
      trigger: 'blur',
    },
  ],
  description: [
    {
      validator: (_rule, value: string, done) => {
        done([...value.trim()].length > 255 ? new Error('说明最多 255 字') : undefined)
      },
      trigger: 'blur',
    },
  ],
  sortOrder: [
    {
      validator: (_rule, value: number, done) => {
        done(
          !Number.isInteger(value) || value < -2147483648 || value > 2147483647
            ? new Error('请输入合法整数排序值')
            : undefined,
        )
      },
      trigger: 'blur',
    },
  ],
}

/** 显示服务端追踪编号或明确的本地编号。 */
function errorText(error: unknown) {
  const e = error as ApiError
  return `${e.message || '操作失败'}（${e.traceId ? '编号 ' + e.traceId : '本地编号 ' + (e.code ?? 'NETWORK')}）`
}

/** 会话权限变更后清理管理数据。 */
async function forbidden(error: unknown) {
  if ((error as ApiError).code !== 40301) return false
  rows.value = []
  editor.value = false
  confirmRow.value = undefined
  ElMessage.error('无权访问分类管理')
  const user = await auth.fetchMe().catch(() => null)
  if (!user) {
    await auth.logout().catch(() => undefined)
    await router.replace('/login')
  } else if (user.roles.includes('ADMIN')) {
    loadError.value = errorText(error)
  } else {
    await router.replace({ ...landingRoute(user), query: { denied: 'admin' } })
  }
  return true
}

/** 只使用最后发起的读取结果，分页越界时退至末页。 */
async function load() {
  const id = ++requestId
  loading.value = true
  try {
    const result = await categoryApi.page(page.value, size.value)
    if (id !== requestId) return false
    total.value = result.total
    const last = Math.max(1, Math.ceil(total.value / size.value))
    if (page.value > last) {
      page.value = last
      return await load()
    }
    rows.value = result.items
    loadError.value = ''
    return true
  } catch (error) {
    if (id === requestId && !(await forbidden(error))) loadError.value = errorText(error)
    return false
  } finally {
    if (id === requestId) loading.value = false
  }
}

/** 打开当前行的独立草稿。 */
function open(row?: Category) {
  selected.value = row ? { ...row } : undefined
  Object.assign(form, {
    name: row?.name ?? '',
    description: row?.description ?? '',
    sortOrder: row?.sortOrder ?? 0,
    status: row?.status ?? 'ENABLED',
  })
  dialogError.value = ''
  fieldError.value = ''
  stale.value = false
  editor.value = true
  nextTick(() => formRef.value?.clearValidate())
}

/** 打开危险或状态操作确认。 */
function ask(row: Category, target: typeof action.value) {
  confirmRow.value = { ...row }
  action.value = target
  dialogError.value = ''
  stale.value = false
  referenced.value = false
}

/** 写失败时保留草稿，并要求冲突或超时后重新读取。 */
async function failed(error: unknown) {
  if (await forbidden(error)) return
  const e = error as ApiError
  dialogError.value = errorText(error)
  if (e.reason === 'CATEGORY_NAME_DUPLICATE') fieldError.value = '分类名称已存在'
  referenced.value = e.reason === 'CATEGORY_REFERENCED'
  stale.value = e.code === 40901 || e.code === 40401 || !e.code
  if (!e.code) dialogError.value = '结果待核实，请刷新列表。' + dialogError.value
  await nextTick()
  summary.value?.focus()
}

/** 重新读取冲突记录，明确丢弃旧草稿后才继续。 */
async function reloadRecord() {
  if (!(await load())) return
  const current = selected.value ?? confirmRow.value
  const row = rows.value.find((item) => item.id === current?.id)
  if (editor.value && row) open(row)
  else {
    editor.value = false
    confirmRow.value = undefined
  }
}

/** 保存通过校验的表单，写成功后只刷新读取。 */
async function save() {
  if (busy.value || stale.value) return
  if (!(await formRef.value?.validate().catch(() => false))) {
    dialogError.value = '请检查标记的字段'
    await nextTick()
    summary.value?.focus()
    return
  }
  busy.value = true
  dialogError.value = ''
  fieldError.value = ''
  try {
    const input = { ...form, name: form.name.trim(), description: form.description.trim() || null }
    if (selected.value) await categoryApi.update(selected.value, input)
    else await categoryApi.create(input)
    editor.value = false
    ElMessage.success('分类已保存，按排序值展示')
    await load()
  } catch (error) {
    await failed(error)
  } finally {
    busy.value = false
  }
}

/** 执行经过确认的单次操作。 */
async function confirm() {
  if (!confirmRow.value || busy.value || stale.value || referenced.value) return
  busy.value = true
  try {
    if (action.value === 'delete') await categoryApi.delete(confirmRow.value)
    else await categoryApi.status(confirmRow.value, action.value)
    confirmRow.value = undefined
    ElMessage.success('操作成功')
    await load()
  } catch (error) {
    await failed(error)
  } finally {
    busy.value = false
  }
}

/** 翻页重载。 */
function changePage(value: number) {
  page.value = value
  void load()
}

/** 被引用后重新确认停用。 */
function switchToDisable() {
  action.value = 'DISABLED'
  referenced.value = false
  dialogError.value = ''
}

/** 正常退出登录。 */
async function logout() {
  await auth.logout()
  await router.replace('/login')
}

onMounted(load)
</script>

<template>
  <div class="min-h-screen bg-page text-ink">
    <aside
      class="fixed inset-y-0 left-0 z-sticky hidden w-12 border-r border-line bg-surface-sidebar md:block lg:w-sidebar"
    >
      <div class="flex h-14 items-center gap-3 px-3 lg:px-6">
        <Icon icon="ph:wrench" class="h-6 w-6 shrink-0 text-primary" aria-hidden="true" />
        <span class="hidden font-semibold lg:block">校园报修</span>
      </div>
      <nav class="mt-6 px-1 lg:px-3" aria-label="管理导航">
        <el-tooltip content="故障分类" placement="right">
          <router-link
            to="/admin/categories"
            aria-current="page"
            aria-label="故障分类"
            class="flex min-h-11 items-center gap-3 rounded-md bg-primary-subtle px-3 text-link focus-visible:shadow-focus"
          >
            <Icon icon="ph:squares-four" class="h-5 w-5 shrink-0" aria-hidden="true" />
            <span class="hidden text-body lg:block">故障分类</span>
          </router-link>
        </el-tooltip>
      </nav>
    </aside>
    <div class="md:pl-12 lg:pl-sidebar">
      <header
        class="sticky top-0 z-sticky flex h-12 items-center justify-between border-b border-line bg-surface-header px-4 md:h-14 md:px-6"
      >
        <div class="flex items-center gap-2">
          <el-button class="!h-11 !w-11 md:!hidden" aria-label="打开导航" text @click="navOpen = true"
            ><Icon icon="ph:list" class="h-5 w-5"
          /></el-button>
          <span class="text-body-sm text-ink-secondary">管理后台</span>
          <span class="hidden text-caption text-ink-caption sm:inline">/ 基础资料</span>
        </div>
        <div class="flex items-center gap-2">
          <span class="hidden text-body-sm text-ink-secondary sm:inline">{{ auth.user?.displayName }}</span>
          <el-button text class="!min-h-11" @click="logout">退出登录</el-button>
        </div>
      </header>
      <main class="mx-auto max-w-[1440px] p-4 md:p-6">
        <div class="mb-6 flex flex-wrap items-start justify-between gap-4">
          <div>
            <h1 class="text-page-title font-semibold">故障分类</h1>
            <p class="mt-2 text-body-sm text-ink-secondary">维护报修分类，统一表单与历史工单中的分类名称。</p>
          </div>
          <el-button type="primary" size="large" :disabled="loading || !!loadError" @click="open()">
            <Icon icon="ph:plus" class="mr-2 h-4 w-4" aria-hidden="true" />新增分类
          </el-button>
        </div>
        <div
          v-if="loadError"
          role="alert"
          class="mb-4 flex flex-wrap items-center gap-3 rounded-md border border-line-danger bg-danger-bg p-4 text-body-sm text-danger-fg"
        >
          <span>{{ rows.length ? '数据未刷新。' : '' }}{{ loadError }}</span>
          <el-button :loading="loading" @click="load">重试</el-button>
        </div>
        <section
          aria-label="分类列表"
          :aria-busy="loading"
          class="overflow-hidden rounded-lg border border-line bg-surface shadow-card"
        >
          <div class="flex items-center justify-between border-b border-line-divider px-4 py-3 text-body-sm">
            <span class="font-medium"
              >全部分类 <span class="ml-2 font-mono text-ink-caption">{{ total }}</span></span
            >
            <span class="text-caption text-ink-caption">按排序值升序</span>
          </div>
          <div class="overflow-x-auto" tabindex="0" aria-label="分类表格，可横向滚动">
            <el-table
              :data="rows"
              :cell-style="{ padding: '0' }"
              :header-cell-style="{ padding: '0' }"
              row-key="id"
              class="!w-full [&_.cell]:!py-0 [&_.cell]:!leading-10 [&_thead_.cell]:!leading-9"
              :empty-text="loadError ? '分类加载失败' : '暂无分类'"
            >
              <template #empty>
                <el-skeleton v-if="loading" animated class="p-6">
                  <template #template>
                    <div class="grid gap-3 py-2">
                      <el-skeleton-item v-for="n in 5" :key="n" variant="text" class="!h-4 !w-full" />
                    </div>
                  </template>
                </el-skeleton>
                <div v-else class="flex flex-col items-center gap-3 py-8">
                  <Icon icon="ph:tray" class="h-12 w-12 text-ink-caption" aria-hidden="true" />
                  <p>{{ loadError ? '分类加载失败' : '暂无分类' }}</p>
                </div>
              </template>
              <el-table-column prop="name" label="分类名称" min-width="150">
                <template #default="{ row }"
                  ><span class="font-medium">{{ row.name }}</span></template
                >
              </el-table-column>
              <el-table-column label="状态" width="100">
                <template #default="{ row }">
                  <el-tag
                    class="!rounded-pill"
                    :type="row.status === 'ENABLED' ? 'success' : 'info'"
                    :class="
                      row.status === 'DISABLED'
                        ? '!rounded-pill !border-transparent !bg-neutral-bg !text-neutral-fg'
                        : '!rounded-pill !border-transparent !bg-success-bg !text-success-fg'
                    "
                    >{{ row.status === 'ENABLED' ? '启用' : '停用' }}</el-tag
                  >
                </template>
              </el-table-column>
              <el-table-column label="排序" width="85">
                <template #default="{ row }"
                  ><span class="font-mono">{{ row.sortOrder }}</span></template
                >
              </el-table-column>
              <el-table-column prop="description" label="说明" min-width="180" show-overflow-tooltip>
                <template #default="{ row }"
                  ><span class="text-ink-secondary">{{ row.description || '—' }}</span></template
                >
              </el-table-column>
              <el-table-column label="操作" width="220">
                <template #default="{ row }">
                  <div class="flex items-center gap-1">
                    <el-button
                      link
                      type="primary"
                      class="!m-0 !min-h-11 !px-2 md:!min-h-10"
                      :disabled="busy || loading || !!loadError"
                      :aria-label="'编辑' + row.name"
                      @click="open(row)"
                      >编辑</el-button
                    >
                    <el-button
                      link
                      class="!m-0 !min-h-11 !px-2 md:!min-h-10"
                      :disabled="busy || loading || !!loadError"
                      :aria-label="(row.status === 'ENABLED' ? '停用' : '启用') + row.name"
                      @click="ask(row, row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED')"
                      >{{ row.status === 'ENABLED' ? '停用' : '启用' }}</el-button
                    >
                    <el-button
                      link
                      type="danger"
                      class="!m-0 !min-h-11 !px-2 md:!min-h-10"
                      :disabled="busy || loading || !!loadError"
                      :aria-label="'删除' + row.name"
                      @click="ask(row, 'delete')"
                      >删除</el-button
                    >
                  </div>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div class="flex flex-wrap items-center justify-between gap-3 border-t border-line-divider p-4">
            <span class="text-caption text-ink-caption">停用分类仍保留历史记录</span>
            <el-pagination
              :current-page="page"
              :page-size="size"
              :total="total"
              :pager-count="5"
              layout="prev, pager, next"
              :disabled="loading || busy"
              @current-change="changePage"
            />
          </div>
        </section>
      </main>
    </div>

    <el-drawer v-model="navOpen" title="校园报修" direction="ltr" size="240px">
      <router-link
        to="/admin/categories"
        class="block rounded-md bg-primary-subtle p-3 text-link"
        @click="navOpen = false"
        >故障分类</router-link
      >
    </el-drawer>

    <el-dialog
      v-model="editor"
      :title="selected ? '编辑分类' : '新增分类'"
      width="560px"
      class="!max-w-[calc(100%-32px)] !rounded-lg !p-6 !max-h-[calc(100dvh-64px)] overflow-y-auto"
      modal-class="!bg-[var(--bx-mask-soft)]"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
    >
      <div
        v-if="dialogError"
        ref="summary"
        role="alert"
        tabindex="-1"
        class="mb-4 break-words rounded-md bg-danger-bg p-3 text-body-sm text-danger-fg focus:shadow-focus"
      >
        {{ dialogError }}
        <a v-if="!stale" href="#category-name" class="ml-2 underline">检查分类名称</a>
      </div>
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="save">
        <el-form-item label="分类名称" prop="name" :error="fieldError">
          <el-input
            id="category-name"
            v-model="form.name"
            size="large"
            :disabled="busy || stale"
            aria-describedby="category-name-error"
          />
          <template #error="{ error }"
            ><p id="category-name-error" class="el-form-item__error" role="alert">{{ error }}</p></template
          >
        </el-form-item>
        <el-form-item label="说明" prop="description">
          <el-input
            class="[&_.el-textarea__inner]:min-h-[88px]"
            id="category-description"
            v-model="form.description"
            type="textarea"
            :rows="4"
            :disabled="busy || stale"
            aria-describedby="category-description-error"
          />
          <template #error="{ error }"
            ><p id="category-description-error" class="el-form-item__error" role="alert">{{ error }}</p></template
          >
        </el-form-item>
        <el-form-item label="排序值" prop="sortOrder">
          <el-input-number
            id="category-sort"
            v-model="form.sortOrder"
            :min="-2147483648"
            :max="2147483647"
            :precision="0"
            size="large"
            :disabled="busy || stale"
            aria-describedby="category-sort-hint category-sort-error"
          />
          <p id="category-sort-hint" class="mt-1 w-full text-caption text-ink-caption">
            数值越小越靠前，相同值按创建顺序排列。
          </p>
          <template #error="{ error }"
            ><p id="category-sort-error" class="el-form-item__error" role="alert">{{ error }}</p></template
          >
        </el-form-item>
        <el-form-item v-if="!selected" label="初始状态">
          <el-radio-group v-model="form.status" :disabled="busy">
            <el-radio value="ENABLED">启用</el-radio><el-radio value="DISABLED">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="selected" label="当前状态">
          <el-tag
            :type="selected.status === 'ENABLED' ? 'success' : 'info'"
            class="!rounded-pill !border-transparent"
            :class="
              selected.status === 'ENABLED' ? '!bg-success-bg !text-success-fg' : '!bg-neutral-bg !text-neutral-fg'
            "
          >
            {{ selected.status === 'ENABLED' ? '启用' : '停用' }}
          </el-tag>
          <span class="ml-2 text-caption text-ink-caption">可在列表中更改状态</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="busy" size="large" @click="editor = false">取消</el-button>
        <el-button v-if="stale" size="large" @click="reloadRecord">重新加载（放弃草稿）</el-button>
        <el-button v-else type="primary" size="large" :loading="busy" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      :model-value="!!confirmRow"
      :title="confirmTitle"
      width="400px"
      class="!max-w-[calc(100%-32px)] !rounded-lg !p-5"
      modal-class="!bg-[var(--bx-mask-soft)]"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      @update:model-value="confirmRow = undefined"
      @opened="confirmCancel?.$el.focus()"
    >
      <p class="mb-3 break-words text-body font-medium">{{ confirmRow?.name }}</p>
      <p class="text-body-sm text-ink-secondary">
        {{
          action === 'delete'
            ? '删除后无法恢复，有工单或 FAQ 引用时无法删除。'
            : action === 'DISABLED'
              ? '新报修将无法选择，历史工单仍保留分类名。'
              : '启用后，新报修可以选择该分类。'
        }}
      </p>
      <div
        v-if="dialogError"
        ref="summary"
        role="alert"
        tabindex="-1"
        class="mt-4 break-words rounded-md bg-danger-bg p-3 text-body-sm text-danger-fg focus:shadow-focus"
      >
        {{ dialogError }}
      </div>
      <template #footer>
        <el-button ref="confirmCancel" size="large" :disabled="busy" @click="confirmRow = undefined">取消</el-button>
        <el-button v-if="stale" size="large" @click="reloadRecord">重新加载</el-button>
        <el-button v-else-if="referenced && confirmRow?.status === 'ENABLED'" size="large" @click="switchToDisable"
          >改为停用</el-button
        >
        <el-button
          v-else-if="!referenced"
          :type="action === 'delete' ? 'danger' : 'primary'"
          size="large"
          :loading="busy"
          @click="confirm"
          >{{ actionName }}</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>
