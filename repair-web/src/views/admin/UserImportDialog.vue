<script setup lang="ts">
import { ref } from 'vue'
import AdminDialogHeading from '@/components/AdminDialogHeading.vue'
import type { Job } from '@/api/users'
import UserImportForm from './UserImportForm.vue'

const open = defineModel<boolean>({ required: true })
const emit = defineEmits<{ closed: []; submitted: [job: Job]; settled: [job: Job] }>()
const busy = ref(false)
</script>

<template>
  <el-dialog
    v-model="open"
    title="批量导入"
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
      <AdminDialogHeading :id="titleId" title="批量导入" subtitle="从 CSV 文件添加用户" />
    </template>
    <UserImportForm
      @busy="busy = $event"
      @close="open = false"
      @submitted="emit('submitted', $event)"
      @settled="emit('settled', $event)"
    />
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
</style>
