<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { ElMessage } from 'element-plus'
import { Icon } from '@iconify/vue'
import arrowLeft from '@iconify-icons/ph/arrow-left'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import UserAvatar from '@/components/UserAvatar.vue'
import AdminDirectoryLayout from '@/components/AdminDirectoryLayout.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import BuildingTreeSelect from '@/components/BuildingTreeSelect.vue'
import { saveSetup, setup, workers, type Option, type Setup, type Worker } from '@/api/dispatch'
import type { BuildingOption } from '@/api/users'

const list = ref<Worker[]>([])
const categories = ref<Option[]>([])
const buildings = ref<(Option & BuildingOption)[]>([])
const page = ref(1)
const total = ref(0)
const size = ref(10)
const pageSizes = [10, 20, 50].map((value) => ({ value, label: value + ' 条 / 页' }))
const selected = ref<string[]>([])
const workerTable = ref<HTMLTableElement>()
async function clearSelection() {
  selected.value = []
  await nextTick()
  workerTable.value?.querySelector<HTMLInputElement>('thead input[type=checkbox]')?.focus({ preventScroll: true })
}
const allSelected = computed(() => list.value.length > 0 && selected.value.length === list.value.length)
function selectPage(value: boolean | string | number) {
  selected.value = value ? list.value.map((row) => row.id) : []
}
const selection = ref<Worker>()
const draft = ref<Setup>()
const building = ref('')
const error = ref('')
const editorError = ref('')
type OverwriteResult = { id: string; name: string; state: 'saved' | 'unchanged' | 'failed'; message?: string }
const batchTargets = ref<Worker[]>([])
const batchReview = ref(false)
const batchResults = ref<OverwriteResult[] | null>(null)
const batchProgress = ref(0)
const bulkEligible = computed(() => list.value.filter((row) => row.active && selected.value.includes(row.id)))
const batchMode = computed(() => batchTargets.value.length > 0)
const editorTitle = computed(() => (batchMode.value ? '批量覆盖派单配置' : '维修工派单配置'))
const draftLimit = computed({
  get: () => draft.value?.maxLoad || '',
  set: (value: number | string) => {
    if (draft.value) draft.value.maxLoad = Number(value)
  },
})
const validDraft = computed(
  () =>
    !!draft.value && Number.isInteger(draft.value.maxLoad) && draft.value.maxLoad >= 1 && draft.value.maxLoad <= 100,
)
const overwriteSkills = computed(() =>
  (draft.value?.categoryIds ?? []).map((id) => categoryNames.value.get(id) ?? id).join('、'),
)
const overwriteBuildings = computed(() =>
  (draft.value?.buildingCodes ?? [])
    .map((code) => buildings.value.find((item) => item.id === code)?.label ?? code)
    .join('、'),
)
const savedCount = computed(() => batchResults.value?.filter((item) => item.state === 'saved').length ?? 0)
const unchangedCount = computed(() => batchResults.value?.filter((item) => item.state === 'unchanged').length ?? 0)
const failedCount = computed(() => batchResults.value?.filter((item) => item.state === 'failed').length ?? 0)
const loading = ref(false)
const writing = ref(false)
const show = ref(false)
const skillsOpen = ref(false)
const skillQuery = ref('')
const skillTrigger = ref<HTMLButtonElement>()
const skillPanel = ref<HTMLElement>()
const skillSearch = ref<HTMLInputElement>()
const skillMount = ref<HTMLElement>()
const skillWidth = ref(0)
const skillPlacement = ref<'top-start' | 'bottom-start'>('bottom-start')
const skillHeight = ref(0)
const skillGap = 7
const skillInset = 8
const skillSizeLimit = computed(() => 'min(var(--bx-picker-height), ' + skillHeight.value + 'px)')
const skillPopperStyle = computed(() => ({ maxHeight: skillSizeLimit.value }))
watch(
  [skillPanel, skillSizeLimit],
  ([element, limit]) => {
    if (element)
      element.style.maxBlockSize = 'calc(' + limit + ' - 2 * var(--bx-space-picker-padding) - var(--bx-space-half))'
  },
  { flush: 'post' },
)
const skillPopperOptions = computed(() => ({
  modifiers: [
    { name: 'flip', enabled: false },
    {
      name: 'preventOverflow',
      options: { boundary: skillMount.value ?? 'clippingParents', padding: skillInset, altAxis: true, tether: false },
    },
  ],
}))
function positionSkills() {
  const trigger = skillTrigger.value?.getBoundingClientRect()
  const dialog = skillMount.value?.getBoundingClientRect()
  if (!trigger || !dialog) return
  const top = Math.max(0, dialog.top) + skillInset
  const bottom = Math.min(document.documentElement.clientHeight, dialog.bottom) - skillInset
  const above = trigger.top - top - skillGap
  const below = bottom - trigger.bottom - skillGap
  skillPlacement.value = below >= above ? 'bottom-start' : 'top-start'
  skillHeight.value = Math.max(0, Math.floor(Math.max(above, below)))
  skillWidth.value = Math.floor(Math.min(trigger.width, dialog.width - 2 * skillInset))
}
function repositionSkills(event: Event) {
  if (skillsOpen.value && !(event.target instanceof Node && skillPanel.value?.contains(event.target))) positionSkills()
}
const matchingSkills = computed(() => {
  const query = skillQuery.value.trim().toLocaleLowerCase()
  return categories.value.filter((option) => option.label.toLocaleLowerCase().includes(query))
})
function closeSkills(restoreFocus = false) {
  skillsOpen.value = false
  if (restoreFocus) skillTrigger.value?.focus({ preventScroll: true })
}
function openSkills() {
  if (writing.value) return
  skillMount.value = skillTrigger.value?.closest<HTMLElement>('.el-dialog') ?? undefined
  positionSkills()
  skillQuery.value = ''
  skillsOpen.value = true
}
function focusSkillSearch() {
  if (skillsOpen.value) skillSearch.value?.focus({ preventScroll: true })
}
function outsideSkills(event: Event) {
  const target = event.target
  if (
    skillsOpen.value &&
    target instanceof Node &&
    !skillTrigger.value?.contains(target) &&
    !skillPanel.value?.contains(target)
  )
    closeSkills()
}
function toggleSkill(id: string) {
  if (!draft.value || writing.value) return
  if (selectedSkills.value.includes(id)) draft.value.categoryIds = selectedSkills.value.filter((item) => item !== id)
  else if (selectedSkills.value.length < 200) draft.value.categoryIds = [...selectedSkills.value, id]
}
const categoryNames = computed(() => new Map(categories.value.map((option) => [option.id, option.label])))
const selectedSkills = computed(() => draft.value?.categoryIds ?? [])
const retiredSkills = computed(() => selectedSkills.value.filter((id) => !categoryNames.value.has(id)))
const skillSummary = computed(() =>
  selectedSkills.value
    .slice(0, 2)
    .map((id) => categoryNames.value.get(id) ?? '已停用技能')
    .join('、'),
)
function removeRetiredSkills() {
  if (draft.value) draft.value.categoryIds = selectedSkills.value.filter((id) => categoryNames.value.has(id))
}
let edition = 0

