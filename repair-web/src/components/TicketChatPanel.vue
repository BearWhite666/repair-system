<script setup lang="ts">
import { mobileCategoryIcon } from '@/utils/mobileTicket'
import UserAvatar from './UserAvatar.vue'
import AppSkeleton from '@/components/AppSkeleton.vue'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import caretLeft from '@iconify-icons/ph/caret-left'
import imageIcon from '@iconify-icons/ph/image'
import { useChatStore } from '@/stores/chat'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/api/progress'
import PrivateTicketImage from './PrivateTicketImage.vue'
const props = defineProps<{
  ticketId: string
  title: string
  person?: string
  location?: string
  category?: string
  mobile?: boolean
  role: 'worker' | 'reporter'
}>()
const emit = defineEmits<{ back: []; loaded: [id: string] }>()
const chat = useChatStore()
const auth = useAuthStore()
const viewport = ref<HTMLElement>()
const heading = ref<HTMLElement>()
const fileInput = ref<HTMLInputElement>()
const draft = ref('')
const file = ref<File>()
const preview = ref('')
const sending = ref(false)
const sendError = ref('')
let version = 0
let clientId = ''
let uploadedId = ''
let lockedText = ''
let lockedFile: File | undefined
const count = computed(() => Array.from(draft.value.trim()).length)
const valid = computed(() => (count.value > 0 || !!file.value) && count.value <= 500 && !sending.value && chat.canSend)
function clearFile() {
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = ''
  file.value = undefined
  uploadedId = ''
  if (fileInput.value) fileInput.value.value = ''
}
function clearDraft() {
  draft.value = ''
  clearFile()
  clientId = ''
  lockedText = ''
  lockedFile = undefined
  sendError.value = ''
}
function chooseFile(event: Event) {
  const picked = (event.target as HTMLInputElement).files?.[0]
  if (!picked) return
  if (!/^image\/(jpeg|png|webp)$/.test(picked.type) || picked.size > 5 * 1024 * 1024 || !picked.size) {
    sendError.value = '请选择不超过5MB的有效图片。'
    return
  }
  clearFile()
  file.value = picked
  preview.value = URL.createObjectURL(picked)
  sendError.value = ''
}
function atBottom() {
  const el = viewport.value
  return !!el && el.scrollHeight - el.scrollTop - el.clientHeight < 64
}
async function receipt(force = false) {
  const current = chat.pendingReceipt,
    el = viewport.value
  if (!current || !el || document.hidden || (chat.readError && !force)) return
  const row = el.querySelector<HTMLElement>('[data-message-id="' + current.throughId + '"]')
  if (!row) return
  const outer = el.getBoundingClientRect(),
    inner = row.getBoundingClientRect()
  if (inner.bottom <= outer.bottom + 2 && inner.bottom >= outer.top) await chat.acknowledge(current.throughId)
}
async function settle(initial = false) {
  await nextTick()
  const el = viewport.value
  if (!el) return
  if (initial) {
    const marker = el.querySelector<HTMLElement>('[data-first-unread]')
    if (marker) el.scrollTop = marker.getBoundingClientRect().top - el.getBoundingClientRect().top + el.scrollTop
    else el.scrollTop = el.scrollHeight
  }
  await receipt()
}
async function open() {
  const own = ++version
  clearDraft()
  sending.value = false
  if ((await chat.open(props.ticketId)) && own === version) {
    await settle(true)
    if (own === version && chat.ready && !chat.denied && chat.ticket === props.ticketId) emit('loaded', props.ticketId)
  }
}
watch(
  () => [props.ticketId, auth.token],
  () => void open(),
  { immediate: true },
)
watch(
  () => chat.denied,
  (denied) => {
    if (denied) {
      ++version
      clearDraft()
      sending.value = false
    }
  },
)
watch(
  () => chat.messages.length,
  async (_, prior) => {
    // 首次打开从首未读定位，不能把长历史直接滚到底并误读。
    if (!prior) return
    const wasBottom = atBottom()
    await nextTick()
    if (wasBottom && viewport.value) viewport.value.scrollTop = viewport.value.scrollHeight
    void receipt()
  },
)
watch(
  () => chat.pendingReceipt?.throughId,
  () => void settle(),
)
async function older() {
  const el = viewport.value,
    prior = el?.scrollHeight ?? 0,
    top = el?.scrollTop ?? 0
  if (await chat.load('older')) {
    await nextTick()
    if (el) el.scrollTop = top + el.scrollHeight - prior
  }
}
async function newer() {
  if (await chat.load('newer')) {
    await nextTick()
    if (viewport.value) viewport.value.scrollTop = viewport.value.scrollHeight
    void receipt()
  }
}
async function submit() {
  if (!valid.value) return
  const own = version,
    text = draft.value.trim(),
    attached = file.value
  // 网络结果不确定时，保持同一客户端幂等标识；改动内容时才换标识。
  if (!clientId || lockedText !== text || lockedFile !== attached) {
    clientId = crypto.randomUUID()
    uploadedId = ''
    lockedText = text
    lockedFile = attached
  }
  sending.value = true
  sendError.value = ''
  try {
    if (attached && !uploadedId) uploadedId = await chat.upload(attached)
    if (own !== version) return
    if (
      (await chat.send({
        clientMessageId: clientId,
        ...(text ? { text } : {}),
        ...(uploadedId ? { imageId: uploadedId } : {}),
      })) &&
      own === version
    ) {
      clearDraft()
      await nextTick()
      if (viewport.value && !chat.pendingReceipt) viewport.value.scrollTop = viewport.value.scrollHeight
    }
  } catch (e) {
    if (own === version) sendError.value = (e as Error).message || '发送失败，原内容已保留，请重试。'
  } finally {
    if (own === version) sending.value = false
  }
}
function resume() {
  if (!document.hidden) {
    chat.signal()
    void receipt()
  }
}
onMounted(() => {
  heading.value?.focus({ preventScroll: true })
  document.addEventListener('visibilitychange', resume)
})
onBeforeUnmount(() => {
  ++version
  clearDraft()
  chat.close()
  document.removeEventListener('visibilitychange', resume)
})
</script>
<template>
  <section
    class="mobile-ticket-chat flex min-w-0 flex-col"
    :class="role === 'worker' ? 'worker-chat' : ''"
    aria-label="工单会话"
  >
    <header class="flex min-w-0 items-start gap-3 border-b border-line pb-3">
      <button
        type="button"
        aria-label="返回工单详情"
        class="grid size-10 shrink-0 place-items-center rounded-control border border-line hover:bg-row-hover"
        @click="emit('back')"
      >
        <Icon :icon="caretLeft" class="size-5" />
      </button>
      <div class="min-w-0 flex-1">
        <h2 ref="heading" tabindex="-1" class="break-words text-title font-semibold focus:outline-none">
          {{ person || (role === 'worker' ? '报修人' : '维修工') }}
        </h2>
        <p class="mobile-chat-ticket-title break-words text-body-sm text-ink-caption">{{ title }}</p>
        <p class="mobile-chat-role hidden">{{ role === 'worker' ? '报修人' : '维修工' }}</p>
      </div>
    </header>
    <button type="button" class="mobile-chat-order hidden" @click="emit('back')">
      <Icon
        :icon="mobileCategoryIcon(category || '')"
        class="mobile-category-icon"
        :data-category="category"
        aria-hidden="true"
      />
      <span class="flex-1"
        ><strong>{{ title }}</strong
        ><small v-if="location">{{ location }}</small></span
      >
      <Icon icon="ph:caret-right" aria-hidden="true" />
    </button>
    <div v-if="chat.error" role="alert" class="py-3 text-body-sm text-danger-fg">
      {{ chat.error }}
      <el-button v-if="!chat.denied" text @click="chat.ready ? chat.load('refresh') : open()">重试</el-button>
    </div>
    <div
      ref="viewport"
      class="chat-history relative min-w-0 space-y-3 overflow-y-auto p-3"
      aria-label="聊天记录"
      @scroll.passive="receipt()"
    >
      <div v-if="chat.hasOlder" class="text-center">
        <el-button text :loading="chat.loading" @click="older">查看较早消息</el-button>
      </div>
      <AppSkeleton v-if="chat.loading && !chat.ready" variant="list" :rows="3" label="正在读取会话…" />
      <p v-else-if="chat.ready && !chat.messages.length" class="py-8 text-center text-ink-caption">
        暂无消息，可以开始沟通
      </p>
      <template v-for="(item, index) in chat.messages" :key="item.id">
        <p
          v-if="
            index === 0 ||
            new Date(item.createdAt).toDateString() !== new Date(chat.messages[index - 1]!.createdAt).toDateString()
          "
          class="mobile-chat-date hidden"
        >
          {{ formatTime(item.createdAt) }}
        </p>
        <div v-if="item.id === chat.firstUnread" data-first-unread class="text-center text-caption text-ink-caption">
          以下为未读消息
        </div>
        <div
          :data-message-id="item.id"
          class="mobile-chat-row flex min-w-0"
          :class="item.senderId === String(auth.user?.id ?? '') ? 'justify-end' : 'justify-start'"
        >
          <UserAvatar
            v-if="item.senderId !== String(auth.user?.id ?? '')"
            class="mobile-chat-avatar hidden"
            :data-role="item.senderRole"
            :name="item.senderName"
            :identity="item.senderId"
          />
          <div class="min-w-0 max-w-[85%]">
            <p
              class="mobile-chat-metadata mb-1 break-words text-caption text-ink-caption"
              :class="item.senderId === String(auth.user?.id ?? '') ? 'text-right' : ''"
            >
              {{ item.senderName }} · {{ formatTime(item.createdAt) }}
            </p>
            <div
              class="mobile-message-bubble space-y-2 rounded-control p-3"
              :data-image-only="!!item.image && !item.text"
              :class="
                item.senderId === String(auth.user?.id ?? '')
                  ? 'bg-primary text-primary-on'
                  : 'bg-primary-subtle text-ink-secondary'
              "
            >
              <p v-if="item.text" class="mobile-message-text whitespace-pre-wrap break-words text-body-sm">
                {{ item.text }}
              </p>
              <PrivateTicketImage v-if="item.image" :photo="item.image" />
            </div>
          </div>
          <UserAvatar
            v-if="item.senderId === String(auth.user?.id ?? '')"
            class="mobile-chat-avatar hidden"
            :data-role="item.senderRole"
            :name="item.senderName"
            :identity="item.senderId"
          />
        </div>
      </template>
      <div v-if="chat.hasNewer" class="text-center">
        <el-button text :loading="chat.loading" @click="newer">查看后续消息</el-button>
      </div>
    </div>
    <p v-if="chat.readError" role="alert" class="text-body-sm text-danger-fg">
      {{ chat.readError }} <el-button text @click="receipt(true)">重试</el-button>
    </p>
    <form
      v-if="chat.ready && chat.canSend && !chat.denied"
      class="space-y-2 border-t border-line pt-3"
      @submit.prevent="submit"
    >
      <div v-if="preview" class="flex items-center gap-2">
        <img :src="preview" alt="待发送图片" class="max-h-20 max-w-[60%] rounded-control" /><el-button
          text
          :disabled="sending"
          @click="clearFile"
          >移除图片</el-button
        >
      </div>
      <div class="mobile-chat-compose flex min-w-0 items-end gap-2">
        <input
          ref="fileInput"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          class="hidden"
          @change="chooseFile"
        />
        <button
          type="button"
          class="grid size-10 shrink-0 place-items-center rounded-control border border-line hover:bg-row-hover"
          aria-label="添加图片"
          :disabled="sending"
          @click="fileInput?.click()"
        >
          <Icon :icon="imageIcon" class="size-5" />
        </button>
        <el-input
          v-model="draft"
          type="textarea"
          :rows="mobile ? 1 : 2"
          :autosize="mobile ? { minRows: 1, maxRows: 4 } : false"
          :disabled="sending"
          aria-label="输入消息"
          placeholder="输入消息…"
        />
        <el-button type="primary" native-type="submit" :loading="sending" :disabled="!valid">发送</el-button>
      </div>
      <p class="mobile-chat-count text-right text-caption text-ink-caption" :data-empty="count === 0">
        {{ count }}/500
      </p>
      <p v-if="sendError" role="alert" class="text-body-sm text-danger-fg">{{ sendError }}</p>
    </form>
    <p v-else-if="chat.ready && !chat.canSend" class="border-t border-line pt-3 text-body-sm text-ink-caption">
      当前会话只读
    </p>
  </section>
</template>
<style scoped>
.chat-history {
  min-height: 240px;
  height: min(52vh, 540px);
}
@media (max-width: 767px) {
  .chat-history {
    min-height: 240px;
    height: max(240px, calc(100dvh - 300px));
  }
  .worker-chat .chat-history {
    height: max(180px, calc(100dvh - 330px));
    min-height: 180px;
  }
}
</style>
