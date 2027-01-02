<script setup lang="ts">
import { computed, onBeforeUnmount, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import imageIcon from '@iconify-icons/ph/image'
import arrowRight from '@iconify-icons/ph/arrow-right'
import bookOpen from '@iconify-icons/ph/book-open'
import pet from '@/assets/repair-pet.svg'
import send from '@iconify-icons/ph/paper-plane-right'
import minus from '@iconify-icons/ph/minus'
import close from '@iconify-icons/ph/x'
import refresh from '@iconify-icons/ph/arrow-counter-clockwise'
import { useAuthStore } from '@/stores/auth'
import { assistantApi, type AssistantDraft, type AssistantResult } from '@/api/assistant'
import { createAssistantReportDraft, prepareAssistantDescription, revokeFaqReportDraft } from '@/utils/faqReportDraft'
import { encodeAssistantPhoto, validateAssistantPhoto } from '@/utils/assistantImage'

type Photo = { file: File; url: string }
type Turn = {
  description: string
  photos: Photo[]
  result?: AssistantResult
  localReply?: string
}

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()
const expanded = ref(false)
const launcher = ref<HTMLButtonElement>()
const editor = ref<HTMLTextAreaElement>()
const messages = ref<HTMLElement>()
const description = ref('')
const pendingPhotos = ref<Photo[]>([])
const transcript = ref<Turn[]>([])
const result = ref<AssistantResult>()
const sessionId = ref<string>()
const photoInput = ref<HTMLInputElement>()
const busy = ref(false)
const moving = ref(false)
const modelExhausted = ref(false)
const issue = ref('')
const openedAt = ref(new Date())
let request: AbortController | undefined
let generation = 0

const welcome = '你好！哪里出了故障？可以描述一下，也可以发送现场照片。'
const draftOffer = '目前还不能确定故障原因，需要维修工现场检查。可以提交工单，我帮你整理已有信息。'
const completed = '可以提交工单，在报修页核对内容。'
const localAcknowledgement = '已保留补充原话，提交工单时可以核对。'
const count = computed(() => Array.from(description.value.trim()).length)
const allPhotos = computed(() => [...transcript.value.flatMap((turn) => turn.photos), ...pendingPhotos.value])
const canSend = computed(
  () => !busy.value && !moving.value && count.value <= 500 && (count.value > 0 || pendingPhotos.value.length > 0),
)
const chatTime = computed(() => {
  const date = openedAt.value
  const day =
    date.toDateString() === new Date().toDateString()
      ? '今天'
      : date.toLocaleDateString('zh-CN', { month: 'numeric', day: 'numeric' })
  return day + ' ' + date.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false })
})

function cancelActive() {
  const id = sessionId.value
  generation++
  request?.abort()
  request = undefined
  sessionId.value = undefined
  busy.value = false
  if (id) void assistantApi.cancel(id).catch(() => undefined)
}

function resetLocal() {
  cancelActive()
  for (const photo of allPhotos.value) URL.revokeObjectURL(photo.url)
  pendingPhotos.value = []
  transcript.value = []
  description.value = ''
  result.value = undefined
  issue.value = ''
  modelExhausted.value = false
  openedAt.value = new Date()
}

function restart() {
  resetLocal()
  if (expanded.value) void nextTick(() => editor.value?.focus({ preventScroll: true }))
}

watch(
  () => [auth.token, auth.user?.id],
  () => {
    expanded.value = false
    resetLocal()
  },
  { flush: 'sync' },
)
onBeforeUnmount(resetLocal)

function choose(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  issue.value = ''
  for (const file of Array.from(input.files ?? [])) {
    if (allPhotos.value.length >= 3) {
      issue.value = '当前对话最多添加 3 张照片'
      break
    }
    const error = validateAssistantPhoto(file)
    if (error) {
      issue.value = error
      continue
    }
    pendingPhotos.value.push({ file, url: URL.createObjectURL(file) })
  }
  input.value = ''
}