async function refresh() {
  loading.value = true
  error.value = ''
  try {
    const data = await workers(page.value, size.value)
    list.value = data.items
    total.value = data.total
    selected.value = selected.value.filter((id) => data.items.some((row) => row.id === id))
    categories.value = data.categories
    buildings.value = data.buildings
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    loading.value = false
  }
}

async function edit(person: Worker) {
  resetBatch()
  const request = ++edition
  selection.value = person
  skillsOpen.value = false
  editorError.value = ''
  draft.value = undefined
  building.value = ''
  show.value = true
  try {
    const result = await setup(person.id)
    if (request === edition) draft.value = result
  } catch (e) {
    if (request === edition) editorError.value = (e as Error).message
  }
}

function addBuilding() {
  if (building.value && draft.value && !draft.value.buildingCodes.includes(building.value)) {
    draft.value.buildingCodes.push(building.value)
  }
  building.value = ''
}

function removeBuilding(code: string) {
  if (draft.value) draft.value.buildingCodes = draft.value.buildingCodes.filter((item) => item !== code)
}

function resetBatch() {
  batchTargets.value = []
  batchReview.value = false
  batchResults.value = null
  batchProgress.value = 0
}
function editBatch() {
  if (loading.value || writing.value || !bulkEligible.value.length) return
  ++edition
  resetBatch()
  batchTargets.value = bulkEligible.value.map((row) => ({ ...row }))
  selection.value = undefined
  draft.value = { version: -1, maxLoad: 0, categoryIds: [], buildingCodes: [] }
  building.value = ''
  closeSkills()
  editorError.value = ''
  show.value = true
}
function sameValues(a: string[], b: string[]) {
  return new Set(a).size === new Set(b).size && a.every((value) => b.includes(value))
}
async function applyBatch() {
  if (writing.value || !batchReview.value || !draft.value || !validDraft.value || batchResults.value) return
  const template = {
    maxLoad: draft.value.maxLoad,
    categoryIds: [...draft.value.categoryIds],
    buildingCodes: [...draft.value.buildingCodes],
  }
  const targets = [...batchTargets.value]
  writing.value = true
  const results = new Array<OverwriteResult>(targets.length)
  try {
    let next = 0
    async function processNext() {
      while (next < targets.length) {
        const index = next++
        const person = targets[index]!
        const base = { id: person.id, name: person.name }
        try {
          const current = await setup(person.id)
          if (current.version !== person.version) {
            results[index] = { ...base, state: 'failed', message: '配置已变化，请重新核对后再编辑。' }
          } else if (
            current.version >= 0 &&
            current.maxLoad === template.maxLoad &&
            sameValues(current.categoryIds, template.categoryIds) &&
            sameValues(current.buildingCodes, template.buildingCodes)
          ) {
            results[index] = { ...base, state: 'unchanged' }
          } else {
            await saveSetup(person.id, { ...template, version: person.version })
            results[index] = { ...base, state: 'saved' }
          }
        } catch (e) {
          results[index] = {
            ...base,
            state: 'failed',
            message: (e as Error).message || '未能确认保存结果，请重新核对。',
          }
        } finally {
          batchProgress.value++
        }
      }
    }
    await Promise.all(Array.from({ length: Math.min(4, targets.length) }, processNext))
    batchResults.value = results
    selected.value = results.filter((row) => row.state === 'failed').map((row) => row.id)
    await refresh()
  } finally {
    writing.value = false
  }
}

