<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { ElMessage } from 'element-plus'
import { Icon } from '@iconify/vue'
import { computed, nextTick, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import AdminPage from '@/components/AdminPage.vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import {
  dutyShifts,
  dutyWorkers,
  saveDutyShift,
  type DutyCommand,
  type DutyWorker,
  type Gap,
  type Shift,
} from '@/api/productionEmergencies'

const weekdays = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']
const rows = ref<Shift[]>([]),
  gaps = ref<Gap[]>([]),
  workers = ref<DutyWorker[]>([])
const loading = ref(false),
  error = ref('')
const editor = ref(false),
  selected = ref<Shift>(),
  draft = ref<DutyCommand>()
const writing = ref(false),
  workerLoading = ref(false),
  editorError = ref(''),
  errorSummary = ref<HTMLElement>()
let sequence = 0
const workerOptions = computed(() => workers.value.map((worker) => ({ value: worker.id, label: worker.name })))
const invalidRoster = computed(
  () =>
    !!draft.value?.enabled &&
    (!workerOptions.value.some((worker) => worker.value === draft.value?.primaryId) ||
      !workerOptions.value.some((worker) => worker.value === draft.value?.backupId)),
)
const valid = computed(() => {
  const d = draft.value
  return (
    !!d &&
    d.days.length > 0 &&
    !!d.start &&
    !!d.end &&
    d.start !== d.end &&
    !!d.primaryId &&
    !!d.backupId &&
    d.primaryId !== d.backupId &&
    !invalidRoster.value
  )
})
function dayText(days: number[]) {
  return days.map((value) => weekdays[value - 1]).join('、')
}
async function refresh() {
  const run = ++sequence
  loading.value = true
  error.value = ''
  try {
    const first = await dutyShifts({ page: 1, size: 50 })
    const all = [...first.items]
    for (let page = 2; all.length < first.total; page++) {
      if (run !== sequence) return
      const next = await dutyShifts({ page, size: 50 })
      if (!next.items.length) throw new Error('班次已变化，请重新加载')
      all.push(...next.items)
    }
    if (run !== sequence) return
    rows.value = all
    gaps.value = first.gaps
  } catch (e) {
    if (run === sequence) error.value = (e as Error).message
  } finally {
    if (run === sequence) loading.value = false
  }
}
const disabled = computed(() => rows.value.filter((row) => !row.enabled))
function minutes(time: string) {
  const [hour, minute] = time.split(':').map(Number)
  return hour * 60 + minute
}
function clock(value: number) {
  return String(Math.floor(value / 60)).padStart(2, '0') + ':' + String(value % 60).padStart(2, '0')
}
// 跨日片段指向同一个班次，周日的后半段回到周一。
const week = computed(() => {
  const days = weekdays.map(() => new Map<number, { end: number; row: Shift }>())
  // 时间标签居中，首尾各补半格显示高度，不改变实际班次时间。
  const axis = [0, ...Array.from({ length: 12 }, (_, i) => i * 120 + 60), 1440]
  const boundaries = new Set(axis)
  for (const row of rows.value) {
    if (!row.enabled) continue
    const start = minutes(row.start),
      end = minutes(row.end)
    boundaries.add(start)
    boundaries.add(end)
    for (const day of row.days) {
      days[day - 1].set(start, { end: end > start ? end : 1440, row })
      if (end < start && end > 0) days[day % 7].set(0, { end, row })
    }
  }
  const times = [...boundaries].sort((a, b) => a - b)
  const covered = days.map(() => 0)
  const ticks = new Map(
    axis
      .slice(0, -1)
      .map((start, i) => [start, { label: clock(i * 120), span: times.indexOf(axis[i + 1]) - times.indexOf(start) }]),
  )
  return times.slice(0, -1).map((time, index) => ({
    time,
    tick: ticks.get(time),
    displayMinutes: times[index + 1] - time + (time === 0 || times[index + 1] === 1440 ? 60 : 0),
    cells: days.map((day, column) => {
      if (covered[column] > time) return null
      const part = day.get(time)
      if (!part) return { span: 1, row: null }
      covered[column] = part.end
      return { span: times.indexOf(part.end) - index, row: part.row }
    }),
  }))
})
function shiftLabel(row: Shift) {
  return (
    dayText(row.days) +
    ' 班次 ' +
    row.start +
    '–' +
    (row.end < row.start ? '次日' : '') +
    row.end +
    ' ' +
    (row.primaryName || row.primaryId) +
    ' / ' +
    (row.backupName || row.backupId)
  )
}
async function open(row?: Shift) {
  selected.value = row
  draft.value = row
    ? {
        days: [...row.days],
        start: row.start,
        end: row.end,
        primaryId: row.primaryId,
        backupId: row.backupId,
        enabled: row.enabled,
        version: row.version,
      }
    : { days: [1, 2, 3, 4, 5], start: '08:00', end: '17:00', primaryId: '', backupId: '', enabled: true }
  editorError.value = ''
  editor.value = true
  workerLoading.value = true
  try {
    workers.value = await dutyWorkers()
  } catch (e) {
    editorError.value = (e as Error).message
    workers.value = []
  } finally {
    workerLoading.value = false
  }
}
async function submit() {
  if (!draft.value || writing.value || workerLoading.value) return
  if (!valid.value) {
    editorError.value = '请选择工作日、不同的主备岗和有效起止时间；启用班次必须使用有效维修工。'
    await nextTick()
    errorSummary.value?.focus()
    return
  }
  writing.value = true
  editorError.value = ''
  try {
    await saveDutyShift(selected.value?.id, { ...draft.value, days: [...draft.value.days] })
    ElMessage.success('值班安排已保存')
    editor.value = false
    await refresh()
  } catch (e) {
    editorError.value = (e as Error).message
    await nextTick()
    errorSummary.value?.focus()
  } finally {
    writing.value = false
  }
}
onMounted(() => void refresh())
</script>

