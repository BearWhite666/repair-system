<script setup lang="ts">
import AdminPage from '@/components/AdminPage.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import BuildingTreeSelect from '@/components/BuildingTreeSelect.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import { Icon } from '@iconify/vue'
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import UserImportDialog from './UserImportDialog.vue'
import { ElMessage } from 'element-plus'
import {
  createUser,
  getUser,
  organizations,
  buildingOptions,
  type BuildingOption,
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

const route = useRoute()
const router = useRouter()
const roles: Record<Role, string> = { REPORTER: '报修人', WORKER: '维修人员', ADMIN: '管理员' }
const statusLabels: Record<AccountStatus, string> = { ACTIVE: '启用', DISABLED: '禁用' }
const statusChoices = (Object.keys(statusLabels) as AccountStatus[]).map((value) => ({
  value,
  label: statusLabels[value],
}))
const personChoices: { value: PersonType; label: string }[] = [
  { value: 'STUDENT', label: '学生' },
  { value: 'STAFF', label: '教职工' },
]
const filters = reactive({ q: '', role: '', status: '', personType: '', department: '' })
const applied = ref({ ...filters })
const page = ref(1)
const pageSizes = [10, 20, 50] as const
const size = ref<number>(pageSizes[0])
const pageSizeKey = 'bx_user_page_size'
const cancelButton = ref<{ $el: HTMLButtonElement }>()
const total = ref(0)
const rows = ref<User[]>([])
const options = ref<Organization[]>([])
const buildings = ref<BuildingOption[]>([])
const buildingsBusy = ref(false)
const buildingsError = ref('')
const organizationChanged = ref(false)
const buildingChanged = ref(false)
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
  buildingCode: '',
  personType: 'STUDENT' as PersonType,
  role: 'REPORTER' as Role,
  status: 'ACTIVE' as AccountStatus,
  startYear: year,
  orgCode: '',
})
const roleOptions = computed(() =>
  (editing.value ? editing.value.personType : form.personType) === 'STUDENT'
    ? (['REPORTER'] as Role[])
    : (Object.keys(roles) as Role[]),
)

const activePersonType = computed(() => (editing.value ? editing.value.personType : form.personType))
const orgLabel = computed(() => (activePersonType.value === 'STUDENT' ? '所属院系' : '所属部门'))
function allowedOrganizations(personType: PersonType | null | undefined) {
  return options.value.filter((option) => personType && option.personType === personType)
}
function organizationChoices(personType: PersonType | null | undefined) {
  return allowedOrganizations(personType).map((option) => ({
    value: option.orgCode,
    label: option.collegeName + ' / ' + option.departmentName + '（' + option.orgCode + '）',
  }))
}
const affiliationChoices = computed(() => organizationChoices(activePersonType.value))
const shownOrganization = computed({
  get() {
    if (organizationChanged.value || !editing.value) return form.orgCode
    const previous = editing.value
    if (previous.currentOrgCode)
      return affiliationChoices.value.some((option) => option.value === previous.currentOrgCode)
        ? previous.currentOrgCode
        : ''
    const matching = allowedOrganizations(previous.personType).filter(
      (option) => option.departmentName === previous.department,
    )
    return matching.length === 1 ? matching[0].orgCode : ''
  },
  set(value: string) {
    form.orgCode = value
    organizationChanged.value = true
  },
})
const shownBuilding = computed({
  get() {
    if (buildingChanged.value || !editing.value) return form.buildingCode
    const previous = editing.value
    if (previous.buildingCode)
      return buildings.value.some((leaf) => leaf.buildingCode === previous.buildingCode) ? previous.buildingCode : ''
    const matching = buildings.value.filter((leaf) => leaf.buildingName === previous.building)
    return matching.length === 1 ? matching[0].buildingCode : ''
  },
  set(value: string) {
    form.buildingCode = value
    buildingChanged.value = true
  },
})
function changePersonType() {
  form.role = 'REPORTER'
  form.orgCode = ''
  organizationChanged.value = false
}
async function loadBuildings() {
  if (buildingsBusy.value) return
  buildingsBusy.value = true
  buildingsError.value = ''
  try {
    buildings.value = await buildingOptions()
  } catch (error) {
    buildingsError.value = label(error)
  } finally {
    buildingsBusy.value = false
  }
}

function label(error: unknown) {
  return error instanceof Error ? error.message : '操作失败，请重试'
}

async function load() {
  clearTimeout(timer)
  selected.value = []
  const request = ++generation
  loading.value = true
  loadError.value = ''
  try {
    const result = await users({ ...applied.value, page: page.value, size: size.value })
    if (request !== generation) return
    if (!result.items.length && page.value > 1) {
      page.value = Math.max(1, Math.ceil(result.total / size.value))
      if (page.value < result.page) {
        await load()
        return
      }
    }
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    if (request === generation) {
      rows.value = []
      total.value = 0
      loadError.value = label(error)
    }
  } finally {
    if (request === generation) loading.value = false
  }
}

function search() {
  clearTimeout(timer)
  filters.role = tabs[tab.value].role
  filters.personType = tabs[tab.value].personType
  applied.value = { ...filters, q: filters.q.trim() }
  page.value = 1
  void load()
}