async function save() {
  if (writing.value || !draft.value || !validDraft.value || retiredSkills.value.length) return
  if (batchMode.value) {
    closeSkills()
    batchReview.value = true
    return
  }
  if (!selection.value) return
  writing.value = true
  editorError.value = ''
  try {
    await saveSetup(selection.value.id, draft.value)
    ElMessage.success(selection.value.name + '的派单配置已保存')
    show.value = false
    await refresh()
  } catch (e) {
    editorError.value = (e as Error).message
  } finally {
    writing.value = false
  }
}

function next(value: number) {
  if (value === page.value) return
  page.value = value
  selected.value = []
  void refresh()
}
function changePageSize() {
  page.value = 1
  selected.value = []
  void refresh()
}

function duty(person: Worker) {
  return !person.active ? '已停用' : person.onDuty ? '在岗' : '离岗'
}

onMounted(() => {
  void refresh()
  document.addEventListener('pointerdown', outsideSkills, true)
  document.addEventListener('focusin', outsideSkills)
  document.addEventListener('scroll', repositionSkills, true)
  window.addEventListener('resize', repositionSkills)
})
onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', outsideSkills, true)
  document.removeEventListener('focusin', outsideSkills)
  document.removeEventListener('scroll', repositionSkills, true)
  window.removeEventListener('resize', repositionSkills)
})
</script>

