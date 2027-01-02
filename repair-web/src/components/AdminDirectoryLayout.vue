<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { computed, useSlots } from 'vue'
import AdminPage from '@/components/AdminPage.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'

const props = withDefaults(
  defineProps<{
    title: string
    countLabel: string
    selectionUnit: string
    total: number
    selected: number
    page: number
    pageSize: number
    pageSizes: { value: number; label: string }[]
    tableVisible?: boolean
    stableToolbar?: boolean
    showCount?: boolean
    tableCard?: boolean
  }>(),
  { tableVisible: true, showCount: true, tableCard: true },
)
const slots = useSlots()
const selectionVisible = computed(() => props.selected > 0 && !!slots.selection)
const emit = defineEmits<{
  'clear-selection': []
  'update:page-size': [number]
  'page-size-change': []
  'page-change': [number]
}>()
</script>

<template>
  <AdminPage :title="title" data-admin-directory-layout>
    <template v-if="showCount" #badge
      ><span class="directory-count">{{ total }}</span></template
    >
    <template v-if="$slots.actions" #actions><slot name="actions" /></template>
    <slot name="segments" />
    <slot name="notices" />
    <div :class="stableToolbar ? 'directory-fixed-toolbar' : 'directory-flow-toolbar'">
      <div
        v-if="selectionVisible || (stableToolbar && $slots.selection)"
        class="tools bulk"
        :class="{ 'directory-toolbar-hidden': !selectionVisible }"
        :inert="!selectionVisible"
      >
        <strong class="text-link">本页已选 {{ selected }} {{ selectionUnit }}</strong>
        <slot name="selection" />
        <button type="button" class="cancel" @click="emit('clear-selection')">
          <Icon icon="ph:x-circle" />取消选择
        </button>
      </div>
      <div
        v-if="stableToolbar || !selectionVisible"
        class="directory-default-toolbar"
        :class="{ 'directory-toolbar-hidden': selectionVisible }"
        :inert="selectionVisible"
      >
        <slot name="filters" />
      </div>
    </div>
    <template v-if="tableVisible !== false">
      <div v-if="tableCard" class="user-table-card">
        <slot name="table" />
      </div>
      <slot v-else name="table" />
    </template>
    <slot v-else name="table-status" />
    <footer
      v-if="tableVisible !== false"
      class="user-pagination mt-4 flex flex-wrap items-center gap-2 text-body-sm text-ink-caption"
    >
      <span class="mr-auto">共 {{ total }} {{ countLabel }}</span>
      <DirectorySelect
        :model-value="pageSize"
        class="directory-select--page"
        label="每页条数"
        :options="pageSizes"
        pill
        @update:model-value="emit('update:page-size', $event)"
        @change="emit('page-size-change')"
      />
      <el-pagination
        :current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="prev, pager, next"
        :pager-count="5"
        @current-change="emit('page-change', $event)"
      />
    </footer>
    <slot />
  </AdminPage>
</template>

<style scoped src="../views/admin/directory.css"></style>
<style scoped>
.directory-flow-toolbar,
.directory-flow-toolbar .directory-default-toolbar {
  display: contents;
}
.directory-fixed-toolbar {
  display: grid;
  margin-block: 0 var(--bx-space-4);
}
.directory-fixed-toolbar > * {
  grid-area: 1 / 1;
  min-width: 0;
  margin: 0;
}
.directory-fixed-toolbar .directory-default-toolbar {
  display: flex;
  align-items: center;
}
.directory-toolbar-hidden {
  visibility: hidden;
}
.directory-select--page {
  width: 122px;
}
.bulk :deep(button) {
  display: flex;
  align-items: center;
}
.bulk :deep(button) {
  width: clamp(112px, 9.5vw, 128px);
  height: 35px;
  justify-content: center;
  gap: var(--bx-space-action-caption);
  font-size: var(--bx-text-13);
  border-radius: var(--bx-radius-control);
  color: var(--bx-color-link);
  background: var(--bx-color-primary-subtle);
}
.bulk :deep(.enable) {
  background: var(--bx-color-success-bg);
  color: var(--bx-color-success-fg);
}
.bulk :deep(.disable) {
  background: var(--bx-color-danger-bg);
  color: var(--bx-color-danger-fg);
}
.bulk :deep(.cancel) {
  background: var(--bx-color-soft);
  color: var(--bx-text-secondary);
  margin-left: auto;
}
.bulk :deep(small) {
  min-width: 18px;
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-bulk-count-bg);
  color: inherit;
}

.bulk :deep(button:disabled) {
  opacity: 0.5;
}
.bulk :deep(button:hover:not(:disabled)) {
  filter: brightness(0.93);
}
.bulk :deep(.iconify) {
  width: 16px;
  height: 16px;
}
@media (width < 768px) {
  .bulk .cancel {
    margin-left: 0;
  }
  .bulk :deep(button) {
    width: calc(50% - 4px);
    min-height: var(--bx-size-touch);
  }
  .bulk strong {
    width: 100%;
  }
  .directory-fixed-toolbar .bulk {
    gap: var(--bx-space-2);
  }
  .directory-fixed-toolbar .bulk strong {
    width: auto;
    white-space: nowrap;
  }
  .directory-fixed-toolbar .bulk :deep(button) {
    flex: 1 0 auto;
    width: auto;
    padding-inline: var(--bx-space-1);
  }
  .user-pagination {
    justify-content: center;
  }
}
</style>
