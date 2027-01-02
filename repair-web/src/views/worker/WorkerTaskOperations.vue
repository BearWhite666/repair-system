<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import { ElMessage } from 'element-plus'
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { candidateLabel } from '@/utils/dispatchLoad'
import type { ApiError } from '@/api/http'
import type { Order } from '@/api/progress'
import {
  requestAssignment,
  returnAssignment,
  submitCollaboration,
  uploadCollaboration,
  workerAssignment,
  type RequestType,
  type TaskAssignment,
} from '@/api/taskOperations'

const props = defineProps<{ ticket: Order }>()
const emit = defineEmits<{ changed: []; returned: [] }>()
const open = ref(false)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const assignment = ref<TaskAssignment>()
const type = ref<RequestType | 'RETURN'>('TRANSFER')
const reason = ref('')
const candidate = ref('')
const photos = ref<{ file: File; url: string; id?: string }[]>([])
let load: AbortController | undefined
const options = [
  { value: 'TRANSFER', label: '申请转派' },
  { value: 'COLLABORATE', label: '申请协办' },
  { value: 'RETURN', label: '退回待派单' },
] satisfies { value: RequestType | 'RETURN'; label: string }[]
const pending = computed(() => assignment.value?.request?.status === 'PENDING_APPROVAL')
const candidates = computed(() =>
  (assignment.value?.candidates ?? [])
    .filter((item) => (type.value === 'TRANSFER' ? item.canTransfer : item.canCollaborate))
    .map((item) => ({ value: item.id, label: candidateLabel(item) })),
)
const canSubmit = computed(() => {
  if (loading.value || saving.value || props.ticket.version === undefined) return false
  if (props.ticket.collaborator) return photos.value.length > 0
  if (!assignment.value || !reason.value.trim()) return false
  return type.value === 'RETURN' || (!pending.value && candidates.value.some((item) => item.value === candidate.value))
})

function clearPhotos() {
  for (const photo of photos.value) URL.revokeObjectURL(photo.url)
  photos.value = []
}
function removePhoto(index: number) {
  const [photo] = photos.value.splice(index, 1)
  if (photo) URL.revokeObjectURL(photo.url)
}
function addPhotos(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  error.value = ''
  for (const file of Array.from(input.files || [])) {
    if (photos.value.length >= 3) {
      error.value = '最多上传 3 张照片'
      break
    }
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) || file.size > 5 * 1024 * 1024) {
      error.value = '仅支持 5 MiB 以内的 JPG、PNG 或 WebP 图片'
      continue
    }
    photos.value.push({ file, url: URL.createObjectURL(file) })
  }
  input.value = ''
}