<template>
  <AdminPage title="值班安排">
    <template #actions>
      <el-button :tag="RouterLink" to="/admin/dispatch" round><Icon icon="ph:arrow-left" />返回调度安排</el-button>
      <el-button type="primary" round @click="open()"><Icon icon="ph:plus" />新增班次</el-button>
    </template>
    <AdminEmptyState v-if="error" error icon="ph:cloud-slash" :title="error">
      <el-button round @click="refresh">重试</el-button>
    </AdminEmptyState>
    <AppSkeleton v-else-if="loading" variant="table" :rows="4" label="正在读取值班安排…" :columns="4" framed />
    <template v-else>
      <details v-if="gaps.length" class="mt-3 rounded-control border border-line bg-surface p-3">
        <summary class="cursor-pointer font-medium text-ink">
          存在 {{ gaps.length }} 段双岗覆盖缺口 · 查看缺班时段
        </summary>
        <ul class="mt-2 flex flex-wrap gap-x-4 gap-y-2 text-body-sm text-ink-secondary">
          <li v-for="gap in gaps" :key="gap.day + '-' + gap.start">
            {{ weekdays[gap.day - 1] }} {{ gap.start }}–{{ gap.end }}
          </li>
        </ul>
      </details>
      <div class="week-scroll overflow-x-auto rounded-control">
        <table aria-label="值班班次" class="w-full table-fixed border-separate border-spacing-0 text-center">
          <thead>
            <tr>
              <th scope="col" class="axis">时间</th>
              <th v-for="day in weekdays" :key="day" scope="col">{{ day }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="line in week" :key="line.time" :height="line.displayMinutes * 0.4">
              <th v-if="line.tick" :rowspan="line.tick.span" class="axis tick tabular-nums" scope="row">
                {{ line.tick.label }}
              </th>
              <template v-for="(cell, i) in line.cells" :key="i">
                <td v-if="cell" :rowspan="cell.span" :class="{ assigned: cell.row }">
                  <button
                    v-if="cell.row"
                    class="shift"
                    :title="shiftLabel(cell.row)"
                    :aria-label="'编辑 ' + shiftLabel(cell.row)"
                    @click="open(cell.row)"
                  >
                    <span class="shift-card">
                      <span class="grid gap-2 text-left">
                        <span class="person"
                          ><span class="dot bg-primary"></span>主岗<strong
                            :class="{ 'text-danger-fg': !cell.row.primaryEligible }"
                            >{{ cell.row.primaryName || cell.row.primaryId
                            }}{{ cell.row.primaryEligible ? '' : '（失效）' }}</strong
                          ></span
                        >
                        <span class="person"
                          ><span class="dot bg-success"></span>备岗<strong
                            :class="{ 'text-danger-fg': !cell.row.backupEligible }"
                            >{{ cell.row.backupName || cell.row.backupId
                            }}{{ cell.row.backupEligible ? '' : '（失效）' }}</strong
                          ></span
                        >
                      </span>
                    </span>
                  </button>
                </td>
              </template>
            </tr>
          </tbody>
        </table>
      </div>
      <details v-if="disabled.length" class="mt-4">
        <summary class="cursor-pointer">已停用班次（{{ disabled.length }}）</summary>
        <button v-for="row in disabled" :key="row.id" class="block py-3 text-left text-link" @click="open(row)">
          编辑 {{ shiftLabel(row) }}
        </button>
      </details>
    </template>
    <el-dialog
      v-model="editor"
      :title="selected ? '编辑值班班次' : '新增值班班次'"
      class="reference-dialog duty-editor-dialog"
      align-center
      append-to-body
      :show-close="!writing"
      :close-on-click-modal="false"
      :close-on-press-escape="!writing"
      destroy-on-close
    >
      <template #header="{ titleId }"
        ><AdminDialogHeading
          :id="titleId"
          :title="selected ? '编辑值班班次' : '新增值班班次'"
          subtitle="选择不同的主岗和备岗"
          icon="ph:calendar-blank"
      /></template>
      <form v-if="draft" class="grid gap-4" @submit.prevent="submit">
        <fieldset>
          <legend class="mb-2 text-body-sm">工作日</legend>
          <el-checkbox-group v-model="draft.days" class="duty-days" :disabled="writing">
            <el-checkbox v-for="(label, index) in weekdays" :key="label" :value="index + 1">{{ label }}</el-checkbox>
          </el-checkbox-group>
        </fieldset>
        <div class="grid gap-3 sm:grid-cols-2">
          <label class="grid min-w-0 gap-1 text-body-sm"
            >开始时间<el-input v-model="draft.start" type="time" aria-label="开始时间" :disabled="writing"
          /></label>
          <label class="grid min-w-0 gap-1 text-body-sm"
            >结束时间<el-input v-model="draft.end" type="time" aria-label="结束时间" :disabled="writing"
          /></label>
        </div>
        <p class="text-body-sm text-ink-caption">
          {{ draft.end < draft.start ? '跨午夜：次日结束' : '结束时间必须与开始时间不同' }}
        </p>
        <div class="grid gap-3 sm:grid-cols-2">
          <div class="grid min-w-0 gap-1 text-body-sm">
            <span>主岗</span
            ><DirectorySelect
              v-model="draft.primaryId"
              form
              label="选择主岗"
              search-placeholder="搜索维修工"
              :options="workerOptions.map((option) => ({ ...option, disabled: option.value === draft?.backupId }))"
              :busy="workerLoading"
              :disabled="writing"
            />
          </div>
          <div class="grid min-w-0 gap-1 text-body-sm">
            <span>备岗</span
            ><DirectorySelect
              v-model="draft.backupId"
              form
              label="选择备岗"
              search-placeholder="搜索维修工"
              :options="workerOptions.map((option) => ({ ...option, disabled: option.value === draft?.primaryId }))"
              :busy="workerLoading"
              :disabled="writing"
            />
          </div>
        </div>
        <p v-if="invalidRoster && selected" class="text-body-sm text-danger-fg">
          原名单可能已失效。启用前请更换为有效维修工，也可直接停用。
        </p>
        <el-checkbox v-model="draft.enabled" :disabled="writing">启用班次</el-checkbox>
        <p v-if="editorError" ref="errorSummary" tabindex="-1" role="alert" class="text-body-sm text-danger-fg">
          {{ editorError }}
        </p>
      </form>
      <template #footer
        ><el-button :disabled="writing" @click="editor = false">取消</el-button
        ><el-button type="primary" :loading="writing" :disabled="workerLoading" @click="submit"
          >保存</el-button
        ></template
      >
    </el-dialog>
  </AdminPage>
</template>
<style scoped>
.week-scroll {
  margin-top: var(--bx-space-3);
  background: var(--bx-color-row-hover);
}
table {
  min-width: 1068px;
  height: max(624px, calc(100dvh - 148px - 2 * var(--bx-page-padding)));
}
th,
td {
  padding: 0;
  border-inline-start: 1px solid var(--bx-border-default);
}
thead th {
  height: var(--bx-space-12);
  background: var(--bx-color-surface-sunken);
}
.axis {
  width: 88px;
  position: sticky;
  left: 0;
  z-index: 1;
  border: 0;
}
.axis.tick {
  background: var(--bx-color-row-hover);
  border-inline-start: 1px solid var(--bx-border-default);
  border-bottom: 1px solid var(--bx-border-default);
  font-weight: var(--bx-font-medium);
  font-size: var(--bx-text-13);
  line-height: var(--bx-leading-tight);
}
tr:first-child .tick {
  border-top: 1px solid var(--bx-border-default);
}
.assigned {
  position: relative;
}
.shift {
  position: absolute;
  inset: 0 var(--bx-space-2);
  padding-block: var(--bx-space-1);
  color: var(--bx-text-secondary);
}
.shift-card {
  display: grid;
  place-items: safe center;
  height: 100%;
  overflow: auto;
  background: var(--bx-color-surface);
  border: 1px solid var(--bx-border-default);
  border-radius: var(--bx-radius-lg);
  box-shadow: var(--bx-shadow-sm);
  transition:
    transform var(--bx-duration-base) var(--bx-ease-out),
    box-shadow var(--bx-duration-base) var(--bx-ease-out);
}
.shift:is(:hover, :focus-visible) .shift-card {
  box-shadow: var(--bx-shadow-md);
}
@media (prefers-reduced-motion: no-preference) {
  .shift:is(:hover, :focus-visible) .shift-card {
    transform: translateY(calc(-1 * var(--bx-space-1)));
  }
}
.shift:focus-visible {
  outline: none;
}
.shift:focus-visible .shift-card {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: -2px;
}
.person {
  display: grid;
  grid-template-columns: auto auto 1fr;
  align-items: center;
  gap: var(--bx-space-2);
  font-size: var(--bx-text-13);
}
.person strong {
  font-size: var(--bx-text-16);
  overflow-wrap: anywhere;
}
.person strong:not(.text-danger-fg) {
  color: var(--bx-text-primary);
}
.dot {
  width: var(--bx-space-2);
  height: var(--bx-space-2);
  border-radius: var(--bx-radius-round);
}
.duty-days {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--bx-space-1) var(--bx-space-2);
}
.duty-days :deep(.el-checkbox) {
  margin-inline-end: 0;
}
:global(.el-dialog.duty-editor-dialog) {
  display: flex;
  flex-direction: column;
  max-block-size: calc(100dvh - 2 * var(--bx-space-4));
  overflow: hidden;
}
:global(.duty-editor-dialog .el-dialog__header),
:global(.duty-editor-dialog .el-dialog__footer) {
  flex: none;
}
:global(.duty-editor-dialog .el-dialog__body) {
  min-block-size: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}
@media (width < 768px) {
  .duty-days {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