async function loadOptions() {
  if (optionsLoading.value) return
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
  organizationChanged.value = false
  buildingChanged.value = false
  Object.assign(form, {
    username: '',
    displayName: '',
    phone: '',
    buildingCode: '',
    personType: 'STUDENT',
    role: 'REPORTER',
    status: 'ACTIVE',
    startYear: year,
    orgCode: '',
  })
  dialog.value = true
  if (!options.value.length) void loadOptions()
  void loadBuildings()
}

async function edit(row: User) {
  if (actionId.value || working.value) return
  actionId.value = row.id
  try {
    const detail = await getUser(row.id)
    editing.value = detail
    formError.value = ''
    organizationChanged.value = false
    buildingChanged.value = false
    Object.assign(form, {
      username: detail.username,
      displayName: detail.displayName,
      role: detail.role,
      phone: detail.phone ?? '',
      orgCode: '',
      buildingCode: '',
    })
    dialog.value = true
    if (!options.value.length) void loadOptions()
    void loadBuildings()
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
    ...(buildingChanged.value
      ? form.buildingCode
        ? { buildingCode: form.buildingCode }
        : { clearBuilding: true }
      : {}),
  }
  try {
    if (editing.value) {
      await updateUser(editing.value.id, {
        ...input,
        version: editing.value.version,
        ...(organizationChanged.value ? { currentOrgCode: form.orgCode } : {}),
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

const selected = ref<User[]>([])
const tab = ref(0)
const tabs = [
  { label: '全部用户', role: '', personType: '' },
  { label: '学生', role: 'REPORTER', personType: 'STUDENT' },
  { label: '教职工', role: 'REPORTER', personType: 'STAFF' },
  { label: '维修人员', role: 'WORKER', personType: '' },
  { label: '管理员', role: 'ADMIN', personType: '' },
]
const departments = computed(() =>
  Array.from(
    new Set(
      [
        ...options.value.map((o) => o.departmentName),
        ...rows.value.map((u) => u.department),
        filters.department,
      ].filter((v): v is string => !!v),
    ),
  ),
)
const departmentOptions = computed(() => [
  { value: '', label: '全部组织' },
  ...departments.value.map((name) => ({ value: name, label: name })),
])
const directoryStatus = [
  { value: '', label: '账号状态' },
  { value: 'ACTIVE', label: '正常' },
  { value: 'DISABLED', label: '已停用' },
]
const pageSizeOptions = pageSizes.map((value) => ({ value, label: value + ' 条 / 页' }))
const importOpen = ref(false)
const titles = { department: '所属组织', role: '角色', status: '账号状态', login: '最近登录' }
const columnIcons = { department: 'ph:buildings', role: 'ph:users', status: 'ph:check-circle', login: 'ph:clock' }
const defaults = { department: true, role: true, status: true, login: true }
const columns = ref({ ...defaults })
const draft = ref({ ...defaults })
const settings = ref(false)
const action = ref<'reset' | 'ACTIVE' | 'DISABLED' | 'department' | 'role'>('reset')
const actions = {
  reset: '重置密码',
  ACTIVE: '启用账号',
  DISABLED: '禁用账号',
  department: '调整组织',
  role: '分配角色',
}
const actionIcons = {
  reset: 'ph:key',
  ACTIVE: 'ph:check-circle',
  DISABLED: 'ph:prohibit',
  department: 'ph:buildings',
  role: 'ph:users',
}
const targets = ref<User[]>([])
const actionTitle = computed(() =>
  targets.value.length > 1 && ['ACTIVE', 'DISABLED'].includes(action.value)
    ? (action.value === 'ACTIVE' ? '批量启用 ' : '批量禁用 ') + targets.value.length + ' 个账号'
    : actions[action.value],
)
const confirming = ref(false)
const working = ref(false)
const department = ref('')
const role = ref<Role | ''>('')
const failures = ref<string[]>([])
const batchPersonType = computed(() => {
  const type = targets.value[0]?.personType
  return type && targets.value.every((target) => target.personType === type) ? type : undefined
})
const orgNameOptions = computed(() => organizationChoices(batchPersonType.value))
const roleChoices = computed(() =>
  (Object.keys(roles) as Role[]).map((value) => ({
    label: roles[value],
    value,
    disabled: value !== 'REPORTER' && targets.value.some((u) => u.personType === 'STUDENT'),
  })),
)
const enabledUsers = computed(() => selected.value.filter((u) => u.status === 'ACTIVE'))
const disabledUsers = computed(() => selected.value.filter((u) => u.status === 'DISABLED'))
let timer: ReturnType<typeof setTimeout>
function moveTab(event: KeyboardEvent) {
  const root = event.currentTarget
  if (!(root instanceof HTMLElement) || !(event.target instanceof HTMLButtonElement)) return
  const options = Array.from(root.querySelectorAll('button'))
  const here = options.indexOf(event.target)
  const offset = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0
  if (!offset && event.key !== 'Home' && event.key !== 'End') return
  event.preventDefault()
  const next =
    event.key === 'Home'
      ? 0
      : event.key === 'End'
        ? options.length - 1
        : (here + offset + options.length) % options.length
  selectTab(next)
  options[next]?.focus()
}
function selectTab(index: number) {
  tab.value = index
  search()
}
function schedule() {
  clearTimeout(timer)
  timer = setTimeout(search, 300)
}
let clearingDepartmentQuery = false
function changeDepartment() {
  if (route.query.department !== undefined) {
    const query = { ...route.query }
    delete query.department
    clearingDepartmentQuery = true
    void router.replace({ query }).finally(() => {
      clearingDepartmentQuery = false
    })
  }
  search()
}
watch(
  () => route.query.department,
  (value) => {
    if (route.name !== 'admin-users' || clearingDepartmentQuery) return
    filters.department = typeof value === 'string' ? value : ''
    tab.value = 0
    filters.q = ''
    filters.status = ''
    search()
  },
)
function clearFilters() {
  tab.value = 0
  filters.q = ''
  filters.department = ''
  filters.status = ''
  changeDepartment()
}
function changePageSize() {
  try {
    localStorage.setItem(pageSizeKey, String(size.value))
  } catch {
    /* Keep the current session preference. */
  }
  search()
}
function showColumns() {
  draft.value = { ...columns.value }
  settings.value = true
}
function applyColumns() {
  columns.value = { ...draft.value }
  try {
    localStorage.setItem('bx_user_columns', JSON.stringify(columns.value))
  } catch {
    /* Session only. */
  }
  settings.value = false
}
function loginTime(value: string | null) {
  if (!value) return '未登录'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  const now = new Date()
  const yesterday = new Date(now)
  yesterday.setDate(now.getDate() - 1)
  const day =
    date.toDateString() === now.toDateString()
      ? '今天'
      : date.toDateString() === yesterday.toDateString()
        ? '昨天'
        : date.toLocaleDateString('zh-CN', {
            year: date.getFullYear() === now.getFullYear() ? undefined : 'numeric',
            month: '2-digit',
            day: '2-digit',
          })
  return day + '  ' + date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
}
function roleText(user: User) {
  return user.role === 'REPORTER'
    ? user.personType === 'STUDENT'
      ? '学生'
      : user.personType === 'STAFF'
        ? '教职工'
        : roles.REPORTER
    : roles[user.role]
}
function exportList() {
  const encode = (s: string) => '"' + (/^[\s]*[=+@-]/.test(s) ? "'" : '') + s.replaceAll('"', '""') + '"'
  const csv = [
    ['姓名', '学号或工号', '所属组织', '角色', '账号状态', '最近登录'],
    ...selected.value.map((u) => [
      u.displayName,
      u.employeeNo,
      u.department || '',
      roleText(u),
      statusLabels[u.status],
      u.lastLoginAt || '',
    ]),
  ]
    .map((row) => row.map(encode).join(','))
    .join('\r\n')
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob(['\uFEFF', csv], { type: 'text/csv;charset=utf-8' }))
  link.download = '用户名单.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
function ask(mode: typeof action.value, list: User[]) {
  if (!list.length || working.value || actionId.value) return
  action.value = mode
  targets.value = [...list]
  department.value = ''
  role.value = ''
  confirming.value = true
}
async function confirmAction() {
  if (working.value) return
  const mode = action.value
  const newRole = role.value
  const newDepartment = department.value
  if ((mode === 'department' && (!newDepartment || !batchPersonType.value)) || (mode === 'role' && !role.value)) return
  working.value = true
  failures.value = []
  const errors: string[] = []
  let completed = 0
  try {
    for (const row of targets.value) {
      try {
        if (mode === 'reset') await resetUserPassword(row.id, row.version)
        else if (mode === 'ACTIVE' || mode === 'DISABLED') await setUserStatus(row.id, mode, row.version)
        else {
          const current = await getUser(row.id)
          if (current.version !== row.version) throw new Error('资料已更新，请重新选择')
          await updateUser(row.id, {
            username: current.username,
            displayName: current.displayName,
            role: mode === 'role' && newRole ? newRole : current.role,
            ...(mode === 'department' ? { currentOrgCode: newDepartment } : {}),
            phone: current.phone ?? '',
            version: current.version,
          })
        }
        completed++
      } catch (error) {
        errors.push(row.displayName + '（' + row.employeeNo + '）：' + label(error))
      }
    }
    failures.value = errors
    if (completed)
      ElMessage.success(actions[mode] + '成功' + (targets.value.length > 1 ? '（' + completed + ' 人）' : ''))
    confirming.value = false
    await load()
  } finally {
    working.value = false
  }
}
onBeforeUnmount(() => {
  clearTimeout(timer)
  generation++
})
onMounted(() => {
  try {
    const preferredSize = Number(localStorage.getItem(pageSizeKey))
    size.value = pageSizes.find((item) => item === preferredSize) ?? pageSizes[0]
    const saved = JSON.parse(localStorage.getItem('bx_user_columns') || '{}')
    for (const key of Object.keys(defaults) as (keyof typeof defaults)[])
      if (typeof saved[key] === 'boolean') columns.value[key] = saved[key]
  } catch {
    /* Ignore invalid preferences. */
  }
  void loadOptions()
  if (typeof route.query.department === 'string') {
    filters.department = route.query.department
    search()
  } else void load()
})
</script>
<template>
  <AdminPage title="用户管理" class="directory">
    <template #badge
      ><span class="directory-count">{{ total }}</span></template
    >
    <template #actions>
      <div class="directory-actions" role="group" aria-label="用户管理操作">
        <RouterLink class="import-records-link" to="/admin/users/import#import-history">
          <Icon icon="ph:clipboard-text" aria-hidden="true" />导入记录
        </RouterLink>
        <div class="directory-action-buttons">
          <el-button @click="importOpen = true"><Icon icon="ph:upload-simple" />批量导入</el-button>
          <el-button type="primary" @click="create"><Icon icon="ph:plus" />新建用户</el-button>
        </div>
      </div>
    </template>
    <div class="segments" role="group" aria-label="用户分类" @keydown="moveTab">
      <button
        v-for="({ label: name }, index) in tabs"
        :key="name"
        :aria-pressed="tab === index"
        :tabindex="tab === index ? 0 : -1"
        @click="selectTab(index)"
      >
        {{ name }}
      </button>
    </div>
    <el-alert v-if="savedNumber" class="mt-4" title="已创建账号" type="success" @close="savedNumber = ''"
      >学号 / 工号：{{ savedNumber }}，首次登录须修改密码。</el-alert
    >
    <el-alert
      v-if="failures.length"
      class="mt-4"
      type="error"
      :title="failures.length + ' 人操作失败'"
      @close="failures = []"
      ><p v-for="issue in failures" :key="issue">{{ issue }}</p></el-alert
    >
    <div v-if="selected.length" class="tools bulk">
      <strong class="text-link">本页已选 {{ selected.length }} 人</strong>
      <button @click="ask('department', selected)"><Icon icon="ph:buildings" />调整组织</button>
      <button @click="ask('role', selected)"><Icon icon="ph:users" />分配角色</button>
      <button @click="exportList"><Icon icon="ph:download-simple" />导出名单</button>
      <button class="enable" :disabled="!disabledUsers.length" @click="ask('ACTIVE', disabledUsers)">
        <Icon icon="ph:check-circle" />批量启用<small>{{ disabledUsers.length }}</small>
      </button>
      <button class="disable" :disabled="!enabledUsers.length" @click="ask('DISABLED', enabledUsers)">
        <Icon icon="ph:prohibit" />批量禁用<small>{{ enabledUsers.length }}</small>
      </button>
      <button class="cancel" @click="selected = []"><Icon icon="ph:x-circle" />取消选择</button>
    </div>
    <form v-else class="tools" @submit.prevent="search">
      <el-input
        v-model="filters.q"
        aria-label="搜索用户"
        placeholder="搜索姓名、学号或工号"
        maxlength="64"
        clearable
        @input="schedule"
        ><template #prefix
          ><button aria-label="查询"><Icon icon="ph:magnifying-glass" /></button></template
      ></el-input>
      <DirectorySelect
        v-model="filters.department"
        class="directory-select--organization"
        label="组织筛选"
        search-placeholder="搜索组织"
        :options="departmentOptions"
        :busy="optionsLoading"
        @opened="optionsError && loadOptions()"
        @change="changeDepartment"
      />
      <DirectorySelect
        v-model="filters.status"
        class="directory-select--status"
        label="账号状态"
        :options="directoryStatus"
        @change="search"
      />
      <button type="button" class="ml-auto flex items-center gap-2 text-link" @click="showColumns">
        <Icon icon="ph:sliders-horizontal" />列设置
      </button>
    </form>
    <div v-if="loadError" role="alert" class="empty text-danger-fg">
      {{ loadError }}<el-button @click="load">重试</el-button>
    </div>
    <div v-else-if="loading" role="status" class="empty">正在加载用户列表…</div>
    <div v-else class="user-table-card">
      <table>
        <thead>
          <tr>
            <th>
              <el-checkbox
                aria-label="全选本页"
                :disabled="!rows.length"
                :model-value="rows.length > 0 && selected.length === rows.length"
                :indeterminate="selected.length > 0 && selected.length < rows.length"
                @change="(v: boolean | string | number) => (selected = v ? [...rows] : [])"
              />
            </th>
            <th>用户</th>
            <th v-for="(name, key) in titles" v-show="columns[key]" :key="key">{{ name }}</th>
            <th class="text-right">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id" :class="{ chosen: selected.includes(row) }">
            <td><input v-model="selected" type="checkbox" :value="row" :aria-label="'选择' + row.displayName" /></td>
            <td>
              <div class="flex items-center gap-3">
                <UserAvatar :name="row.displayName" :identity="row.id" />
                <div class="min-w-0">
                  <strong class="block font-semibold">{{ row.displayName }}</strong><small>{{ row.employeeNo }}</small>
                </div>
              </div>
            </td>
            <td v-show="columns.department">{{ row.department || '—' }}</td>
            <td v-show="columns.role">{{ roleText(row) }}</td>
            <td v-show="columns.status">
              <span class="status" :class="{ off: row.status === 'DISABLED' }">{{
                row.status === 'ACTIVE' ? '正常' : '已停用'
              }}</span>
            </td>
            <td v-show="columns.login" class="whitespace-pre text-body-sm text-ink-caption">
              {{ loginTime(row.lastLoginAt) }}
            </td>
            <td>
              <div class="row-tools">
                <button :disabled="!!actionId" @click="edit(row)"><Icon icon="ph:pencil-simple" />编辑</button>
                <button :disabled="!!actionId" @click="ask('reset', [row])"><Icon icon="ph:key" />重置密码</button>
                <button
                  :disabled="!!actionId"
                  :class="row.status === 'ACTIVE' ? 'text-danger-fg' : 'text-success-fg'"
                  @click="ask(row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE', [row])"
                >
                  <Icon :icon="row.status === 'ACTIVE' ? 'ph:prohibit' : 'ph:check-circle'" />{{
                    row.status === 'ACTIVE' ? '禁用' : '启用'
                  }}
                </button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="!rows.length" class="empty">
        <Icon icon="ph:magnifying-glass" />没有符合条件的用户<button class="text-link" @click="clearFilters">
          清空筛选
        </button>
      </div>
    </div>
    <footer
      v-if="!loadError && !loading"
      class="user-pagination mt-4 flex flex-wrap items-center gap-2 text-body-sm text-ink-caption"
    >
      <span class="mr-auto">共 {{ total }} 位用户</span>
      <DirectorySelect
        v-model="size"
        class="directory-select--page"
        label="每页条数"
        :options="pageSizeOptions"
        pill
        @change="changePageSize"
      />
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        layout="prev, pager, next"
        :pager-count="5"
        @current-change="
          (n: number) => {
            page = n
            load()
          }
        "
      />
    </footer>
    <el-dialog v-model="settings" title="列设置" align-center class="reference-dialog">
      <template #header="{ titleId }"
        ><AdminDialogHeading
          :id="titleId"
          title="列设置"
          subtitle="选择要在用户列表中显示的列"
          icon="ph:sliders-horizontal"
      /></template>
      <div class="columns-pane">
        <label v-for="(name, key) in titles" :key="key" class="column-option">
          <Icon :icon="columnIcons[key]" width="18" aria-hidden="true" />
          <span class="column-name">{{ name }}</span>
          <input v-model="draft[key]" class="sr-only" type="checkbox" />
          <span class="column-track" aria-hidden="true" />
        </label>
      </div>
      <template #footer>
        <div class="columns-actions">
          <button type="button" class="columns-reset" @click="draft = { ...defaults }">
            <Icon icon="ph:arrow-counter-clockwise" width="16" aria-hidden="true" />全部显示
          </button>
          <el-button @click="settings = false">取消</el-button>
          <el-button type="primary" @click="applyColumns">应用</el-button>
        </div>
      </template>
    </el-dialog>
    <el-dialog
      v-model="confirming"
      :title="actionTitle"
      class="reference-dialog"
      align-center
      :show-close="!working"
      :close-on-click-modal="!working"
      :close-on-press-escape="!working"
      @opened="cancelButton?.$el.focus()"
    >
      <template #header="{ titleId }"
        ><AdminDialogHeading
          :id="titleId"
          :title="actionTitle"
          :subtitle="
            targets.length > 1
              ? '已选择 ' + targets.length + ' 人'
              : action === 'reset'
                ? '账号安全'
                : action === 'DISABLED' || action === 'ACTIVE'
                  ? '登录权限'
                  : '用户资料'
          "
          :icon="actionIcons[action]"
          :danger="action === 'DISABLED'"
      /></template>
      <div class="max-h-52 overflow-auto rounded-xl border border-line-divider bg-field">
        <div
          v-for="u in targets"
          :key="u.id"
          class="flex items-center gap-3 border-b border-line-divider p-4 last:border-none"
        >
          <UserAvatar class="!h-touch !w-touch text-title-sm" :name="u.displayName" :identity="u.id" />
          <div class="min-w-0 flex-1 break-all">
            <strong class="text-title-sm text-ink">{{ u.displayName }}</strong><small>{{ u.employeeNo }}</small>
          </div>
          <div class="max-w-[40%] break-all text-right">
            {{ u.department }}<small>{{ roleText(u) }}</small>
          </div>
        </div>
      </div>
      <DirectorySelect
        v-if="action === 'department'"
        v-model="department"
        :options="orgNameOptions"
        :disabled="working || !batchPersonType"
        class="mt-4"
        label="新组织"
        placeholder="选择新组织"
        search-placeholder="搜索组织"
        form
      />
      <p v-if="action === 'department' && !batchPersonType" role="status">请分别选择同一人员身份的账号再调整组织。</p>
      <DirectorySelect
        v-if="action === 'role'"
        v-model="role"
        :options="roleChoices"
        :disabled="working"
        class="mt-4"
        label="新角色"
        placeholder="选择新角色"
        form
      />
      <template #footer
        ><el-button ref="cancelButton" :disabled="working" @click="confirming = false">取消</el-button>
        <el-button
          :loading="working"
          :disabled="(action === 'role' && !role) || (action === 'department' && !department)"
          :type="action === 'DISABLED' ? 'danger' : 'primary'"
          @click="confirmAction"
          >{{
            action === 'reset'
              ? '重置密码'
              : action === 'DISABLED'
                ? '确认禁用'
                : action === 'ACTIVE'
                  ? '确认启用'
                  : action === 'department'
                    ? '确认调整组织'
                    : '确认分配角色'
          }}</el-button
        ></template
      >
    </el-dialog>
    <UserImportDialog v-model="importOpen" @closed="load" />
    <el-dialog
      v-model="dialog"
      :title="editing ? '编辑用户' : '新建用户'"
      class="reference-dialog"
      :class="{ 'reference-dialog--create-user': !editing }"
      align-center
      :show-close="!saving"
      :close-on-press-escape="!saving"
      :close-on-click-modal="!saving"
    >
      <template #header="{ titleId }"
        ><AdminDialogHeading
          :id="titleId"
          :title="editing ? '编辑用户' : '新建用户'"
          :subtitle="editing ? '学号或工号不可修改' : '填写用户信息并分配角色'"
          :icon="editing ? 'ph:pencil-simple' : 'ph:user-plus'"
      /></template>
      <form class="user-form grid" :class="{ 'user-form--create': !editing }" @submit.prevent="save">
        <div class="user-fields grid gap-3 overflow-y-auto">
          <p v-if="formError" role="alert">{{ formError }}</p>
          <label class="grid gap-1"
            >姓名 <input v-model="form.displayName" required maxlength="64" class="rounded border px-2 py-1"
          /></label>
          <div v-if="editing" class="grid gap-1">
            <span class="identifier-heading">
              学号或工号
              <span class="identity-tag" data-testid="account-identity">
                {{ personChoices.find((item) => item.value === editing?.personType)?.label ?? '身份待核对' }}
              </span>
            </span>
            <div class="identifier-value" data-testid="account-identifier">
              {{ editing.employeeNo }}
            </div>
          </div>
          <label class="grid gap-1"
            >用户名 <input v-model="form.username" required maxlength="64" class="rounded border px-2 py-1"
          /></label>
          <div v-if="!editing" class="grid gap-1">
            <span>学号或工号</span>
            <div class="identifier-value identifier-pending" data-testid="account-identifier">保存后自动生成</div>
          </div>
          <label v-if="!editing" class="grid gap-1"
            >身份类型
            <DirectorySelect
              v-model="form.personType"
              label="身份类型"
              :options="personChoices"
              :disabled="saving"
              form
              @change="changePersonType"
            />
          </label>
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
          </template>
          <label v-if="editing" class="grid gap-1"
            >电话 <input v-model="form.phone" maxlength="32" class="rounded border px-2 py-1"
          /></label>
          <div class="grid gap-1">
            <span>{{ activePersonType ? orgLabel : '所属组织' }}</span>
            <DirectorySelect
              v-model="shownOrganization"
              :label="activePersonType ? orgLabel : '所属组织'"
              :placeholder="editing?.department || '请选择'"
              :search-placeholder="'搜索' + orgLabel"
              :options="affiliationChoices"
              :busy="optionsLoading"
              :disabled="saving || !activePersonType"
              form
            />
            <p v-if="editing?.department && !shownOrganization" role="status">
              {{ activePersonType ? '原组织未匹配，未修改时保留。' : '人员身份待核对，未修改时保留原组织。' }}
            </p>
            <p v-if="optionsError || (!editing && !optionsLoading && !affiliationChoices.length)" role="alert">
              {{ optionsError || '尚未配置该身份的组织' }} <el-button text @click="loadOptions">重试</el-button>
            </p>
          </div>
          <label v-if="!editing" class="grid gap-1"
            >电话 <input v-model="form.phone" maxlength="32" class="rounded border px-2 py-1"
          /></label>
          <div class="grid gap-1">
            <span>楼栋</span>
            <BuildingTreeSelect
              v-model="shownBuilding"
              :options="buildings"
              :busy="buildingsBusy"
              :disabled="saving"
              :legacy="buildingChanged ? undefined : (editing?.building ?? undefined)"
            />
            <p v-if="editing?.building && !shownBuilding && !buildingChanged" role="status">
              原楼栋未匹配，未修改时保留。
            </p>
            <p v-if="buildingsError" role="alert">
              {{ buildingsError }} <el-button text @click="loadBuildings">重试</el-button>
            </p>
          </div>
          <label v-if="!editing" class="grid gap-1"
            >状态 <DirectorySelect v-model="form.status" label="状态" :options="statusChoices" :disabled="saving" form
          /></label>
          <div class="permission-field grid gap-1">
            <span>权限角色</span>
            <DirectorySelect
              v-model="form.role"
              label="权限角色"
              :options="roleOptions.map((value) => ({ label: roles[value], value }))"
              :disabled="saving"
              form
            />
            <small>决定此账号在系统中可执行的操作。</small>
          </div>
        </div>
        <div class="user-footer flex justify-end gap-2">
          <el-button :disabled="saving" @click="dialog = false">取消</el-button>
          <el-button type="primary" native-type="submit" :loading="saving" :disabled="!editing && optionsLoading"
            >保存</el-button
          >
        </div>
      </form>
    </el-dialog>
  </AdminPage>
</template>

<style scoped src="./directory.css"></style>
<style scoped>
.tools :deep(.el-input__wrapper) {
  min-height: var(--bx-size-control);
  box-shadow: var(--bx-shadow-input);
}
.tools :deep(.is-focus) {
  box-shadow: var(--bx-shadow-input-focus);
}

.column-option,
.columns-actions,
.columns-reset {
  display: flex;
  align-items: center;
}
.columns-pane {
  padding: 0 var(--bx-space-4);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-columns-pane);
  background: var(--bx-color-field);
}
.column-option {
  position: relative;
  gap: var(--bx-space-columns-label-gap);
  min-height: var(--bx-columns-row-height);
  cursor: pointer;
  color: var(--bx-text-primary);
  font-size: var(--bx-text-14);
}
.column-option + .column-option {
  border-top: 1px solid var(--bx-border-input);
}
.column-option > svg {
  flex: none;
  color: var(--bx-text-caption);
}
.column-name {
  flex: 1;
  min-width: 0;
}
.column-track {
  display: flex;
  flex: 0 0 var(--bx-columns-track-width);
  height: var(--bx-columns-track-height);
  align-items: center;
  padding: var(--bx-space-columns-track);
  border-radius: var(--bx-radius-xl);
  background: var(--bx-color-columns-switch-off);
}
.column-track::after {
  content: '';
  width: var(--bx-columns-knob-size);
  height: var(--bx-columns-knob-size);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-on-primary);
  box-shadow: var(--bx-shadow-columns-knob);
  transition: transform var(--bx-columns-toggle-duration) ease;
}
.column-option input:checked + .column-track {
  background: var(--bx-color-columns-switch-on);
}
.column-option input:checked + .column-track::after {
  transform: translateX(var(--bx-columns-knob-travel));
}
.column-option input:focus-visible + .column-track {
  box-shadow: var(--bx-shadow-focus);
}
.columns-actions {
  gap: var(--bx-space-columns-actions);
}
.columns-actions :deep(.el-button) {
  height: var(--bx-size-control);
  margin: 0;
}
.columns-reset {
  margin-inline-end: auto;
  gap: var(--bx-space-action-caption);
  min-height: var(--bx-size-control);
  color: var(--bx-color-link);
  font-size: var(--bx-text-13);
}
.columns-reset:focus-visible {
  box-shadow: var(--bx-shadow-focus);
}
@media (max-width: 389px) {
  .columns-actions {
    flex-wrap: wrap;
  }
}
@media (prefers-reduced-motion: reduce) {
  .column-track::after {
    transition: none;
  }
}

.directory {
  container-type: inline-size;
  color: var(--bx-text-primary);
}
.directory :deep(.iconify) {
  width: 18px;
  height: 18px;
  flex: none;
}
.directory :deep(.el-button + .el-button) {
  margin-left: 0;
}
.directory :deep(.el-dialog__footer) {
  display: flex;
  justify-content: flex-end;
  gap: var(--bx-space-2);
}
.directory :deep(.el-dialog__footer > div) {
  width: 100%;
}
.directory :deep(.el-dialog__headerbtn) {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  right: var(--bx-space-5);
  top: var(--bx-space-5);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-soft);
}
.directory-actions,
.directory-action-buttons {
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
}
.directory-actions {
  flex-wrap: wrap;
}
.directory-action-buttons {
  white-space: nowrap;
}
.directory-action-buttons :deep(.el-button--primary) {
  margin-inline-start: var(--bx-space-1);
}
.import-records-link {
  display: inline-flex;
  height: var(--bx-space-10);
  flex: none;
  align-items: center;
  justify-content: center;
  gap: var(--bx-space-2);
  padding-inline: var(--bx-space-4);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-field);
  color: var(--bx-text-primary);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-semibold);
  white-space: nowrap;
}
.import-records-link:hover {
  border-color: var(--bx-border-input-hover);
  background: var(--bx-color-soft);
}
.import-records-link:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
.directory :deep(.el-checkbox__inner) {
  width: 16px;
  height: 16px;
  border-radius: var(--bx-radius-checkbox);
  border-color: var(--bx-border-checkbox);
}
.directory :deep(.el-checkbox__input.is-indeterminate .el-checkbox__inner::before) {
  top: 50%;
  transform: translateY(-50%) scaleX(0.5);
}
.directory-select--organization {
  width: var(--bx-picker-organization-width);
}
.directory-select--status {
  width: 128px;
}
.bulk button {
  width: clamp(112px, 9.5vw, 128px);
  height: 35px;
  justify-content: center;
  gap: var(--bx-space-action-caption);
  font-size: var(--bx-text-13);
  border-radius: var(--bx-radius-control);
  color: var(--bx-color-link);
  background: var(--bx-color-primary-subtle);
}
.bulk .enable {
  background: var(--bx-color-success-bg);
  color: var(--bx-color-success-fg);
}
.bulk .disable {
  background: var(--bx-color-danger-bg);
  color: var(--bx-color-danger-fg);
}
.bulk .cancel {
  background: var(--bx-color-soft);
  color: var(--bx-text-secondary);
  margin-left: auto;
}
.bulk small {
  min-width: 18px;
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-bulk-count-bg);
  color: inherit;
}
button:disabled {
  opacity: 0.5;
  cursor: default;
}
.bulk button:hover:not(:disabled),
.row-tools button:hover:not(:disabled) {
  filter: brightness(0.93);
}
th:first-child,
td:first-child {
  width: 42px;
  text-align: center;
  padding-left: var(--bx-space-4);
}
th:nth-child(2) {
  min-width: 178px;
}
td input {
  width: 16px;
  height: 16px;
  accent-color: var(--bx-color-primary);
  cursor: pointer;
  vertical-align: middle;
}
tr.chosen {
  background: var(--bx-color-row-selected);
}
.row-tools :deep(.iconify),
.bulk :deep(.iconify) {
  width: 16px;
  height: 16px;
}
.empty {
  display: grid;
  place-content: center;
  justify-items: center;
  gap: var(--bx-space-3);
  min-height: 190px;
}
.directory-select--page {
  width: 122px;
}
.user-fields {
  max-height: 56dvh;
  overflow: auto;
  padding: var(--bx-space-1);
}
.user-fields input {
  width: 100%;
  min-width: 0;
  background: var(--bx-color-field);
  border-color: var(--bx-border-input);
  border-radius: var(--bx-radius-control);
  height: var(--bx-size-field);
}
.user-fields label {
  min-width: 0;
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-13);
}
.user-fields > label,
.user-fields > div {
  align-content: start;
  min-width: 0;
  color: var(--bx-text-secondary);
  font-size: var(--bx-text-13);
}
.identifier-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: var(--bx-space-compact);
}
.identifier-value {
  display: flex;
  align-items: center;
  min-height: var(--bx-size-field);
  overflow-wrap: anywhere;
  color: var(--bx-text-primary);
  font-family: var(--bx-font-number);
  font-size: var(--bx-text-14);
  user-select: text;
}
.identifier-pending {
  color: var(--bx-text-secondary);
  font-family: inherit;
}
.identity-tag {
  padding-inline: var(--bx-space-2);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-neutral-bg);
  color: var(--bx-color-neutral-fg);
  font-weight: var(--bx-font-semibold);
}
.permission-field {
  grid-column: 1 / -1;
  border-top: 1px solid var(--bx-border-divider);
  padding-top: var(--bx-space-3);
}
.permission-field small {
  font-size: var(--bx-text-13);
}
.user-fields p {
  grid-column: 1/-1;
}
.user-fields [role='alert'] {
  color: var(--bx-color-danger-fg);
}
.user-footer {
  padding-top: var(--bx-space-5);
}
@media (min-width: 768px) {
  .user-fields {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 767px) {
  .import-records-link {
    min-height: var(--bx-size-touch);
  }
  .segments button,
  .tools button,
  .row-tools button,
  .user-fields input {
    min-height: var(--bx-size-touch);
  }
  .directory-select--organization,
  .directory-select--status {
    width: calc(50% - 4px);
  }
  .tools .el-input {
    width: 100%;
  }
  .bulk .cancel {
    margin-left: 0;
  }
  .bulk button {
    width: calc(50% - 4px);
  }
  .bulk strong {
    width: 100%;
  }
}
/* The create form can use the desktop width without changing other dialogs. */
:global(.el-dialog.reference-dialog--create-user) {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
:global(.reference-dialog--create-user .el-dialog__header) {
  flex: none;
}
:global(.reference-dialog--create-user .el-dialog__body) {
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.user-form--create {
  min-height: 0;
  grid-template-rows: minmax(0, 1fr) auto;
}
.user-form--create .user-fields {
  min-height: 0;
  max-height: none;
}
@media (min-width: 768px) {
  :global(.el-dialog.reference-dialog--create-user) {
    --el-dialog-width: min(600px, calc(100% - var(--bx-space-8)));
  }
}
@media (min-width: 1024px) {
  :global(.el-dialog.reference-dialog--create-user) {
    --el-dialog-width: min(640px, calc(100% - var(--bx-space-8)));
  }
  .user-form--create .user-fields {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@container (max-width:805px) {
  table,
  tbody {
    display: block;
  }
  thead {
    display: block;
  }
  thead tr {
    display: flex;
    background: var(--bx-color-th-bg);
    align-items: center;
  }
  thead th {
    display: none;
  }
  thead th:first-child {
    display: flex;
    align-items: center;
  }
  thead th:nth-child(2) {
    display: flex;
    align-items: center;
    min-width: 0;
  }
  tbody tr {
    display: grid;
    grid-template-columns: 36px minmax(0, 1fr) minmax(0, 1fr);
    border-top: 1px solid var(--bx-border-divider);
    align-items: center;
    padding: var(--bx-space-3) var(--bx-space-1);
    row-gap: var(--bx-space-2);
  }
  td {
    height: auto;
    border: none;
    font-size: var(--bx-text-13);
  }
  td:first-child {
    grid-row: 1;
    padding-left: var(--bx-space-2);
  }
  td:nth-child(2) {
    grid-column: 2/-1;
  }
  td:nth-child(6) {
    white-space: normal;
  }
  td:nth-child(3),
  td:nth-child(5) {
    grid-column: 2;
  }
  td:last-child {
    grid-column: 1/-1;
    padding-inline: 0;
  }
  .row-tools {
    margin-inline: auto;
  }
  .row-tools button {
    padding-inline: var(--bx-space-compact);
  }
  .user-pagination {
    justify-content: center;
  }
}
</style>