function removePhoto(index: number) {
  const [photo] = pendingPhotos.value.splice(index, 1)
  if (photo) URL.revokeObjectURL(photo.url)
  issue.value = ''
}

function faqReference(reply: AssistantResult | undefined) {
  if (!reply || reply.status === 'EMERGENCY' || reply.source === 'SAFETY' || reply.source === 'OFFLINE')
    return undefined
  return reply.faqGuidance?.answer ? reply.faqGuidance : undefined
}

function replyText(turn: Turn) {
  if (turn.localReply) return turn.localReply
  const reply = turn.result
  if (!reply) return ''
  // 旧接口仍可进入同一聊天气泡；险情和服务不可用时不展示不可靠的帮助内容。
  if (reply.status === 'EMERGENCY') return reply.reply || '存在安全风险，请停止自行处理，尽快提交工单。'
  if (reply.source === 'SAFETY') return reply.reply || '请勿自行操作或维修。可以提交工单，由维修工现场处理。'
  if (reply.source === 'OFFLINE' || reply.status === 'BUDGET_EXHAUSTED') return reply.reply || draftOffer
  if (reply.reply?.trim()) return reply.reply
  const faq = faqReference(reply)
  return (
    [faq?.answer, reply.question].filter(Boolean).join('\n\n') || (reply.status === 'ASK_USER' ? draftOffer : completed)
  )
}

async function sendMessage() {
  if (!canSend.value) return
  const user = auth.user
  const token = auth.token
  if (!user?.roles.includes('REPORTER') || !token) return
  const text = description.value.trim()
  const photos = pendingPhotos.value.slice()
  const index = transcript.value.push({ description: text, photos }) - 1
  description.value = ''
  pendingPhotos.value = []
  issue.value = ''
  if (modelExhausted.value) {
    transcript.value[index].localReply = localAcknowledgement
    return
  }

  const current = ++generation
  const active = () => generation === current && auth.token === token && auth.user?.id === user.id
  const controller = new AbortController()
  request = controller
  busy.value = true
  let preparingPhotos = true
  try {
    // 诊断仅发送这一条消息的重编码照片；原始文件固定归属其消息，用于后续工单交接。
    const images = await Promise.all(photos.map(({ file }) => encodeAssistantPhoto(file)))
    if (!active()) return
    preparingPhotos = false
    const reply = await assistantApi.turn(
      { sessionId: sessionId.value, description: text || '请根据现场照片协助判断。', images },
      controller.signal,
    )
    if (!active()) return
    sessionId.value = reply.sessionId
    transcript.value[index].result = reply
    result.value = reply
    // 后端控制主动追问上限；即使不再允许主动追问，用户仍可自愿补充并更新实际工单草稿。
    // 真正的异常或本轮服务已结束时，才只保留原话，不发送新的模型请求。
    modelExhausted.value =
      reply.status === 'EMERGENCY' ||
      reply.status === 'BUDGET_EXHAUSTED' ||
      reply.status === 'USER_REQUESTED_REPORT' ||
      reply.source === 'SAFETY' ||
      reply.source === 'OFFLINE'
  } catch (e) {
    if (active() && !controller.signal.aborted) {
      transcript.value[index].localReply = preparingPhotos
        ? '照片暂时无法分析，已保存在对话中。可以继续文字描述或提交工单。'
        : draftOffer
      issue.value = preparingPhotos && e instanceof Error ? e.message : ''
      if (!preparingPhotos) modelExhausted.value = true
    }
  } finally {
    if (active()) {
      busy.value = false
      request = undefined
      if (expanded.value) void nextTick(() => editor.value?.focus({ preventScroll: true }))
    }
  }
}

