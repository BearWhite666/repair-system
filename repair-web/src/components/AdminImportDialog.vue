<script setup lang="ts">
import AdminDialogHeading from './AdminDialogHeading.vue'

defineProps<{ title: string; subtitle: string; busy?: boolean }>()
const open = defineModel<boolean>({ required: true })
const emit = defineEmits<{ closed: [] }>()
</script>

<template>
  <el-dialog
    v-model="open"
    :title="title"
    class="reference-dialog reference-dialog--import"
    :show-close="!busy"
    :close-on-press-escape="!busy"
    width="480px"
    align-center
    destroy-on-close
    :close-on-click-modal="!busy"
    @closed="emit('closed')"
  >
    <template #header="{ titleId }">
      <AdminDialogHeading :id="titleId" :title="title" :subtitle="subtitle" />
    </template>
    <slot />
  </el-dialog>
</template>

<style scoped>
:global(.reference-dialog--import .el-dialog__headerbtn) {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  right: var(--bx-space-5);
  top: var(--bx-space-5);
  border-radius: var(--bx-radius-pill);
  background: var(--bx-color-soft);
}
:global(.reference-dialog--import .import-cancel.el-button) {
  --el-button-bg-color: transparent;
  --el-button-border-color: var(--bx-border-input);
  --el-button-text-color: var(--bx-text-secondary);
  --el-button-hover-bg-color: var(--bx-color-soft);
  --el-button-hover-border-color: var(--bx-border-input-hover);
  --el-button-hover-text-color: var(--bx-text-primary);
  --el-button-active-bg-color: var(--bx-color-soft);
  --el-button-active-border-color: var(--bx-border-input-hover);
  --el-button-active-text-color: var(--bx-text-primary);

  font-weight: var(--bx-font-semibold);
}
</style>
