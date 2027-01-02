<script setup lang="ts" generic="T extends string | number">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { Icon } from '@iconify/vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId } from 'vue'

const props = defineProps<{
  label: string
  options: { value: T; label: string; disabled?: boolean }[]
  form?: boolean
  disabled?: boolean
  placeholder?: string
  searchPlaceholder?: string
  busy?: boolean
  pill?: boolean
}>()
const model = defineModel<T>({ required: true })
const emit = defineEmits<{ change: []; opened: [] }>()
const opened = ref(false)
const query = ref('')
const trigger = ref<HTMLButtonElement>()
const panel = ref<HTMLDivElement>()
const search = ref<HTMLInputElement>()
const listId = useId()
const current = computed(
  () => props.options.find((item) => item.value === model.value)?.label ?? props.placeholder ?? props.label,
)
const matches = computed(() => {
  const needle = query.value.trim().toLocaleLowerCase()
  return props.options.filter((item) => item.label.toLocaleLowerCase().includes(needle))
})

function optionButtons() {
  return Array.from(panel.value?.querySelectorAll<HTMLButtonElement>('[role=option]:not(:disabled)') ?? [])
}
function close(restoreFocus = false) {
  opened.value = false
  if (restoreFocus) trigger.value?.focus({ preventScroll: true })
}
const mountPoint = ref<HTMLElement>()
function open() {
  if (props.disabled) return
  mountPoint.value = props.form ? (trigger.value?.closest<HTMLElement>('.el-dialog') ?? undefined) : undefined
  query.value = ''
  opened.value = true
  emit('opened')
}
function initialFocus() {
  if (!opened.value || !props.searchPlaceholder) return
  search.value?.focus({ preventScroll: true })
}
function navigate(event: KeyboardEvent) {
  if (event.key === 'Escape' && opened.value) {
    event.preventDefault()
    event.stopPropagation()
    close(true)
    return
  }
  if (event.key === 'Tab' && opened.value) {
    close(true)
    return
  }
  if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp' && event.key !== 'Home' && event.key !== 'End') return
  if ((event.key === 'Home' || event.key === 'End') && event.target === search.value) return
  event.preventDefault()
  if (!opened.value) open()
  void nextTick(() => {
    if (!opened.value) return
    const items = optionButtons()
    const currentIndex = items.findIndex((item) => item === document.activeElement)
    const selectedIndex = items.findIndex((item) => item.getAttribute('aria-selected') === 'true')
    const next =
      event.key === 'Home'
        ? 0
        : event.key === 'End'
          ? items.length - 1
          : currentIndex < 0
            ? event.target === search.value
              ? event.key === 'ArrowDown'
                ? 0
                : items.length - 1
              : Math.max(0, selectedIndex)
            : (currentIndex + (event.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length
    items[next]?.focus()
  })
}
function choose(value: T) {
  const changed = value !== model.value
  model.value = value
  close(true)
  if (changed) emit('change')
}
function outside(event: Event) {
  const target = event.target
  if (opened.value && target instanceof Node && !trigger.value?.contains(target) && !panel.value?.contains(target))
    close()
}
onMounted(() => {
  document.addEventListener('pointerdown', outside, true)
  document.addEventListener('focusin', outside)
})
onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', outside, true)
  document.removeEventListener('focusin', outside)
})
</script>

<template>
  <div class="directory-select">
    <el-popover
      :visible="opened"
      :append-to="mountPoint"
      placement="bottom-start"
      role="dialog"
      :show-arrow="false"
      :offset="7"
      width="auto"
      :persistent="false"
      popper-class="bx-directory-select-popper"
      @after-enter="initialFocus"
    >
      <div ref="panel" class="ds-panel" @keydown="navigate">
        <input
          v-if="searchPlaceholder"
          ref="search"
          v-model="query"
          type="search"
          :aria-label="searchPlaceholder"
          :placeholder="searchPlaceholder"
          autocomplete="off"
          class="ds-search"
          @keydown.enter.prevent="
            matches.find((item) => !item.disabled) && choose(matches.find((item) => !item.disabled)!.value)
          "
        />
        <div :id="listId" class="ds-list" role="listbox" :aria-label="label" :aria-busy="busy">
          <AppSkeleton v-if="busy" variant="text" :rows="3" class="ds-empty" label="正在加载…" />
          <p v-else-if="!matches.length" role="status" class="ds-empty">\u672a\u627e\u5230\u5339\u914d\u9009\u9879</p>
          <button
            v-for="item in matches"
            :key="item.value"
            type="button"
            role="option"
            :aria-selected="item.value === model"
            :disabled="item.disabled"
            tabindex="-1"
            class="ds-option"
            @click="choose(item.value)"
          >
            <span>{{ item.label }}</span>
            <Icon v-if="item.value === model" icon="ph:check" aria-hidden="true" />
          </button>
        </div>
      </div>
      <template #reference>
        <button
          ref="trigger"
          type="button"
          class="ds-trigger"
          :class="{ 'ds-pill': pill, 'ds-form': form }"
          :disabled="disabled"
          :aria-label="label + '\uff1a' + current"
          aria-haspopup="listbox"
          :aria-expanded="opened"
          :data-open="opened"
          :aria-controls="opened ? listId : undefined"
          @click="opened ? close() : open()"
          @keydown="navigate"
        >
          <span>{{ current }}</span>
          <Icon icon="ph:caret-down" aria-hidden="true" />
        </button>
      </template>
    </el-popover>
  </div>
