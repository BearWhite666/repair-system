<script setup lang="ts">
import { ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  businessErrorNotice,
  dismissBusinessErrorNotice,
  dismissErrorNotice,
  errorNotice,
} from '@/diagnostics/clientErrors'

const copyFeedback = ref('')
watch(errorNotice, () => {
  copyFeedback.value = ''
})

async function copyNumber() {
  if (!errorNotice.value) return
  try {
    await navigator.clipboard.writeText(errorNotice.value.id)
    copyFeedback.value = '已复制'
  } catch {
    copyFeedback.value = '未能自动复制，请选中编号手动复制'
  }
}
</script>

<template>
  <aside
    v-if="errorNotice || businessErrorNotice"
    class="fixed inset-x-4 top-4 z-50 ml-auto max-w-md rounded-xl border border-line bg-surface p-4 shadow-popover"
    aria-label="错误处理"
  >
    <div class="flex items-start gap-3">
      <Icon icon="ph:warning-circle" class="mt-1 size-5 shrink-0 text-link" aria-hidden="true" />
      <div class="min-w-0 grow">
        <template v-if="errorNotice">
          <p role="alert" class="font-semibold text-ink">暂时没有完成，请稍后重试</p>
          <p v-if="errorNotice.status === 'pending'" role="status" class="text-body-sm text-ink-secondary">
            正在发送诊断信息…
          </p>
          <template v-else>
            <p v-if="errorNotice.status === 'local'" class="text-body-sm text-ink-secondary">本地编号（未送达）</p>
            <p v-else class="text-body-sm text-ink-secondary">如问题持续，可把错误编号提供给管理员。</p>
            <p class="my-2 break-all font-mono text-body-sm text-ink">{{ errorNotice.id }}</p>
            <button type="button" class="min-h-10 rounded-md border border-line px-3 text-link" @click="copyNumber">
              复制错误编号
            </button>
          </template>
          <p v-if="copyFeedback" role="status" class="mt-2 text-body-sm text-ink-secondary">{{ copyFeedback }}</p>
        </template>
        <template v-else-if="businessErrorNotice">
          <p role="alert" class="font-semibold text-ink">{{ businessErrorNotice.title }}</p>
          <p class="mt-2 break-words text-body-sm text-ink-secondary">{{ businessErrorNotice.detail }}</p>
        </template>
      </div>
      <button
        type="button"
        class="min-h-10 shrink-0 px-2 text-ink-secondary"
        @click="errorNotice ? dismissErrorNotice() : dismissBusinessErrorNotice()"
      >
        关闭
      </button>
    </div>
  </aside>
</template>
