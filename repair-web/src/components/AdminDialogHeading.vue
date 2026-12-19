<script setup lang="ts">
import { Icon } from '@iconify/vue'
defineProps<{ id: string; title: string; subtitle: string; icon?: string; danger?: boolean }>()
</script>

<template>
  <div class="admin-dialog-heading">
    <span v-if="icon" class="admin-dialog-symbol" :class="{ 'admin-dialog-symbol--danger': danger }">
      <Icon :icon="icon" aria-hidden="true" />
    </span>
    <div class="admin-dialog-label">
      <h2 :id="id">{{ title }}</h2>
      <p>{{ subtitle }}</p>
    </div>
    <slot />
  </div>
</template>

<style>
.reference-dialog .el-dialog__header {
  padding-bottom: var(--bx-space-columns-header);
}
.reference-dialog .el-dialog__headerbtn {
  inset-inline-end: var(--bx-space-6);
  top: var(--bx-space-6);
  width: var(--bx-size-pager);
  height: var(--bx-size-pager);
}
.reference-dialog .el-dialog__footer {
  padding-top: var(--bx-space-columns-footer);
}
.reference-dialog :is(.el-dialog__footer, .user-footer) .el-button {
  min-height: var(--bx-size-control);
}
.reference-dialog.reference-dialog--import {
  background: var(--bx-color-field);
}
</style>

<style scoped>
.admin-dialog-heading {
  display: flex;
  min-height: var(--bx-columns-heading-height);
  align-items: center;
  gap: var(--bx-space-3);
  padding-inline-end: var(--bx-space-10);
}
.admin-dialog-symbol {
  display: grid;
  height: var(--bx-size-touch);
  flex: 0 0 var(--bx-size-touch);
  place-items: center;
  border-radius: var(--bx-radius-columns-symbol);
  background: var(--bx-color-columns-symbol);
  color: var(--bx-color-link);
}
.admin-dialog-symbol--danger {
  background: var(--bx-color-dialog-danger-symbol);
  color: var(--bx-color-danger);
}
.admin-dialog-symbol svg {
  width: 22px;
  height: 22px;
}
.admin-dialog-label {
  min-width: 0;
  flex: 1;
}
.admin-dialog-label h2 {
  color: var(--bx-text-primary);
  font-size: var(--bx-text-19);
  font-weight: var(--bx-font-bold);
}
.admin-dialog-label p {
  margin-top: var(--bx-space-half);
  color: var(--bx-text-caption);
  font-size: var(--bx-text-12);
  overflow-wrap: anywhere;
}
</style>
