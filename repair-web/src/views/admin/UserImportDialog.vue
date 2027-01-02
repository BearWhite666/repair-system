<script setup lang="ts">
import { ref } from 'vue'
import AdminImportDialog from '@/components/AdminImportDialog.vue'
import type { Job } from '@/api/users'
import UserImportForm from './UserImportForm.vue'

const open = defineModel<boolean>({ required: true })
const emit = defineEmits<{ closed: []; submitted: [job: Job]; settled: [job: Job] }>()
const busy = ref(false)
</script>

<template>
  <AdminImportDialog
    v-model="open"
    title="批量导入"
    subtitle="从 CSV 文件导入用户"
    :busy="busy"
    @closed="emit('closed')"
  >
    <UserImportForm
      @busy="busy = $event"
      @close="open = false"
      @submitted="emit('submitted', $event)"
      @settled="emit('settled', $event)"
    />
  </AdminImportDialog>
</template>