async function report() {
  const user = auth.user
  const token = auth.token
  if (moving.value || !user?.roles.includes('REPORTER') || !token) return
  moving.value = true
  // 不等待模型生成或总结。保留已发送、正在发送及尚未发送的输入，再取消未完成的请求。
  const observations = [...transcript.value.map(({ description }) => description), description.value.trim()].filter(
    Boolean,
  )
  const conversation = observations.join('\n')
  const originals = allPhotos.value.map(({ file }) => file)
  // 只有服务端确认实际调用过创建草稿工具，才采纳智能体的结构化字段。
  // 保留最近一次真实草稿；后续尚未处理的消息独立交接，绝不拼入智能体正文。
  const latestCreated = [...transcript.value].reverse().find(({ result }) => result?.draft?.createdByAgent === true)
  const draft: AssistantDraft = latestCreated?.result ? { ...latestCreated.result.draft } : { createdByAgent: false }
  const prepared = prepareAssistantDescription(draft.description, observations, draft.createdByAgent === true)
  draft.description = prepared.description
  if (transcript.value.some((turn) => turn.result?.draft?.priority === 'HIGH')) draft.priority = 'HIGH'
  const interrupted = busy.value
  if (interrupted && transcript.value.length) {
    transcript.value[transcript.value.length - 1].localReply = '已停止等待，当前内容可在报修页核对。'
  }
  cancelActive()
  modelExhausted.value = true
  const current = generation
  const active = () => generation === current && auth.token === token && auth.user?.id === user.id
  try {
    const id = createAssistantReportDraft(
      user.id,
      token,
      draft,
      originals,
      Date.now(),
      conversation,
      prepared.truncated,
    )
    try {
      const failure = await router.push({ name: 'user-report', query: { handoff: id } })
      if (failure) throw new Error('页面切换失败')
      if (active()) {
        resetLocal()
        collapse()
      }
    } catch (e) {
      revokeFaqReportDraft()
      throw e
    }
  } catch {
    if (active()) issue.value = '暂时无法打开报修页面，请稍后重试。'
  } finally {
    moving.value = false
  }
}

function endChat() {
  restart()
  collapse()
}
function collapse() {
  expanded.value = false
  void nextTick(() => launcher.value?.focus({ preventScroll: true }))
}
function openAssistant() {
  expanded.value = true
  void nextTick(() => editor.value?.focus({ preventScroll: true }))
}
watch(
  () => route.query.assistant,
  (value) => {
    if (value !== 'open') return
    openAssistant()
    const query = { ...route.query }
    delete query.assistant
    void router.replace({ query })
  },
  { immediate: true },
)
watch(
  [expanded, busy, () => transcript.value.length, result, issue],
  () => {
    if (messages.value) messages.value.scrollTop = messages.value.scrollHeight
  },
  { flush: 'post' },
)
function onEnter(event: KeyboardEvent) {
  if (event.shiftKey || event.isComposing) return
  event.preventDefault()
  void sendMessage()
}
</script>

