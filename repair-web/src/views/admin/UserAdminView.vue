<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createUser,
  getUser,
  organizations,
  resetUserPassword,
  setUserStatus,
  updateUser,
  users,
  type AccountStatus,
  type Organization,
  type PersonType,
  type Role,
  type User,
  type UserInput,
} from '@/api/users'

const roles: Record<Role, string> = { REPORTER: '报修人', WORKER: '维修工', ADMIN: '管理员' }
const statusLabels: Record<AccountStatus, string> = { ACTIVE: '启用', DISABLED: '禁用' }
const filters = reactive({ q: '', role: '', status: '' })
const applied = ref({ ...filters })
const page = ref(1)
const size = 20
const total = ref(0)
const rows = ref<User[]>([])
const options = ref<Organization[]>([])
const loading = ref(true)
const optionsLoading = ref(false)
const saving = ref(false)
const actionId = ref<string>()
const loadError = ref('')
const optionsError = ref('')
const formError = ref('')
const dialog = ref(false)
const editing = ref<User>()
const savedNumber = ref('')
let generation = 0

const year = new Date().getFullYear()
const form = reactive({
  username: '',
  displayName: '',
  phone: '',
  building: '',
  department: '',
  personType: 'STUDENT' as PersonType,
  role: 'REPORTER' as Role,
  status: 'ACTIVE' as AccountStatus,
  startYear: year,
  orgCode: '',
})
const roleOptions = computed(() =>
  !editing.value && form.personType === 'STUDENT' ? (['REPORTER'] as Role[]) : (Object.keys(roles) as Role[]),
)

function label(error: unknown) {
  return error instanceof Error ? error.message : '操作失败，请重试'
}

async function load() {
  const request = ++generation
  loading.value = true
  loadError.value = ''
  try {
    const result = await users({ ...applied.value, page: page.value, size })
    if (request !== generation) return
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    if (request === generation) loadError.value = label(error)
  } finally {
    if (request === generation) loading.value = false
  }
}

function search() {
  applied.value = { ...filters, q: filters.q.trim() }
  page.value = 1
  void load()
}

async function loadOptions() {
  optionsLoading.value = true
  optionsError.value = ''
  try {
    options.value = await organizations()
  } catch (error) {
    optionsError.value = label(error)
  } finally {
    optionsLoading.value = false
  }
}

function create() {
  editing.value = undefined
  formError.value = ''
  Object.assign(form, {
    username: '',
    displayName: '',
    phone: '',
    building: '',
    department: '',
    personType: 'STUDENT',
    role: 'REPORTER',
    status: 'ACTIVE',
    startYear: year,
    orgCode: '',
  })
  dialog.value = true
  void loadOptions()
}

async function edit(row: User) {
  if (actionId.value) return
  actionId.value = row.id
  try {
    const detail = await getUser(row.id)
    editing.value = detail
    formError.value = ''
    Object.assign(form, {
      username: detail.username,
      displayName: detail.displayName,
      role: detail.role,
      phone: detail.phone ?? '',
      department: detail.department ?? '',
      building: detail.building ?? '',
    })
    dialog.value = true
  } catch (error) {
    ElMessage.error(label(error))
  } finally {
    actionId.value = undefined
  }
}

async function save() {
  if (saving.value) return
  formError.value = ''
  if (!form.username.trim() || !form.displayName.trim() || (!editing.value && !form.orgCode)) {
    formError.value = '请填写用户名、姓名和所属组织'
    return
  }
  saving.value = true
  const input: UserInput = {
    username: form.username.trim(),
    displayName: form.displayName.trim(),
    role: form.role,
    phone: form.phone,
    building: form.building,
  }
  try {
    if (editing.value) {
      await updateUser(editing.value.id, {
        ...input,
        version: editing.value.version,
        department: form.department,
      })
      ElMessage.success('用户资料已保存')
    } else {
      const created = await createUser({
        ...input,
        personType: form.personType,
        status: form.status,
        startYear: form.startYear,
        orgCode: form.orgCode,
      })
      savedNumber.value = created.employeeNo
      page.value = 1
    }
    dialog.value = false
    await load()
  } catch (error) {
    formError.value = label(error)
  } finally {
    saving.value = false
  }
}

