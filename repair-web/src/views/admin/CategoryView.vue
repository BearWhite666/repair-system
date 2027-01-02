<script setup lang="ts">
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import trash from '@iconify-icons/ph/trash'
import AdminPage from '@/components/AdminPage.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElMessage, type ButtonInstance, type FormInstance, type FormRules } from 'element-plus'
import { categoryApi } from '@/api/category'
import type { ApiError } from '@/api/http'
import type { Category, CategoryStatus } from '@/types/category'
import { landingRoute } from '@/router/landing'
import { useAuthStore } from '@/stores/auth'

import glyph0 from '@iconify-icons/ph/wrench'
import glyph1 from '@iconify-icons/ph/drop'
import glyph2 from '@iconify-icons/ph/lightning'
import glyph3 from '@iconify-icons/ph/lightbulb'
import glyph4 from '@iconify-icons/ph/plug'
import glyph5 from '@iconify-icons/ph/door'
import glyph6 from '@iconify-icons/ph/armchair'
import glyph7 from '@iconify-icons/ph/buildings'
import glyph8 from '@iconify-icons/ph/snowflake'
import glyph9 from '@iconify-icons/ph/desktop'
import glyph10 from '@iconify-icons/ph/projector-screen'
import glyph11 from '@iconify-icons/ph/wifi-high'
import glyph12 from '@iconify-icons/ph/gear'
import glyph13 from '@iconify-icons/ph/hammer'
import glyph14 from '@iconify-icons/ph/squares-four'
const icons = [
  { key: 'wrench', label: '通用', glyph: glyph0 },
  { key: 'drop', label: '水管', glyph: glyph1 },
  { key: 'lightning', label: '电路', glyph: glyph2 },
  { key: 'lightbulb', label: '照明', glyph: glyph3 },
  { key: 'plug', label: '插座', glyph: glyph4 },
  { key: 'door', label: '门窗', glyph: glyph5 },
  { key: 'armchair', label: '家具', glyph: glyph6 },
  { key: 'buildings', label: '楼宇', glyph: glyph7 },
  { key: 'snowflake', label: '空调', glyph: glyph8 },
  { key: 'desktop', label: '电脑', glyph: glyph9 },
  { key: 'projector-screen', label: '投影', glyph: glyph10 },
  { key: 'wifi-high', label: '网络', glyph: glyph11 },
  { key: 'gear', label: '设备', glyph: glyph12 },
  { key: 'hammer', label: '木工', glyph: glyph13 },
  { key: 'squares-four', label: '其他', glyph: glyph14 },
]
function selectedIcon(key?: string) {
  return icons.find((item) => item.key === key) ?? icons[0]!
}
const picking = ref(false)
function chooseIcon(key: string) {
  form.icon = key
  picking.value = false
}
const auth = useAuthStore()
const router = useRouter()
const rows = ref<Category[]>([])
const page = ref(1)
const size = ref(10)
const pageSizeOptions = [10, 20, 50].map((value) => ({ value, label: value + ' 条 / 页' }))
const query = ref('')
const filter = ref<CategoryStatus | ''>('')
const tabs = [
  { label: '全部分类', value: '' },
  { label: '启用', value: 'ENABLED' },
  { label: '停用', value: 'DISABLED' },
] as const
let timer: ReturnType<typeof setTimeout>
function search() {
  clearTimeout(timer)
  changePage(1)
}
function schedule() {
  clearTimeout(timer)
  timer = setTimeout(search, 300)
}
function switchTab(value: CategoryStatus | '') {
  filter.value = value
  search()
}
onBeforeUnmount(() => clearTimeout(timer))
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
const summary = ref<HTMLElement>()
const formRef = ref<FormInstance>()
const confirmCancel = ref<ButtonInstance>()
const form = reactive({ name: '', description: '', icon: 'wrench', sortOrder: 0, status: 'ENABLED' as CategoryStatus })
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
}