async function refresh() {
  load?.abort()
  const request = new AbortController()
  load = request
  assignment.value = undefined
  error.value = ''
  loading.value = true
  try {
    const result = await workerAssignment(props.ticket.id, request.signal)
    if (request.signal.aborted) return
    if (result.ticket.id !== props.ticket.id || result.ticket.version !== props.ticket.version)
      throw new Error('工单已变化，请关闭后刷新')
    assignment.value = result
  } catch (e) {
    if (!request.signal.aborted) error.value = (e as Error).message
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}
function show() {
  type.value = 'TRANSFER'
  candidate.value = ''
  reason.value = ''
  error.value = ''
  clearPhotos()
  open.value = true
  if (!props.ticket.collaborator) void refresh()
}
function close() {
  if (saving.value) return
  load?.abort()
  open.value = false
  clearPhotos()
}
async function submit() {
  if (!canSubmit.value || props.ticket.version === undefined) return
  const id = props.ticket.id
  const version = props.ticket.version
  saving.value = true
  error.value = ''
  try {
    if (props.ticket.collaborator) {
      const photoIds: string[] = []
      for (const photo of photos.value) {
        photo.id ||= await uploadCollaboration(id, version, photo.file)
        if (!/^[1-9][0-9]{0,18}$/.test(photo.id)) throw new Error('照片上传响应无效')
        photoIds.push(photo.id)
      }
      await submitCollaboration(id, version, photoIds, reason.value.trim() || undefined)
      ElMessage.success('协办照片已保存')
      emit('changed')
    } else if (type.value === 'RETURN') {
      await returnAssignment(id, version, reason.value.trim())
      ElMessage.success('工单已退回待派')
      emit('returned')
    } else {
      await requestAssignment(id, version, type.value, candidate.value, reason.value.trim())
      ElMessage.success('已提交，等待管理员审批')
      emit('changed')
    }
    open.value = false
    clearPhotos()
  } catch (e) {
    error.value = (e as Error).message
    if ((e as ApiError).code === 40901) {
      ElMessage.warning(error.value)
      emit('changed')
    }
  } finally {
    saving.value = false
  }
}
watch(type, () => (candidate.value = ''))
watch(
  () => props.ticket.version,
  () => {
    if (open.value && !saving.value) {
      ElMessage.warning('工单版本已更新，请重新打开办理')
      close()
    }
  },
)
onBeforeUnmount(() => {
  load?.abort()
  clearPhotos()
})
</script>

<template>
  <el-button round @click="show">{{ ticket.collaborator ? '上传协办照片' : '调整任务' }}</el-button>
  <el-dialog
    class="mobile-operation-sheet"
    :model-value="open"
    :title="ticket.collaborator ? '上传协办现场照片' : '调整维修任务'"
    width="min(92vw, 32rem)"
    append-to-body
    align-center
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    @update:model-value="!$event && close()"
  >
    <AppSkeleton v-if="loading" variant="detail" :rows="3" label="正在核对工单与候选维修工…" />
    <div v-else class="space-y-3">
      <template v-if="ticket.collaborator">
        <p class="text-body-sm text-ink-caption">仅补充本工单的处理资料，不会完成或退回工单。</p>
        <input
          type="file"
          aria-label="选择协办照片"
          accept="image/jpeg,image/png,image/webp"
          multiple
          :disabled="saving"
          @change="addPhotos"
        />
        <ul v-if="photos.length" class="space-y-2" aria-label="待上传照片">
          <li v-for="(photo, index) in photos" :key="photo.url" class="flex flex-wrap items-center gap-2">
            <img :src="photo.url" :alt="photo.file.name" class="max-h-16 max-w-24 rounded-control object-contain" />
            <span class="min-w-0 break-words">{{ photo.file.name }}</span>
            <el-button text :disabled="saving" @click="removePhoto(index)">移除</el-button>
          </li>
        </ul>
      </template>
      <template v-else-if="assignment">
        <p v-if="pending" class="text-body-sm text-ink-caption">已有申请在审批中，可继续维修；退回将使原申请失效。</p>
        <p
          v-else-if="assignment.request?.decisionReason"
          class="whitespace-pre-wrap break-words text-body-sm text-ink-caption"
        >
          上次申请：{{ assignment.request.decisionReason }}
        </p>
        <DirectorySelect v-model="type" label="操作" :options="options" form :disabled="saving" />
        <template v-if="type !== 'RETURN' && !pending">
          <DirectorySelect v-model="candidate" label="选择目标维修工" :options="candidates" form :disabled="saving" />
          <p v-if="!candidates.length" class="text-body-sm text-ink-caption">暂无符合条件的维修工</p>
        </template>
      </template>
      <el-input
        v-if="ticket.collaborator || assignment"
        v-model="reason"
        type="textarea"
        :rows="3"
        maxlength="500"
        show-word-limit
        :disabled="saving"
        :aria-label="ticket.collaborator ? '协办说明（选填）' : '调整原因'"
        :placeholder="ticket.collaborator ? '协办说明（选填）' : '请填写调整原因'"
      />
    </div>
    <p v-if="error" class="mt-3 text-body-sm text-danger-fg" role="alert">
      {{ error }} <el-button v-if="!ticket.collaborator && !assignment" text @click="refresh">重试</el-button>
    </p>
    <template #footer>
      <el-button :disabled="saving" @click="close">取消</el-button>
      <el-button type="primary" :disabled="!canSubmit" :loading="saving" @click="submit">
        {{ ticket.collaborator ? '提交资料' : type === 'RETURN' ? '确认退回' : '提交申请' }}
      </el-button>
    </template>
  </el-dialog>
</template>