async function confirmAction(row: User, mode: 'status' | 'reset') {
  if (actionId.value) return
  const target: AccountStatus = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  const title = mode === 'reset' ? '重置密码' : statusLabels[target] + '账号'
  const consequence =
    mode === 'reset'
      ? '密码将恢复为学号或工号，旧会话会失效，下次登录必须改密。'
      : target === 'DISABLED'
        ? '该账号将无法登录。维修工会从后续派单候选中移除。'
        : '启用后可以重新登录，旧会话不会恢复。'
  actionId.value = row.id
  try {
    const confirmation = ElMessageBox.confirm(row.displayName + '（' + row.employeeNo + '）。' + consequence, title, {
      confirmButtonText: '确认' + title,
      cancelButtonText: '取消',
      type: 'warning',
      autofocus: false,
      buttonSize: 'large',
      customClass: 'user-action-confirm',
      cancelButtonClass: 'user-action-cancel',
    })
    await nextTick()
    await new Promise<void>((resolve) => requestAnimationFrame(() => resolve()))
    document.querySelector<HTMLButtonElement>('.user-action-confirm .user-action-cancel')?.focus()
    await confirmation
    if (mode === 'reset') await resetUserPassword(row.id, row.version)
    else await setUserStatus(row.id, target, row.version)
    ElMessage.success(title + '成功')
    await load()
  } catch (error) {
    if (error instanceof Error) ElMessage.error(label(error))
  } finally {
    actionId.value = undefined
  }
}

function rowAction(row: User, command: string) {
  if (command === 'status' || command === 'reset') void confirmAction(row, command)
}

onMounted(load)
</script>

