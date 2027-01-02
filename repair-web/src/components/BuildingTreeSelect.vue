<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { BuildingOption } from '@/api/users'

const props = defineProps<{ options: BuildingOption[]; disabled?: boolean; busy?: boolean; legacy?: string }>()
const model = defineModel<string>({ required: true })
const emit = defineEmits<{ change: [] }>()
const open = ref(false)
const query = ref('')
const trigger = ref<HTMLButtonElement>()
const panel = ref<HTMLElement>()
const search = ref<HTMLInputElement>()
const mount = ref<HTMLElement>()
const placement = ref<'top-end' | 'bottom-end'>('bottom-end')
const availableHeight = ref(0)
const gap = 7
const padding = 8
const heightLimit = computed(() => 'min(var(--bx-picker-height), ' + availableHeight.value + 'px)')
const popperStyle = computed(() => ({ maxHeight: heightLimit.value }))
const panelStyle = computed(() => ({
  maxHeight: 'calc(' + heightLimit.value + ' - var(--bx-space-picker-padding) * 2 - var(--bx-space-half))',
}))
// Bounds are measured at runtime; the static visual treatment remains tokenized.
watch(
  [panel, panelStyle],
  ([element, style]) => {
    if (element) element.style.maxHeight = style.maxHeight
  },
  { flush: 'post' },
)
const popperOptions = computed(() => ({
  modifiers: [
    { name: 'flip', enabled: false },
    {
      name: 'preventOverflow',
      options: { boundary: mount.value ?? 'clippingParents', padding, altAxis: true, tether: false },
    },
  ],
}))
function position() {
  const bounds = trigger.value?.getBoundingClientRect()
  if (!bounds) return
  const dialog = mount.value?.getBoundingClientRect()
  const top = Math.max(0, dialog?.top ?? 0) + padding
  const bottom = Math.min(document.documentElement.clientHeight, dialog?.bottom ?? innerHeight) - padding
  const above = bounds.top - top - gap
  const below = bottom - bounds.bottom - gap
  placement.value = below >= above ? 'bottom-end' : 'top-end'
  availableHeight.value = Math.max(0, Math.floor(Math.max(above, below)))
}
const fullName = (leaf: BuildingOption) =>
  [leaf.campusName, leaf.zoneName, leaf.buildingName].filter(Boolean).join(' / ')
const current = computed(() => {
  const found = props.options.find((leaf) => leaf.buildingCode === model.value)
  return found ? fullName(found) : props.legacy || '请选择楼栋'
})
const campuses = computed(() => {
  const result = new Map<string, Map<string, BuildingOption[]>>()
  const needle = query.value.trim().toLocaleLowerCase()
  for (const leaf of props.options) {
    if (!fullName(leaf).toLocaleLowerCase().includes(needle)) continue
    if (!result.has(leaf.campusName)) result.set(leaf.campusName, new Map())
    const zones = result.get(leaf.campusName)!
    const zone = leaf.zoneName || ''
    if (!zones.has(zone)) zones.set(zone, [])
    zones.get(zone)!.push(leaf)
  }
  return result
})

function toggle() {
  if (open.value) return close()
  query.value = ''
  mount.value = trigger.value?.closest<HTMLElement>('.el-dialog') ?? undefined
  position()
  open.value = true
}
function close(restore = false) {
  open.value = false
  if (restore) trigger.value?.focus({ preventScroll: true })
}
function choose(code: string) {
  model.value = code
  emit('change')
  close(true)
}
function escape(e: KeyboardEvent) {
  if (!open.value) return
  e.stopPropagation()
  e.preventDefault()
  close(true)
}
function outside(e: Event) {
  if (open.value && e.target instanceof Node && !trigger.value?.contains(e.target) && !panel.value?.contains(e.target))
    close()
}
function handleScroll(event: Event) {
  if (open.value && event.target instanceof Node && !panel.value?.contains(event.target)) position()
}
onMounted(() => {
  window.addEventListener('resize', position)
  document.addEventListener('scroll', handleScroll, true)
  document.addEventListener('pointerdown', outside, true)
  document.addEventListener('focusin', outside, true)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', position)
  document.removeEventListener('scroll', handleScroll, true)
  document.removeEventListener('pointerdown', outside, true)
  document.removeEventListener('focusin', outside, true)
})
</script>