</template>

<style>
.el-popover.el-popper.bx-directory-select-popper {
  box-sizing: border-box;
  width: min(var(--bx-picker-width), calc(100vw - var(--bx-space-4))) !important;
  min-width: 0;
  max-height: var(--bx-picker-height);
  overflow: auto;
  padding: var(--bx-space-picker-padding);
  border: 1px solid var(--bx-border-picker);
  border-radius: var(--bx-radius-xl);
  background: var(--bx-color-picker-panel);
  color: var(--bx-text-primary);
  box-shadow: var(--bx-shadow-picker);
  backdrop-filter: blur(var(--bx-picker-blur));
}
</style>

<style scoped>
.directory-select {
  min-width: 0;
}
.ds-trigger {
  display: inline-flex;
  width: 100%;
  height: var(--bx-size-control);
  min-width: 0;
  align-items: center;
  justify-content: space-between;
  gap: var(--bx-space-2);
  padding: 0 var(--bx-space-picker-trigger-padding);
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-picker-trigger);
  color: var(--bx-color-picker-text);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-regular);
}
.ds-trigger:not(.ds-form) {
  box-shadow: var(--bx-shadow-input);
}
.ds-trigger > span {
  min-width: 0;
  flex: 1;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.ds-trigger > svg {
  flex: none;
  transition: transform var(--bx-picker-duration) ease;
}
.ds-trigger[data-open='true'] > svg {
  transform: rotate(180deg);
}
.ds-trigger[data-open='true'],
.ds-trigger:focus-visible {
  outline: none;
  box-shadow: var(--bx-shadow-picker-trigger);
}
.ds-form {
  height: var(--bx-size-field);
  border: 1px solid var(--bx-border-input);
  background: var(--bx-color-field);
}
.ds-option:disabled {
  color: var(--bx-text-disabled);
  cursor: not-allowed;
}
.ds-pill {
  border-radius: var(--bx-radius-pill);
}
.ds-panel {
  min-width: 0;
}
.ds-search {
  display: block;
  width: 100%;
  height: var(--bx-picker-search-height);
  margin: 0 0 var(--bx-space-compact);
  padding: 0 var(--bx-space-picker-search-padding);
  border: 0;
  border-radius: var(--bx-radius-picker-option);
  background: var(--bx-color-picker-search);
  color: var(--bx-color-picker-text);
  font-size: var(--bx-text-13);
}
.ds-search:focus {
  outline: none;
  box-shadow: var(--bx-shadow-picker-search);
}
.ds-option {
  display: flex;
  width: 100%;
  min-height: var(--bx-picker-option-height);
  align-items: center;
  justify-content: space-between;
  gap: var(--bx-space-2);
  padding: 0 var(--bx-space-picker-option-padding);
  border-radius: var(--bx-radius-picker-option);
  background: transparent;
  color: var(--bx-color-picker-text);
  font-size: var(--bx-text-14);
  font-weight: var(--bx-font-regular);
  text-align: left;
}
.ds-option > span {
  overflow-wrap: anywhere;
}
.ds-option > svg {
  flex: none;
}
.ds-option:hover {
  background: var(--bx-color-picker-hover);
}
.ds-option[aria-selected='true'] {
  background: var(--bx-color-picker-selected-bg);
  color: var(--bx-color-picker-selected-text);
}
.ds-option:focus-visible {
  outline: none;
  box-shadow: var(--bx-shadow-picker-option);
}
.ds-empty {
  padding: var(--bx-space-2);
  color: var(--bx-text-caption);
  font-size: var(--bx-text-13);
}
@media (max-width: 767px) {
  .ds-trigger,
  .ds-option,
  .ds-search {
    min-height: var(--bx-size-touch);
  }
}
@media (prefers-reduced-motion: reduce) {
  .ds-trigger > svg {
    transition: none;
  }
}
</style>