<template>
  <main class="flex w-full min-w-0 flex-col gap-4 p-4 md:p-6">
    <header class="user-header flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="text-2xl font-semibold">用户管理</h1>
        <p class="mt-1">查询用户、维护账号与角色。</p>
      </div>
      <nav class="flex flex-wrap gap-2" aria-label="管理操作">
        <RouterLink class="user-import-link" to="/admin/users/import">
          <Icon icon="ph:upload-simple" class="h-4 w-4" aria-hidden="true" />
          批量导入
        </RouterLink>
        <el-button class="!h-11" type="primary" @click="create">
          <Icon icon="ph:plus" class="mr-1.5 h-4 w-4" aria-hidden="true" />
          新建用户
        </el-button>
      </nav>
    </header>
    <el-alert
      v-if="savedNumber"
      class="user-header"
      title="已创建账号"
      type="success"
      show-icon
      @close="savedNumber = ''"
    >
      学号 / 工号：<code>{{ savedNumber }}</code
      >。首次登录必须改密。
    </el-alert>
    <el-card class="user-table-card !rounded-lg !shadow-card" shadow="never">
      <form class="user-filters flex flex-wrap items-end gap-3" @submit.prevent="search">
        <label class="grid gap-1"
          >关键词
          <input v-model="filters.q" maxlength="64" class="rounded border px-2 py-1" placeholder="姓名、用户名、学工号"
        /></label>
        <label class="grid gap-1"
          >角色
          <select v-model="filters.role" class="rounded border px-2 py-1">
            <option value="">全部</option>
            <option v-for="(name, role) in roles" :key="role" :value="role">{{ name }}</option>
          </select></label
        >
        <label class="grid gap-1"
          >状态
          <select v-model="filters.status" class="rounded border px-2 py-1">
            <option value="">全部</option>
            <option v-for="(name, status) in statusLabels" :key="status" :value="status">{{ name }}</option>
          </select></label
        >
        <el-button native-type="submit">查询</el-button>
      </form>
      <p v-if="loading" class="user-loading mt-4" role="status">正在加载用户列表…</p>
      <p v-else-if="loadError" role="alert" class="mt-3">
        {{ loadError }} <el-button text @click="load">重试</el-button>
      </p>
      <template v-else>
        <div class="mt-4 overflow-x-auto">
          <el-table :data="rows" row-key="id" empty-text="没有符合条件的用户">
            <el-table-column label="用户" min-width="105">
              <template #default="{ row }">
                <strong class="user-name">{{ row.displayName }}</strong>
                <div class="user-number">{{ row.employeeNo }}</div>
              </template>
            </el-table-column>
            <el-table-column label="账号" min-width="72">
              <template #default="{ row }">
                <span>{{ statusLabels[row.status as AccountStatus] }}</span>
                <div class="user-detail">{{ roles[row.role as Role] }} · {{ row.username }}</div>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" align="right" class-name="user-actions-cell">
              <template #default="{ row }">
                <div class="flex items-center justify-end gap-1">
                  <button type="button" class="user-row-action" :disabled="!!actionId" @click="edit(row)">编辑</button>
                  <el-dropdown
                    trigger="click"
                    placement="bottom-end"
                    :disabled="!!actionId"
                    @command="(command: string) => rowAction(row, command)"
                  >
                    <button
                      type="button"
                      class="user-row-action user-more"
                      aria-label="更多操作"
                      :disabled="!!actionId"
                    >
                      <Icon icon="ph:dots-three" class="h-5 w-5" aria-hidden="true" />
                    </button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item command="status">
                          <Icon
                            :icon="row.status === 'ACTIVE' ? 'ph:prohibit' : 'ph:check-circle'"
                            class="mr-2 h-4 w-4"
                            aria-hidden="true"
                          />
                          {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
                        </el-dropdown-item>
                        <el-dropdown-item command="reset" divided>
                          <Icon icon="ph:key" class="mr-2 h-4 w-4" aria-hidden="true" />
                          重置密码
                        </el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div class="user-pagination flex flex-wrap items-center justify-between gap-2">
          <span class="user-detail">共 {{ total }} 条</span>
          <el-pagination
            v-model:current-page="page"
            :page-size="size"
            :total="total"
            layout="prev, pager, next"
            :pager-count="5"
            @current-change="load"
          />
        </div>
      </template>
    </el-card>

    <el-dialog
      v-model="dialog"
      :title="editing ? '编辑用户' : '新建用户'"
      width="min(560px, 92vw)"
      top="5vh"
      :close-on-click-modal="!saving"
    >
      <form class="user-form grid" @submit.prevent="save">
        <div class="user-fields grid gap-3 overflow-y-auto">
          <p v-if="editing">
            学号 / 工号：<code>{{ editing.employeeNo }}</code>
          </p>
          <p v-else>学号或工号保存后自动生成，不需要手填。</p>
          <p v-if="formError" role="alert">{{ formError }}</p>
          <label class="grid gap-1"
            >用户名 <input v-model="form.username" required maxlength="64" class="rounded border px-2 py-1"
          /></label>
          <label class="grid gap-1"
            >姓名 <input v-model="form.displayName" required maxlength="64" class="rounded border px-2 py-1"
          /></label>
          <label v-if="!editing" class="grid gap-1"
            >身份类型
            <select v-model="form.personType" class="rounded border px-2 py-1" @change="form.role = 'REPORTER'">
              <option value="STUDENT">学生</option>
              <option value="STAFF">员工</option>
            </select>
          </label>
          <label class="grid gap-1"
            >角色
            <select v-model="form.role" class="rounded border px-2 py-1">
              <option v-for="role in roleOptions" :key="role" :value="role">{{ roles[role] }}</option>
            </select></label
          >
          <template v-if="!editing">
            <label class="grid gap-1"
              >{{ form.personType === 'STUDENT' ? '入学年份' : '入职年份' }}
              <input
                v-model.number="form.startYear"
                type="number"
                required
                min="1000"
                :max="year"
                class="rounded border px-2 py-1"
              />
            </label>
            <label class="grid gap-1"
              >所属组织
              <select v-model="form.orgCode" required class="rounded border px-2 py-1">
                <option value="">请选择</option>
                <option v-for="item in options" :key="item.orgCode" :value="item.orgCode">
                  {{ item.collegeName }} / {{ item.departmentName }}（{{ item.orgCode }}）
                </option>
              </select>
            </label>
            <p v-if="optionsError || (!optionsLoading && !options.length)" role="alert">
              {{ optionsError || '尚未配置学校组织代码' }} <el-button text @click="loadOptions">重试</el-button>
            </p>
            <label class="grid gap-1"
              >状态
              <select v-model="form.status" class="rounded border px-2 py-1">
                <option v-for="(name, status) in statusLabels" :key="status" :value="status">{{ name }}</option>
              </select></label
            >
          </template>
          <label v-else class="grid gap-1"
            >当前部门 <input v-model="form.department" maxlength="128" class="rounded border px-2 py-1"
          /></label>
          <label class="grid gap-1"
            >电话 <input v-model="form.phone" maxlength="32" class="rounded border px-2 py-1"
          /></label>
          <label class="grid gap-1"
            >楼栋 <input v-model="form.building" maxlength="64" class="rounded border px-2 py-1"
          /></label>
        </div>
        <div class="user-footer flex justify-end gap-2">
          <el-button :disabled="saving" @click="dialog = false">取消</el-button>
          <el-button type="primary" native-type="submit" :loading="saving" :disabled="!editing && optionsLoading"
            >保存</el-button
          >
        </div>
      </form>
    </el-dialog>
  </main>
</template>

<style scoped>
.user-import-link,
.user-row-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 44px;
  border-radius: var(--bx-radius-md);
  font-weight: var(--bx-font-medium);
}
.user-import-link {
  gap: var(--bx-space-compact);
  padding: 0 var(--bx-space-3);
  border: 1px solid var(--bx-border-default);
  background: var(--bx-color-surface);
  color: var(--bx-text-primary);
}
.user-row-action {
  min-width: 44px;
  color: var(--bx-color-link);
}
.user-more {
  color: var(--bx-text-secondary);
}
.user-import-link:hover,
.user-row-action:hover:not(:disabled) {
  background: var(--bx-color-primary-subtle);
}
.user-import-link:focus-visible,
.user-row-action:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.user-row-action:disabled {
  color: var(--bx-text-disabled);
  cursor: not-allowed;
}
.user-table-card :deep(.user-actions-cell .cell) {
  padding-inline: var(--bx-space-1);
}
.user-pagination {
  margin-top: var(--bx-space-3);
  padding-top: var(--bx-space-3);
  border-top: 1px solid var(--bx-border-divider);
}
.user-loading {
  min-height: 6rem;
  display: grid;
  place-items: center;
  padding: var(--bx-space-3);
  border-block: 1px solid var(--bx-border-divider);
  color: var(--bx-text-secondary);
}
.user-name {
  display: block;
  font-weight: var(--bx-font-semibold);
  overflow-wrap: anywhere;
}
.user-number,
.user-detail {
  color: var(--bx-text-secondary);
  overflow-wrap: anywhere;
}
.user-filters :is(input, select),
.user-fields :is(input, select) {
  border-color: var(--bx-border-input);
}
.user-filters :is(input, select):hover,
.user-fields :is(input, select):hover {
  border-color: var(--bx-border-input-hover);
}
.user-filters input:focus-visible,
.user-filters select:focus-visible,
.user-fields input:focus-visible,
.user-fields select:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 1px;
}
.user-fields {
  max-height: min(65dvh, 34rem);
  padding: var(--bx-space-1) var(--bx-space-compact) var(--bx-space-3) var(--bx-space-1);
  scrollbar-gutter: stable;
}
.user-footer {
  padding-top: var(--bx-space-3);
  border-top: 1px solid var(--bx-border-default);
}
@media (min-width: 768px) {
  .user-fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .user-fields > p {
    grid-column: 1 / -1;
  }
}
@media (max-width: 767px) {
  .user-fields input,
  .user-fields select,
  .user-filters input,
  .user-filters select,
  .user-footer :deep(.el-button),
  .user-filters :deep(.el-button) {
    min-height: 44px;
  }
  .user-table-card :deep(.el-card__body) {
    padding: var(--bx-space-3);
  }
  .user-table-card :deep(.el-table .cell) {
    padding-inline: var(--bx-space-1);
  }
  .user-table-card :deep(.el-dropdown .el-button) {
    min-height: 44px;
  }
}
</style>
