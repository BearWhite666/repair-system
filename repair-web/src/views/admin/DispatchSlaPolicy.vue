<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { readSlaPolicy, saveSlaPolicy, type SlaPolicy } from '@/api/dispatch'
import type { ApiError } from '@/api/http'

const repairLimits = [
  { label: '高优先级', hours: 4 },
  { label: '普通', hours: 24 },
  { label: '低优先级', hours: 72 },
] as const

const available = ref(false)
const open = ref(false)
const policy = ref<SlaPolicy>()
const selected = ref(false)
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const saveError = ref('')
let disposed = false

function inaccessible(error: unknown) {
  const status = (error as ApiError)?.status
  return status === 401 || status === 403 || status === 404 || status === 405
}

async function load() {
  if (loading.value) return
  loading.value = true
  policy.value = undefined
  loadError.value = ''
  try {
    const current = await readSlaPolicy()
    if (disposed) return
    if (!current) {
      available.value = false
      open.value = false
      return
    }
    policy.value = current
    selected.value = current.autoReassign
    available.value = true
  } catch (error) {
    if (disposed) return
    available.value = !inaccessible(error)
    if (available.value) loadError.value = '未能读取超时策略，请重试。'
    else open.value = false
  } finally {
    loading.value = false
  }
}

function show() {
  open.value = true
  saveError.value = ''
  void load()
}

async function save() {
  const before = policy.value
  if (!before || before.autoReassign === selected.value || saving.value || loading.value) return
  saving.value = true
  saveError.value = ''
  try {
    const current = await saveSlaPolicy(selected.value, before.version)
    if (disposed) return
    policy.value = current
    selected.value = current.autoReassign
    open.value = false
    ElMessage.success('超时策略已保存')
  } catch (error) {
    if (disposed) return
    const result = error as ApiError
    if (inaccessible(error)) {
      available.value = false
      open.value = false
      ElMessage.warning('当前无法修改超时策略')
    } else if (result.status === 409 || result.reason === 'SLA_POLICY_CHANGED') {
      saveError.value = '策略已被更新。请查看当前设置，再决定是否修改。'
      await load()
    } else {
      saveError.value = '未能确认保存结果，请重试。'
    }
  } finally {
    saving.value = false
  }
}

onMounted(load)
onBeforeUnmount(() => {
  disposed = true
})
</script>

<template>
  <el-button v-if="available" @click="show">
    <template #icon><Icon icon="ph:timer" /></template>超时策略
  </el-button>

  <el-dialog
    :model-value="open"
    title="维修超时策略"
    class="reference-dialog"
    append-to-body
    align-center
    width="min(92vw, 32rem)"
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @update:model-value="!$event && !saving && (open = false)"
  >
    <div class="space-y-3">
      <div>
        <h3 class="mb-2 font-semibold text-ink">维修时限</h3>
        <dl class="grid grid-cols-3 divide-x divide-line rounded-control bg-surface-sunken py-3 text-center">
          <div v-for="limit in repairLimits" :key="limit.label" class="px-2">
            <dt class="text-ink-secondary">{{ limit.label }}</dt>
            <dd class="mt-1 font-semibold text-ink">{{ limit.hours }} 小时</dd>
          </div>
        </dl>
      </div>
      <AppSkeleton v-if="loading" variant="detail" :rows="3" label="正在读取超时策略…" />
      <AdminEmptyState v-else-if="loadError" error icon="ph:cloud-slash" :title="loadError">
        <el-button round @click="load">重试</el-button>
      </AdminEmptyState>
      <template v-else-if="policy">
        <div class="flex flex-wrap items-center justify-between gap-2 border-t border-line pt-3">
          <label for="sla-auto-reassign" class="cursor-pointer text-title-sm font-semibold text-ink"
            >超时自动改派</label
          >
          <el-switch
            id="sla-auto-reassign"
            v-model="selected"
            size="large"
            aria-label="超时自动改派"
            :disabled="saving"
          />
        </div>
        <p v-if="selected && !policy.autoReassign" class="text-body text-ink-secondary">
          仅对启用后到期的已派单工单自动改派；无合适人选时保留原负责人。
        </p>
      </template>
      <p v-if="saveError" role="alert" class="text-body-sm text-danger-fg">{{ saveError }}</p>
    </div>
    <template #footer>
      <el-button :disabled="saving" @click="open = false">取消</el-button>
      <el-button
        type="primary"
        :loading="saving"
        :disabled="loading || !policy || policy.autoReassign === selected"
        @click="save"
        >保存设置</el-button
      >
    </template>
  </el-dialog>
</template>