<template>
  <el-popover
    :visible="open"
    :append-to="mount"
    :placement="placement"
    :offset="gap"
    :popper-options="popperOptions"
    :popper-style="popperStyle"
    role="dialog"
    :show-arrow="false"
    :persistent="false"
    popper-class="bx-directory-select-popper bx-building-tree-popper"
    @after-enter="search?.focus({ preventScroll: true })"
  >
    <section ref="panel" class="building-panel" aria-label="楼栋目录" @keydown.esc="escape">
      <input ref="search" v-model="query" type="search" aria-label="搜索楼栋" placeholder="搜索校区、分区或楼栋" />
      <div class="building-options" data-testid="building-tree-scroll" tabindex="0" aria-label="楼栋选项">
        <AppSkeleton v-if="busy" variant="text" :rows="3" label="正在加载楼栋…" />
        <p v-else-if="!campuses.size" role="status">{{ query.trim() ? '未找到匹配楼栋' : '尚无可选楼栋' }}</p>
        <details v-for="[campus, zones] in campuses" :key="campus + '/' + query" :open="Boolean(query.trim())">
          <summary>{{ campus }}</summary>
          <template v-for="[zone, leaves] in zones" :key="zone">
            <details v-if="zone" :open="Boolean(query.trim())">
              <summary>{{ zone }}</summary>
              <button
                v-for="leaf in leaves"
                :key="leaf.buildingCode"
                type="button"
                :title="fullName(leaf)"
                :aria-pressed="model === leaf.buildingCode"
                @click="choose(leaf.buildingCode)"
              >
                {{ leaf.buildingName }}
              </button>
            </details>
            <template v-else>
              <button
                v-for="leaf in leaves"
                :key="leaf.buildingCode"
                type="button"
                :title="fullName(leaf)"
                :aria-pressed="model === leaf.buildingCode"
                @click="choose(leaf.buildingCode)"
              >
                {{ leaf.buildingName }}
              </button>
            </template>
          </template>
        </details>
      </div>
      <button v-if="model || legacy" type="button" class="building-clear" @click="choose('')">清空楼栋</button>
    </section>
    <template #reference>
      <button
        ref="trigger"
        class="building-trigger"
        type="button"
        :disabled="disabled"
        :aria-label="'楼栋：' + current"
        :aria-expanded="open"
        aria-haspopup="dialog"
        :title="current"
        @click="toggle"
        @keydown.esc="escape"
      >
        <span>{{ current }}</span><Icon icon="ph:caret-down" aria-hidden="true" />
      </button>
    </template>
  </el-popover>
</template>

<style scoped>
:global(.el-popover.el-popper.bx-directory-select-popper.bx-building-tree-popper) {
  overflow: hidden;
}
.building-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.building-options {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}
.building-clear {
  flex: none;
  border-top: 1px solid var(--bx-border-divider);
  color: var(--bx-color-link);
}
.building-trigger {
  display: flex;
  width: 100%;
  min-width: 0;
  height: var(--bx-size-field);
  align-items: center;
  justify-content: space-between;
  gap: var(--bx-space-2);
  padding: 0 var(--bx-space-picker-trigger-padding);
  border: 1px solid var(--bx-border-input);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-field);
  color: var(--bx-color-picker-text);
  text-align: left;
}
.building-trigger > span {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.building-trigger > svg {
  flex: none;
}
section > input {
  flex: none;
  width: 100%;
  margin-bottom: var(--bx-space-compact);
  min-height: var(--bx-size-touch);
  padding: 0 var(--bx-space-2);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-picker-search);
}
details > details,
details > button {
  margin-inline-start: var(--bx-space-2);
}
summary,
section button {
  min-height: var(--bx-size-touch);
  padding: var(--bx-space-2);
  cursor: pointer;
}
section button {
  display: block;
  text-align: start;
  overflow-wrap: anywhere;
}
section button[aria-pressed='true'] {
  color: var(--bx-color-link);
  font-weight: var(--bx-font-semibold);
}
</style>
