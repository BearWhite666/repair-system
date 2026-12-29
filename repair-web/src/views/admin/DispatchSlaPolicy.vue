<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ElMessage } from 'element-plus'
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { readSlaPolicy, saveSlaPolicy, type SlaPolicy } from '@/api/dispatch'
import type { ApiError } from '@/api/http'
import { formatTime } from '@/api/progress'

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
      <p class="text-body-sm text-ink-secondary">维修时限：高优先级 4 小时，普通 24 小时，低优先级 72 小时。</p>
      <p class="text-body-sm text-ink-secondary">到期仍未完成维修时，提醒管理员和已分配的维修工，每人只收到一次。</p>
      <p v-if="loading" role="status" class="text-body-sm text-ink-caption">正在读取超时策略…</p>
      <p v-else-if="loadError" role="alert" class="text-body-sm text-danger-fg">
        {{ loadError }} <el-button link type="primary" @click="load">重试</el-button>
      </p>
      <template v-else-if="policy">
        <div class="flex flex-wrap items-center justify-between gap-2 border-t border-line pt-3">
          <span class="font-semibold text-ink">超时自动改派</span>
          <el-switch v-model="selected" aria-label="超时自动改派" :disabled="saving" />
        </div>
        <p v-if="policy.autoReassign && policy.effectiveFrom" class="text-body-sm text-ink-caption">
          已启用 · 生效时间
          <time :datetime="policy.effectiveFrom">{{ formatTime(policy.effectiveFrom) }}</time>
        </p>
        <p class="text-body-sm text-ink-secondary">
          启用后仅处理之后到期的「已派单」工单。「维修中」只提醒；没有合适人选时保留原负责人，由管理员协调。
        </p>
        <p v-if="selected && !policy.autoReassign" class="text-body-sm text-warning-fg">
          「已派单」不代表师傅尚未开始维修。开启后，符合条件的超时工单可能更换负责人。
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