/** 显示服务端追踪编号或明确的本地编号。 */
function errorText(error: unknown) {
  const e = error as ApiError
  // 后端不可达没有服务端诊断编号，不为纯加载失败展示伪编号。
  if (!e.traceId && e.code == null) return e.message || '服务暂不可用'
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
    const result = await categoryApi.page(page.value, size.value, query.value.trim(), filter.value)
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
  picking.value = false
  Object.assign(form, {
    name: row?.name ?? '',
    description: row?.description ?? '',
    icon: selectedIcon(row?.icon).key,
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
    ElMessage.success('分类已保存')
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

onMounted(load)
</script>

<template>
  <div>
    <AdminPage title="故障分类" class="directory">
      <template #badge
        ><span class="directory-count">{{ total }}</span></template
      >
      <template #actions>
        <el-button type="primary" size="large" :disabled="loading || !!loadError" @click="open()">
          <Icon icon="ph:plus" class="h-4 w-4" aria-hidden="true" />新增分类
        </el-button>
      </template>
      <div class="segments" role="group" aria-label="分类状态">
        <button v-for="tab in tabs" :key="tab.value" :aria-pressed="filter === tab.value" @click="switchTab(tab.value)">
          {{ tab.label }}
        </button>
      </div>
      <form class="tools" @submit.prevent="search">
        <el-input
          v-model="query"
          aria-label="搜索分类名称"
          placeholder="搜索分类名称"
          maxlength="64"
          clearable
          @input="schedule"
        >
          <template #prefix
            ><button aria-label="查询"><Icon icon="ph:magnifying-glass" /></button></template
        ></el-input>
      </form>
      <div
        v-if="loadError && rows.length"
        role="alert"
        class="mb-2 flex flex-wrap items-center gap-2 text-body-sm text-ink-secondary"
      >
        <span>{{ rows.length ? '数据未刷新。' : '' }}{{ loadError }}</span>
        <el-button :loading="loading" @click="load">重试</el-button>
      </div>
      <section aria-label="分类列表" :aria-busy="loading" class="user-table-card" tabindex="0">
        <table class="md:min-w-[600px]">
          <thead class="max-md:sr-only">
            <tr>
              <th class="!pl-4 max-md:!h-auto">分类名称</th>
              <th class="w-1/5">状态</th>
              <th class="text-right">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr class="max-md:grid max-md:grid-cols-[1fr_auto] max-md:items-center" v-for="row in rows" :key="row.id">
              <td class="!pl-4 max-md:!h-auto">
                <div class="flex items-center gap-3 py-2">
                  <Icon
                    :icon="selectedIcon(row.icon).glyph"
                    aria-hidden="true"
                    class="h-10 w-10 shrink-0 rounded-xl bg-primary-subtle p-2 text-link"
                  />
                  <div class="min-w-0">
                    <strong class="block font-semibold">{{ row.name }}</strong><small
                      v-if="row.description"
                      class="line-clamp-2"
                      :title="row.description"
                      >{{ row.description }}</small
                    >
                  </div>
                </div>
              </td>
              <td class="max-md:!h-auto max-md:!pr-4">
                <span class="status" :class="{ off: row.status === 'DISABLED' }">{{
                  row.status === 'ENABLED' ? '启用' : '停用'
                }}</span>
              </td>
              <td class="md:w-px max-md:col-span-2 max-md:!h-auto max-md:border-none max-md:pb-3">
                <div class="row-tools whitespace-nowrap max-md:mx-auto">
                  <button :disabled="busy || loading || !!loadError" :aria-label="'编辑' + row.name" @click="open(row)">
                    <Icon icon="ph:pencil-simple" />编辑
                  </button>
                  <button
                    :disabled="busy || loading || !!loadError"
                    :aria-label="(row.status === 'ENABLED' ? '停用' : '启用') + row.name"
                    @click="ask(row, row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED')"
                  >
                    <Icon :icon="row.status === 'ENABLED' ? 'ph:prohibit' : 'ph:check-circle'" />{{
                      row.status === 'ENABLED' ? '停用' : '启用'
                    }}
                  </button>
                  <button
                    class="text-danger-fg"
                    :disabled="busy || loading || !!loadError"
                    :aria-label="'删除' + row.name"
                    @click="ask(row, 'delete')"
                  >
                    <Icon :icon="trash" />删除
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
        <el-skeleton v-if="loading && !rows.length" animated class="p-6"
          ><template #template><el-skeleton-item v-for="n in 5" :key="n" variant="text" /></template
        ></el-skeleton>
        <AdminEmptyState v-else-if="loadError" error icon="ph:cloud-slash" :title="loadError" class="p-4">
          <el-button round :loading="loading" @click="load">重试</el-button>
        </AdminEmptyState>
        <AdminEmptyState
          v-else-if="!rows.length"
          icon="ph:folder-open"
          :title="query || filter ? '没有匹配的分类' : '暂无分类'"
          class="p-4"
        />
      </section>
      <footer class="mt-4 flex flex-wrap items-center gap-2 text-body-sm text-ink-caption">
        <span class="mr-auto">共 {{ total }} 个分类</span>
        <DirectorySelect
          v-model="size"
          class="directory-select--page"
          label="每页条数"
          :options="pageSizeOptions"
          pill
          @change="search"
        />
        <el-pagination
          :current-page="page"
          :page-size="size"
          :total="total"
          :pager-count="5"
          layout="prev, pager, next"
          :disabled="loading || busy"
          @current-change="changePage"
        /></footer
    ></AdminPage>

    <el-dialog
      v-model="editor"
      :title="selected ? '编辑分类' : '新增分类'"
      align-center
      class="reference-dialog !max-h-[calc(100dvh-64px)] overflow-y-auto"
      modal-class="!bg-[var(--bx-mask-soft)]"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
    >
      <template #header="{ titleId }"
        ><AdminDialogHeading
          :id="titleId"
          :title="selected ? '编辑分类' : '新增分类'"
          :icon="selected ? 'ph:pencil-simple' : 'ph:plus'"
          subtitle="设置分类名称、说明和图标"
      /></template>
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
            :aria-describedby="formRef?.getField('name')?.validateState === 'error' ? 'category-name-error' : undefined"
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
            :aria-describedby="
              formRef?.getField('description')?.validateState === 'error' ? 'category-description-error' : undefined
            "
          />
          <template #error="{ error }"
            ><p id="category-description-error" class="el-form-item__error" role="alert">{{ error }}</p></template
          >
        </el-form-item>
        <el-form-item label="分类图标">
          <el-button
            :disabled="busy || stale"
            :aria-expanded="picking"
            aria-label="选择分类图标"
            @click="picking = !picking"
          >
            <Icon :icon="selectedIcon(form.icon).glyph" class="mr-2 h-5 w-5 text-link" />{{
              selectedIcon(form.icon).label
            }}<Icon icon="ph:caret-down" class="ml-2"
          /></el-button>
          <div v-if="picking" role="group" aria-label="预设图标" class="mt-2 grid w-full grid-cols-5 gap-1">
            <button
              v-for="item in icons"
              :key="item.key"
              type="button"
              :disabled="busy || stale"
              :aria-pressed="item.key === form.icon"
              class="flex flex-col items-center rounded-lg py-1 text-caption"
              :class="item.key === form.icon ? 'bg-primary text-primary-on' : 'text-ink-secondary hover:text-link'"
              @click="chooseIcon(item.key)"
            >
              <Icon :icon="item.glyph" class="h-5 w-5" />{{ item.label }}
            </button>
          </div>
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
      class="!max-w-[calc(100%-32px)] !rounded-dialog !p-5"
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

<style scoped src="./directory.css"></style>
<style scoped src="./admin-segments.css"></style>

<style scoped>
.tools :deep(.el-input__wrapper) {
  min-height: var(--bx-size-control);
  box-shadow: var(--bx-shadow-input);
}
.tools :deep(.is-focus) {
  box-shadow: var(--bx-shadow-input-focus);
}

@media (width < 768px) {
  .tools .el-input {
    width: 100%;
  }
  tr {
    border-top: 1px solid var(--bx-border-divider);
  }
  td {
    border: none;
  }
  .row-tools button {
    height: var(--bx-size-touch);
  }
}
</style>