<template>
  <div class="assistant fixed z-sticky text-body text-ink" @keydown.esc.stop="collapse">
    <button
      v-if="!expanded"
      ref="launcher"
      type="button"
      class="block w-16 rounded-full transition-transform hover:scale-105 focus-visible:shadow-focus min-[821px]:w-24"
      aria-label="打开维修小助手"
      title="维修小助手"
      @click="openAssistant"
    >
      <img :src="pet" class="w-full" alt="" draggable="false" />
    </button>
    <section
      v-else
      role="dialog"
      aria-label="维修小助手"
      class="panel flex flex-col overflow-hidden rounded-dialog border border-line bg-surface shadow-modal"
    >
      <header class="flex shrink-0 items-center gap-2 border-b border-line px-3 py-3 sm:gap-3 sm:px-4">
        <img :src="pet" class="assistant-header-avatar size-12 shrink-0 rounded-group bg-primary-subtle p-1" alt="" />
        <div class="mr-auto min-w-0">
          <h2 class="whitespace-nowrap text-title font-semibold">维修小助手</h2>
          <p class="assistant-header-subtitle text-body-sm text-ink-caption">校园报修</p>
        </div>
        <button
          type="button"
          aria-label="重新开始"
          title="重新开始"
          class="grid size-9 shrink-0 place-items-center rounded-control text-ink-caption hover:bg-row-hover hover:text-link"
          :disabled="moving"
          @click="restart"
        >
          <Icon :icon="refresh" class="size-5" />
        </button>
        <button
          type="button"
          class="grid size-9 shrink-0 place-items-center rounded-control text-ink-caption hover:bg-row-hover hover:text-link"
          aria-label="收起维修小助手"
          title="收起并保留对话"
          @click="collapse"
        >
          <Icon :icon="minus" class="size-5" />
        </button>
        <button
          type="button"
          class="grid size-9 shrink-0 place-items-center rounded-control text-ink-caption hover:bg-row-hover hover:text-link"
          aria-label="结束并清空对话"
          title="结束并清空对话"
          :disabled="moving"
          @click="endChat"
        >
          <Icon :icon="close" class="size-5" />
        </button>
      </header>

      <div
        ref="messages"
        role="log"
        aria-label="聊天记录"
        class="min-h-0 flex-1 space-y-4 overflow-y-auto overscroll-contain break-words p-4 sm:p-5"
      >
        <p class="text-center text-caption text-ink-caption">{{ chatTime }}</p>
        <div class="flex items-start gap-2">
          <img :src="pet" class="mt-1 size-7 shrink-0 rounded-control bg-primary-subtle p-0.5" alt="" />
          <div class="assistant-reply-group min-w-0 max-w-[88%] space-y-2">
            <p
              class="assistant-reply-bubble w-fit rounded-group rounded-tl-sm bg-soft px-3 py-2.5 text-body text-ink-secondary"
            >
              {{ welcome }}
            </p>
            <el-button v-if="!transcript.length" type="primary" round :loading="moving" @click="report">
              提交工单 <Icon :icon="arrowRight" class="ml-1 size-4" aria-hidden="true" />
            </el-button>
          </div>
        </div>

        <div v-for="(turn, i) in transcript" :key="i" class="space-y-4">
          <div class="flex justify-end">
            <div
              data-assistant-user-message
              class="min-w-0 max-w-[88%] space-y-2 rounded-group rounded-tr-sm bg-primary px-3 py-2.5 text-primary-on"
            >
              <p v-if="turn.description" class="whitespace-pre-wrap break-words">{{ turn.description }}</p>
              <div v-for="photo in turn.photos" :key="photo.url" class="flex items-center gap-2">
                <img
                  :src="photo.url"
                  :alt="photo.file.name"
                  class="max-h-36 max-w-[75%] rounded-control object-contain"
                />
                <span class="min-w-0 break-words text-body-sm">现场照片</span>
              </div>
            </div>
          </div>
          <div
            v-if="turn.result || turn.localReply || (busy && i === transcript.length - 1)"
            class="flex items-start gap-2"
          >
            <img :src="pet" class="mt-1 size-7 shrink-0 rounded-control bg-primary-subtle p-0.5" alt="" />
            <div class="assistant-reply-group min-w-0 max-w-[88%] space-y-2">
              <div
                class="assistant-reply-bubble w-fit space-y-2 rounded-group rounded-tl-sm bg-soft px-3 py-2.5 text-body text-ink-secondary"
              >
                <p v-if="!turn.result && !turn.localReply" role="status" class="text-ink-caption">正在输入…</p>
                <p
                  v-else
                  class="whitespace-pre-wrap break-words"
                  :class="{ 'font-medium text-warning-fg': turn.result?.status === 'EMERGENCY' }"
                >
                  {{ replyText(turn) }}
                </p>
                <p v-if="faqReference(turn.result)" class="flex items-start gap-1 text-body-sm text-link">
                  <Icon :icon="bookOpen" class="mt-0.5 size-4 shrink-0" aria-hidden="true" />
                  <span>参考常见问题：{{ faqReference(turn.result)?.question }}</span>
                </p>
              </div>
              <el-button v-if="i === transcript.length - 1" type="primary" round :loading="moving" @click="report">
                提交工单 <Icon :icon="arrowRight" class="ml-1 size-4" aria-hidden="true" />
              </el-button>
            </div>
          </div>
        </div>
      </div>

      <form
        class="max-h-[46%] shrink-0 space-y-2 overflow-y-auto border-t border-line p-3 sm:p-4"
        @submit.prevent="sendMessage"
      >
        <div v-if="pendingPhotos.length" class="flex flex-wrap gap-2">
          <div
            v-for="(photo, index) in pendingPhotos"
            :key="photo.url"
            class="relative min-w-0 rounded-control border border-line p-1"
          >
            <img :src="photo.url" :alt="photo.file.name" class="size-16 rounded-control object-cover" />
            <button
              type="button"
              class="absolute right-0 top-0 grid size-6 place-items-center rounded-full border border-line bg-surface text-ink"
              :aria-label="'移除照片 ' + photo.file.name"
              :disabled="moving"
              @click="removePhoto(index)"
            >
              <Icon :icon="close" class="size-4" />
            </button>
          </div>
        </div>
        <input
          ref="photoInput"
          class="sr-only"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          multiple
          :disabled="moving"
          @change="choose"
        />
        <p v-if="issue" role="alert" class="break-words text-body-sm text-danger-fg">{{ issue }}</p>

        <div
          class="assistant-compose flex items-center gap-2 rounded-group border border-line bg-surface p-2 focus-within:border-primary"
        >
          <button
            type="button"
            aria-label="添加照片"
            title="添加照片"
            class="grid size-9 shrink-0 place-items-center rounded-control text-ink-caption hover:bg-row-hover hover:text-link disabled:opacity-50"
            :disabled="moving || allPhotos.length >= 3"
            @click="photoInput?.click()"
          >
            <Icon :icon="imageIcon" class="size-5" />
          </button>
          <textarea
            ref="editor"
            v-model="description"
            rows="1"
            class="min-w-0 flex-1 resize-none bg-transparent focus-visible:!outline-none [field-sizing:content] max-h-24"
            placeholder="输入消息…"
            aria-label="故障描述或补充信息"
            :disabled="moving"
            @keydown.enter="onEnter"
          />
          <button
            type="submit"
            class="grid size-9 shrink-0 place-items-center rounded-control bg-primary-subtle text-link hover:text-primary disabled:opacity-50"
            aria-label="发送消息"
            :disabled="!canSend"
          >
            <Icon :icon="send" class="size-5" />
          </button>
        </div>
        <p v-if="count > 500" role="alert" class="text-caption text-danger-fg">最多输入 500 字，当前 {{ count }} 字</p>
      </form>
    </section>
  </div>
</template>

<style scoped>
.assistant {
  right: var(--bx-space-6);
  bottom: var(--bx-space-6);
}

.panel {
  width: min(482px, calc(100vw - var(--bx-space-8)));
  height: min(720px, calc(100dvh - var(--bx-space-8)));
}

@media (width <= 820px) {
  .assistant {
    right: 0;
    bottom: 0;
    pointer-events: none;
    z-index: var(--bx-z-modal);
  }

  .assistant > button {
    display: none;
  }
  .panel > header,
  .panel > form {
    background: var(--bx-color-surface);
  }
  .panel > [role='log'] {
    background: var(--bx-color-row-hover);
  }
  .assistant-reply-bubble {
    background: var(--bx-color-surface);
    color: var(--bx-text-primary);
  }
  .panel > form {
    padding-bottom: var(--bx-space-4);
  }
  .panel > header button,
  .panel > form button {
    min-width: var(--bx-size-touch);
    min-height: var(--bx-size-touch);
  }
  .panel {
    height: 100dvh;
    width: 100vw;
    border: none;
    border-radius: 0;
    pointer-events: auto;
    background: var(--bx-color-surface);
  }
}
</style>