<template>
  <AdminDirectoryLayout
    title="维修工配置"
    count-label="位维修工"
    selection-unit="人"
    :total="total"
    :selected="selected.length"
    :page="page"
    :page-size="size"
    :page-sizes="pageSizes"
    :table-visible="!error"
    @update:page-size="size = $event"
    @page-size-change="changePageSize"
    @page-change="next"
    @clear-selection="clearSelection"
  >
    <template #actions>
      <el-button :tag="RouterLink" to="/admin/dispatch" class="worker-return">
        <template #icon><Icon :icon="arrowLeft" /></template>返回调度安排
      </el-button>
    </template>
    <template #notices> </template>
    <template #selection>
      <button type="button" :disabled="loading || !bulkEligible.length" @click="editBatch">
        <Icon icon="ph:pencil-simple" aria-hidden="true" />批量编辑
      </button>
      <span
        v-if="list.some((row) => !row.active)"
        class="worker-inactive-note text-body-sm text-ink-caption"
        :class="{ invisible: bulkEligible.length === selected.length }"
        >已停用账号不参与覆盖</span
      >
    </template>
    <template #table-status>
      <AdminEmptyState error icon="ph:cloud-slash" :title="error" class="p-4">
        <el-button round @click="refresh">重试</el-button>
      </AdminEmptyState>
    </template>
    <template #table>
      <AppSkeleton v-if="loading && !list.length" variant="table" :rows="4" label="正在读取维修工…" :columns="5" />
      <p v-else-if="!list.length" class="p-4 text-ink-caption">
        {{ page === 1 ? '暂无维修工账号，请先在用户管理中配置。' : '没有更多维修工' }}
      </p>
      <table v-else ref="workerTable" class="worker-directory" aria-label="维修工名单" :aria-busy="loading">
        <thead>
          <tr>
            <th scope="col" class="directory-check-cell">
              <el-checkbox
                aria-label="全选本页"
                :model-value="allSelected"
                :indeterminate="selected.length > 0 && !allSelected"
                :disabled="loading"
                @change="selectPage"
              />
            </th>
            <th scope="col">维修工</th>
            <th scope="col" class="worker-desktop">在岗状态</th>
            <th scope="col" class="worker-desktop">派单配置</th>
            <th scope="col" class="worker-desktop">自动派单上限</th>
            <th scope="col" class="text-right">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="person in list" :key="person.id" :class="{ chosen: selected.includes(person.id) }">
            <td class="directory-check-cell">
              <input
                v-model="selected"
                type="checkbox"
                :value="person.id"
                :aria-label="'选择' + person.name"
                :disabled="loading"
              />
            </td>
            <td>
              <div class="flex items-center gap-3">
                <UserAvatar class="shrink-0" :name="person.name" :identity="person.id" />
                <div class="min-w-0">
                  <strong class="block font-semibold">{{ person.name }}</strong>
                  <div class="worker-mobile">
                    <span class="status" :class="{ off: !(person.active && person.onDuty) }">{{ duty(person) }}</span>
                    <small>{{ person.version < 0 ? '待配置' : '自动派单上限 ' + person.maxLoad + ' 单' }}</small>
                  </div>
                </div>
              </div>
            </td>
            <td class="worker-desktop">
              <span class="status" :class="{ off: !(person.active && person.onDuty) }">{{ duty(person) }}</span>
            </td>
            <td class="worker-desktop">
              <el-tag v-if="person.version < 0" type="warning" round disable-transitions>待配置</el-tag>
              <span v-else class="text-body-sm text-ink-secondary">已配置</span>
            </td>
            <td class="worker-desktop">
              <span v-if="person.version >= 0" class="text-body-sm"
                ><strong class="tabular-nums">{{ person.maxLoad }}</strong> 单</span
              >
              <span v-else class="text-body-sm text-ink-caption">未配置</span>
            </td>
            <td>
              <div class="row-tools">
                <button
                  type="button"
                  :disabled="!person.active || loading"
                  :aria-label="'编辑 ' + person.name + ' 的派单配置'"
                  @click="edit(person)"
                >
                  <Icon icon="ph:pencil-simple" aria-hidden="true" />编辑
                </button>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
    <el-dialog
      v-model="show"
      :title="editorTitle"
      class="reference-dialog worker-setup-dialog"
      align-center
      append-to-body
      :close-on-click-modal="!writing"
      :close-on-press-escape="!writing"
      :show-close="!writing"
      @close="closeSkills()"
      @closed="++edition"
    >
      <template #header="{ titleId }">
        <AdminDialogHeading
          :id="titleId"
          :title="editorTitle"
          :subtitle="batchMode ? '本页 ' + batchTargets.length + ' 位维修工' : (selection?.name ?? '')"
          icon="ph:wrench"
        />
      </template>
      <p v-if="editorError" role="alert" class="mb-3">
        {{ editorError }} <el-button v-if="selection" text @click="edit(selection)">重新读取</el-button>
      </p>
      <section v-if="batchResults" class="worker-setup-form" aria-label="批量覆盖结果">
        <p role="status">已覆盖 {{ savedCount }} 人 · 无变化 {{ unchangedCount }} 人 · 失败 {{ failedCount }} 人</p>
        <ul class="divide-y divide-line rounded-control border border-line bg-surface px-3">
          <li v-for="item in batchResults" :key="item.id" class="py-2">
            <strong>{{ item.name }}</strong> ·
            {{ item.state === 'saved' ? '已覆盖' : item.state === 'unchanged' ? '无变化' : '未确认覆盖' }}
            <p v-if="item.message" class="text-body-sm text-ink-secondary">{{ item.message }}</p>
          </li>
        </ul>
        <p v-if="failedCount" class="text-body-sm text-ink-caption">失败项留在名单选择中，重新编辑前请核对最新配置。</p>
      </section>
      <section v-else-if="batchReview && draft" class="worker-setup-form" aria-label="覆盖范围">
        <p class="rounded-control bg-soft p-3">
          将用以下配置覆盖 <strong>{{ batchTargets.length }} 人</strong> 的现有派单配置。原有技能和楼栋不会保留。
        </p>
        <dl class="grid gap-2 rounded-control border border-line bg-surface p-3 text-body-sm">
          <div>
            <dt class="font-semibold">维修技能</dt>
            <dd class="break-words">{{ overwriteSkills || '清空原有技能' }}</dd>
          </div>
          <div>
            <dt class="font-semibold">优先负责楼栋</dt>
            <dd class="break-words">{{ overwriteBuildings || '清空原有楼栋' }}</dd>
          </div>
          <div>
            <dt class="font-semibold">自动派单上限</dt>
            <dd>{{ draft.maxLoad }} 单</dd>
          </div>
          <div>
            <dt class="font-semibold">覆盖名单</dt>
            <dd class="break-words">{{ batchTargets.map((row) => row.name).join('、') }}</dd>
          </div>
        </dl>
        <p v-if="writing" role="status">已处理 {{ batchProgress }} / {{ batchTargets.length }} 人，请勿关闭页面。</p>
      </section>
      <form v-else-if="draft" id="worker-dispatch-config" class="worker-setup-form" @submit.prevent="save">
        <p v-if="batchMode" class="text-body-sm text-ink-secondary">
          填写一套新配置。留空的技能或楼栋将在确认覆盖后清空。
        </p>
        <div class="worker-setup-fields">
          <div class="worker-setup-field">
            <label for="worker-skills" class="text-body-sm text-ink-secondary">维修技能</label>
            <el-popover
              :visible="skillsOpen"
              :append-to="skillMount"
              :width="skillWidth"
              :show-arrow="false"
              :persistent="false"
              :placement="skillPlacement"
              :offset="skillGap"
              :popper-options="skillPopperOptions"
              :popper-style="skillPopperStyle"
              role="dialog"
              popper-class="bx-directory-select-popper worker-skill-popper"
              @after-enter="focusSkillSearch"
            >
              <div
                id="worker-skill-options"
                ref="skillPanel"
                class="worker-skill-panel"
                @keydown.esc.stop.prevent="closeSkills(true)"
              >
                <input
                  ref="skillSearch"
                  v-model="skillQuery"
                  type="search"
                  autocomplete="off"
                  placeholder="搜索维修技能"
                  aria-label="搜索维修技能"
                  class="worker-skill-search"
                  @keydown.enter.prevent
                  @keydown.down.prevent="
                    skillPanel?.querySelector<HTMLInputElement>('input[type=checkbox]:not(:disabled)')?.focus()
                  "
                />
                <p class="text-caption text-ink-caption" aria-live="polite">已选 {{ selectedSkills.length }} 项</p>
                <div class="worker-skill-list" role="group" aria-label="维修技能选项">
                  <label v-for="option in matchingSkills" :key="option.id" class="worker-skill-option">
                    <input
                      type="checkbox"
                      class="accent-primary"
                      :checked="selectedSkills.includes(option.id)"
                      :disabled="writing || (selectedSkills.length >= 200 && !selectedSkills.includes(option.id))"
                      @change="toggleSkill(option.id)"
                    />
                    <span class="min-w-0 break-words">{{ option.label }}</span>
                  </label>
                  <p v-if="!matchingSkills.length" class="py-2 text-body-sm text-ink-caption">
                    {{ skillQuery.trim() ? '未找到匹配技能' : '暂无启用的故障分类' }}
                  </p>
                </div>
              </div>
              <template #reference>
                <div>
                  <button
                    id="worker-skills"
                    ref="skillTrigger"
                    type="button"
                    class="worker-skill-trigger"
                    :disabled="writing"
                    :aria-label="
                      '维修技能：' + (selectedSkills.length ? '已选 ' + selectedSkills.length + ' 项' : '未选择')
                    "
                    aria-haspopup="dialog"
                    :aria-expanded="skillsOpen"
                    :aria-controls="skillsOpen ? 'worker-skill-options' : undefined"
                    @click="skillsOpen ? closeSkills() : openSkills()"
                    @keydown.down.prevent="skillsOpen ? focusSkillSearch() : openSkills()"
                  >
                    <span class="worker-skill-summary">
                      <span class="truncate" :title="skillSummary">{{ skillSummary || '请选择维修技能' }}</span>
                      <span v-if="selectedSkills.length > 2" class="worker-skill-count"
                        >+{{ selectedSkills.length - 2 }}</span
                      >
                    </span>
                    <Icon icon="ph:caret-down" aria-hidden="true" class="shrink-0 text-ink-caption" />
                  </button>
                </div>
              </template>
            </el-popover>
            <p v-if="retiredSkills.length" class="text-body-sm" role="status">
              有 {{ retiredSkills.length }} 项技能已停用，移除后可保存。
              <el-button text :disabled="writing" @click="removeRetiredSkills">移除停用技能</el-button>
            </p>
          </div>
          <div class="worker-setup-field">
            <label for="worker-limit" class="text-body-sm text-ink-secondary">自动派单上限</label>
            <input
              id="worker-limit"
              v-model.number="draftLimit"
              required
              type="number"
              min="1"
              max="100"
              :disabled="writing"
              aria-describedby="worker-limit-hint"
              class="worker-limit"
            />
            <span id="worker-limit-hint" class="text-caption text-ink-caption">达到上限后仅可手动分配</span>
          </div>
        </div>
        <div class="worker-setup-field worker-buildings">
          <p class="text-body-sm text-ink-secondary">优先负责楼栋</p>
          <div class="worker-building-add">
            <BuildingTreeSelect v-model="building" :options="buildings" :disabled="writing" class="min-w-0" />
            <el-button
              :disabled="!building || writing"
              class="worker-add-button"
              aria-label="添加楼栋"
              @click="addBuilding"
              >添加</el-button
            >
          </div>
          <ul v-if="draft.buildingCodes.length" class="worker-building-list" aria-label="已选楼栋">
            <li v-for="code in draft.buildingCodes" :key="code" class="worker-building-row">
              <Icon icon="ph:buildings" class="shrink-0 text-ink-caption" aria-hidden="true" />
              <span class="min-w-0 flex-1 break-words text-body-sm">{{
                buildings.find((item) => item.id === code)?.label || code
              }}</span>
              <el-button
                text
                class="worker-remove-building"
                :disabled="writing"
                :aria-label="'移除 ' + (buildings.find((item) => item.id === code)?.label || code)"
                @click="removeBuilding(code)"
                >移除</el-button
              >
            </li>
          </ul>
        </div>
      </form>
      <AppSkeleton v-else-if="!editorError" variant="detail" :rows="4" label="正在读取配置…" />
      <template #footer>
        <el-button v-if="batchResults" type="primary" @click="show = false">完成</el-button>
        <template v-else-if="batchReview">
          <el-button :disabled="writing" @click="batchReview = false">返回修改</el-button>
          <el-button type="primary" :loading="writing" @click="applyBatch">确认覆盖</el-button>
        </template>
        <template v-else>
          <el-button :disabled="writing" @click="show = false">取消</el-button>
          <el-button
            type="primary"
            native-type="submit"
            form="worker-dispatch-config"
            :disabled="!draft || !!retiredSkills.length"
            :loading="writing"
            >{{ batchMode ? '核对覆盖内容' : '保存' }}</el-button
          >
        </template>
      </template>
    </el-dialog>
  </AdminDirectoryLayout>
</template>

<style scoped src="./directory.css"></style>
<style scoped>
:global(.el-dialog.worker-setup-dialog) {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
:global(.worker-setup-dialog .el-dialog__header),
:global(.worker-setup-dialog .el-dialog__footer) {
  flex: none;
}
:global(.worker-setup-dialog .el-dialog__body) {
  display: flex;
  flex-direction: column;
  min-block-size: 0;
  overflow: hidden;
}
.worker-setup-form {
  display: grid;
  gap: var(--bx-space-4);
  padding: var(--bx-space-1);
  overflow: auto;
  min-block-size: 0;
  overscroll-behavior: contain;
  scrollbar-width: thin;
}
.worker-setup-field {
  min-width: 0;
  display: grid;
  gap: var(--bx-space-1);
  align-content: start;
}
.worker-skill-trigger,
.worker-skill-search {
  width: 100%;
  min-width: 0;
  min-block-size: var(--bx-size-field);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
  padding-inline: var(--bx-space-3);
}
.worker-skill-trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--bx-space-2);
  text-align: start;
}
.worker-skill-trigger[aria-expanded='true'] {
  border-color: var(--bx-border-focus);
}
.worker-skill-trigger:focus-visible,
.worker-skill-search:focus-visible {
  outline: none;
  box-shadow: var(--bx-shadow-focus);
}
.worker-skill-count {
  flex: none;
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-soft);
  padding-inline: var(--bx-space-2);
  color: var(--bx-text-caption);
  font-size: var(--bx-text-12);
}
.worker-skill-summary {
  display: flex;
  gap: var(--bx-space-2);
  align-items: center;
  min-width: 0;
  max-width: 100%;
}
:global(.el-popover.el-popper.worker-skill-popper) {
  overflow: hidden;
}
.worker-skill-panel {
  display: flex;
  flex-direction: column;
  gap: var(--bx-space-compact);
}
.worker-skill-panel > :not(.worker-skill-list) {
  flex: none;
}
.worker-skill-list {
  min-block-size: 0;
  flex: 1 1 auto;
  scrollbar-width: thin;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.worker-skill-option {
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
  min-block-size: var(--bx-size-tool);
  padding-inline: var(--bx-space-2);
  border-radius: var(--bx-radius-picker-option);
  cursor: pointer;
}
.worker-skill-option:hover,
.worker-skill-option:focus-within {
  background: var(--bx-color-row-hover);
}
.worker-setup-fields {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 8rem);
  gap: var(--bx-space-3);
}
.worker-buildings {
  border-block-start: 1px solid var(--bx-border-divider);
  padding-block-start: var(--bx-space-3);
}
.worker-building-add {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: var(--bx-space-2);
}
.worker-add-button {
  min-block-size: var(--bx-size-field);
}
.worker-building-list {
  display: grid;
  gap: var(--bx-space-1);
  padding-top: var(--bx-space-1);
}
.worker-building-row {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: var(--bx-space-2);
  padding-inline: var(--bx-space-3) var(--bx-space-2);
  border: 1px solid var(--bx-border-divider);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
}
.worker-remove-building {
  flex: none;
}
.worker-limit {
  width: 100%;
  min-block-size: var(--bx-size-field);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
  padding-inline: var(--bx-space-2);
}
.worker-limit:focus-visible {
  box-shadow: var(--bx-shadow-focus);
}
@media (width < 768px) {
  .worker-add-button,
  .worker-limit {
    min-block-size: var(--bx-size-touch);
  }
}
@media (width < 480px) {
  .worker-setup-fields {
    grid-template-columns: minmax(0, 1fr);
  }
  .worker-limit {
    width: min(100%, 8rem);
    min-block-size: var(--bx-size-touch);
  }
}
.worker-return {
  min-height: var(--bx-size-control);
}
.worker-directory th:nth-child(2) {
  width: 30%;
}
.worker-directory .directory-check-cell {
  width: 42px;
  text-align: center;
  padding-inline-start: var(--bx-space-4);
}
.worker-directory :deep(.el-checkbox__inner) {
  width: 16px;
  height: 16px;
  border-radius: var(--bx-radius-checkbox);
  border-color: var(--bx-border-checkbox);
}
.worker-directory :deep(.el-checkbox__input.is-indeterminate .el-checkbox__inner::before) {
  top: 50%;
  transform: translateY(-50%) scaleX(0.5);
}
.worker-directory tr.chosen {
  background: var(--bx-color-row-selected);
}
.worker-directory .row-tools button {
  white-space: nowrap;
}
.worker-directory .row-tools button:focus-visible {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.worker-directory .row-tools button:disabled {
  color: var(--bx-text-disabled);
  cursor: not-allowed;
  background: transparent;
}
.worker-mobile {
  display: none;
}
@media (width < 768px) {
  .worker-inactive-note {
    order: 1;
    width: 100%;
  }
  .worker-directory .worker-desktop {
    display: none;
  }
  .worker-directory th:nth-child(2) {
    width: auto;
  }
  .worker-directory .directory-check-cell {
    width: var(--bx-space-8);
    padding-inline: var(--bx-space-1);
  }
  .worker-directory td {
    padding-block: var(--bx-space-2);
  }
  .worker-directory .row-tools button {
    min-height: var(--bx-size-touch);
  }
  .worker-mobile {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 0 var(--bx-space-2);
  }
  .worker-mobile .status {
    font-size: var(--bx-text-12);
  }
}
</style>
