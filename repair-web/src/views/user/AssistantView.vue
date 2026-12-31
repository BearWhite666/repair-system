<script setup lang="ts">
import { computed, onBeforeUnmount, onDeactivated, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import cameraPlus from '@iconify-icons/ph/camera-plus'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { useAuthStore } from '@/stores/auth'
import { assistantApi, type AssistantResult } from '@/api/assistant'
import type { ApiError } from '@/api/http'
import { createAssistantReportDraft, revokeFaqReportDraft } from '@/utils/faqReportDraft'
import { encodeAssistantPhoto, validateAssistantPhoto } from '@/utils/assistantImage'

const router = useRouter()
const auth = useAuthStore()
const description = ref('')
const photos = ref<{ file: File; url: string }[]>([])
const transcript = ref<{ description: string; result?: AssistantResult }[]>([])
const result = ref<AssistantResult>()
const sessionId = ref<string>()
const photoInput = ref<HTMLInputElement>()
const busy = ref(false)
const moving = ref(false)
const stopped = ref(false)
const issue = ref('')
const trace = ref('')
let request: AbortController | undefined
let generation = 0
const count = computed(() => Array.from(description.value.trim()).length)
const canDiagnose = computed(
  () =>
    !busy.value &&
    !moving.value &&
    !stopped.value &&
    count.value <= 500 &&
    (count.value > 0 || photos.value.length > 0),
)
const sourceNames = { AI: 'AI 诊断', FAQ: '已核验知识库', OFFLINE: '离线引导' } as const

function resetLocal() {
  generation++
  request?.abort()
  request = undefined
  sessionId.value = undefined
  description.value = ''
  transcript.value = []
  result.value = undefined
  issue.value = ''
  trace.value = ''
  stopped.value = false
  busy.value = false
  for (const image of photos.value) URL.revokeObjectURL(image.url)
  photos.value = []
}

function stop() {
  const id = sessionId.value
  generation++
  request?.abort()
  sessionId.value = undefined
  busy.value = false
  stopped.value = true
  if (id) void assistantApi.cancel(id).catch(() => undefined)
}

function restart() {
  stop()
  resetLocal()
}

watch(
  () => [auth.token, auth.user?.id],
  () => resetLocal(),
  { flush: 'sync' },
)
// A cached/deactivated route is still an ended diagnostic session. The handoff owns its own original File array.
function leave() {
  stop()
  resetLocal()
}
onBeforeUnmount(leave)
onDeactivated(leave)

function choose(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  for (const file of Array.from(input.files ?? [])) {
    if (photos.value.length >= 3) {
      issue.value = '最多选择 3 张照片'
      break
    }
    const error = validateAssistantPhoto(file)
    if (error) {
      issue.value = error
      continue
    }
    photos.value.push({ file, url: URL.createObjectURL(file) })
  }
  input.value = ''
}

function removePhoto(index: number) {
  const [photo] = photos.value.splice(index, 1)
  if (photo) URL.revokeObjectURL(photo.url)
}

async function diagnose() {
  if (!canDiagnose.value) return
  const user = auth.user
  const token = auth.token
  if (!user?.roles.includes('REPORTER') || !token) return
  const current = ++generation
  const active = () => generation === current && auth.token === token && auth.user?.id === user.id
  const controller = new AbortController()
  request = controller
  const text = description.value.trim() || '请根据现场故障照片协助判断。'
  busy.value = true
  issue.value = ''
  trace.value = ''
  try {
    const images = await Promise.all(photos.value.map(({ file }) => encodeAssistantPhoto(file)))
    if (!active()) return
    const reply = await assistantApi.turn({ sessionId: sessionId.value, description: text, images }, controller.signal)
    if (!active()) return
    sessionId.value = reply.sessionId
    transcript.value.push({ description: text, result: reply })
    result.value = reply
    description.value = ''
    stopped.value = reply.status !== 'ASK_USER'
  } catch (e) {
    if (active() && !controller.signal.aborted) {
      const error = e as ApiError
      issue.value = error.message || '诊断暂不可用，可以直接报修。'
      trace.value = error.traceId ?? ''
    }
  } finally {
    if (active()) {
      busy.value = false
      request = undefined
    }
  }
}

async function report() {
  const user = auth.user
  const token = auth.token
  if (busy.value || moving.value || !user?.roles.includes('REPORTER') || !token) return
  moving.value = true
  const current = ++generation
  const active = () => generation === current && auth.token === token && auth.user?.id === user.id
  try {
    const fallback = [...transcript.value.map(({ description }) => description), description.value.trim()]
      .filter(Boolean)
      .join('\n')
    // An explicit transfer during follow-up can ask the backend to end the session and summarize the existing input.
    // No redundant photograph upload: the session already inspected the previously selected photographs.
    if (sessionId.value && result.value?.status === 'ASK_USER' && !stopped.value) {
      request = new AbortController()
      try {
        const reply = await assistantApi.turn(
          {
            sessionId: sessionId.value,
            description: description.value.trim() || '转报修',
            images: [],
            requestReport: true,
          },
          request.signal,
        )
        if (!active()) return
        result.value = reply
        sessionId.value = reply.sessionId
      } catch {
        if (!active()) return
        // Even a failed diagnostic service must not block opening the ordinary report form.
      } finally {
        request = undefined
      }
    }
    if (!active()) return
    const draft = { ...result.value?.draft, description: result.value?.draft?.description || fallback }
    const id = createAssistantReportDraft(
      user.id,
      token,
      draft,
      photos.value.map(({ file }) => file),
    )
    try {
      const failure = await router.push({ name: 'user-report', query: { handoff: id } })
      if (failure) {
        revokeFaqReportDraft()
        throw new Error('页面切换失败')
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
</script>

<template>
  <main class="mx-auto grid w-[92%] max-w-[1080px] gap-5 py-6">
    <header class="flex flex-wrap items-center justify-between gap-3">
      <div class="grid gap-1">
        <h1 class="text-display font-semibold">AI 故障诊断助手</h1>
        <p class="text-body text-ink-secondary">描述故障或上传现场照片，获取排查建议，也可以整理为报修草稿。</p>
      </div>
      <el-button v-if="transcript.length || stopped" round :disabled="busy || moving" @click="restart"
        >重新开始</el-button
      >
    </header>
    <div class="grid items-start gap-5 lg:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]">
      <section
        class="grid min-w-0 gap-4 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6"
        aria-label="诊断会话"
      >
        <h2 class="text-title-sm font-semibold">故障诊断</h2>
        <div v-if="!transcript.length" class="grid min-h-36 place-items-center rounded-control bg-surface-sunken p-4">
          <AdminEmptyState icon="ph:chat-circle-dots" title="描述故障，开始诊断" />
        </div>
        <ol v-else class="grid gap-4" aria-label="诊断记录" aria-live="polite">
          <li v-for="(turn, index) in transcript" :key="index" class="grid gap-2">
            <p class="ml-auto max-w-full whitespace-pre-wrap break-words rounded-xl bg-primary-subtle p-3 text-body">
              {{ turn.description }}
            </p>
            <div v-if="turn.result" class="grid gap-2 rounded-xl bg-surface-sunken p-3 text-body">
              <p class="font-semibold">{{ sourceNames[turn.result.source] }}</p>
              <p v-if="turn.result.question">{{ turn.result.question }}</p>
              <p v-if="turn.result.notice" class="whitespace-pre-wrap break-words text-ink-secondary">
                {{ turn.result.notice }}
              </p>
            </div>
          </li>
        </ol>
        <form class="grid gap-3 border-t border-line pt-4" @submit.prevent="diagnose">
          <el-input
            v-model="description"
            type="textarea"
            :rows="3"
            :disabled="busy || moving || stopped"
            :placeholder="result?.question || '例如：灯无法点亮、空调漏水、网络连接异常'"
            aria-label="故障描述或补充信息"
          />
          <p class="text-right text-body-sm text-ink-caption">{{ count }} / 500</p>
          <div v-if="photos.length" class="grid grid-cols-3 gap-2">
            <div
              v-for="(photo, index) in photos"
              :key="photo.url"
              class="grid min-w-0 gap-1 rounded-control border border-line p-2"
            >
              <img :src="photo.url" :alt="photo.file.name" class="aspect-square w-full rounded-control object-cover" />
              <span class="truncate text-body-sm">{{ photo.file.name }}</span>
              <el-button size="small" round :disabled="busy || moving" @click="removePhoto(index)">移除</el-button>
            </div>
          </div>
          <input
            ref="photoInput"
            class="sr-only"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            multiple
            :disabled="busy || moving || stopped"
            @change="choose"
          />
          <p class="text-body-sm text-ink-secondary">
            诊断使用 DeepSeek，可能发送脱敏描述和压缩照片，请勿提交个人敏感信息。
          </p>
          <p v-if="issue" role="alert" class="break-words text-body-sm text-danger-fg">
            {{ issue }}<span v-if="trace">（追踪号 {{ trace }}）</span>
          </p>
          <div class="flex flex-wrap items-center gap-2">
            <el-button round :disabled="busy || moving || stopped || photos.length >= 3" @click="photoInput?.click()"
              ><Icon :icon="cameraPlus" class="mr-1 size-5" />添加照片</el-button
            >
            <el-button v-if="busy || (sessionId && !stopped)" round :disabled="moving" @click="stop"
              >停止诊断</el-button
            >
            <p v-if="stopped && !result" role="status" class="text-body-sm text-ink-secondary">
              诊断已结束，可直接报修或重新开始。
            </p>
            <el-button type="primary" round native-type="submit" :loading="busy" :disabled="!canDiagnose">{{
              transcript.length ? '继续诊断' : '开始诊断'
            }}</el-button>
          </div>
        </form>
      </section>
      <section
        class="grid min-w-0 gap-4 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6"
        aria-label="诊断建议"
      >
        <h2 class="text-title-sm font-semibold">诊断建议</h2>
        <template v-if="result">
          <div
            v-if="result.status === 'EMERGENCY'"
            role="alert"
            class="grid gap-2 rounded-control bg-warning-bg p-3 text-warning-fg"
          >
            <p class="font-semibold">存在安全风险，请停止自行处理</p>
            <p>请同时联系校园安全值班渠道。诊断不能确认现场安全。</p>
          </div>
          <div
            v-if="result.causes.length && result.status !== 'EMERGENCY'"
            class="grid gap-2 border-b border-line pb-4"
          >
            <h3 class="font-semibold">可能原因</h3>
            <ul class="grid list-disc gap-1 pl-5 text-body">
              <li v-for="cause in result.causes" :key="cause">{{ cause }}</li>
            </ul>
          </div>
          <div v-if="result.steps.length && result.status !== 'EMERGENCY'" class="grid gap-2">
            <h3 class="font-semibold">已核验的安全观察步骤</h3>
            <ol class="grid list-decimal gap-3 pl-5 text-body">
              <li v-for="step in result.steps" :key="step.actionId">
                <p class="font-medium">{{ step.title }}</p>
                <p class="mt-1 text-ink-secondary">{{ step.instruction }}</p>
              </li>
            </ol>
          </div>
          <p v-if="result.traceId" class="break-all text-caption text-ink-caption">追踪号：{{ result.traceId }}</p>
        </template>
        <AdminEmptyState v-else icon="ph:clipboard-text" title="诊断后显示建议" />
        <div class="grid gap-2 border-t border-line pt-4">
          <el-button type="primary" round :disabled="busy || moving" @click="report">{{
            result ? '生成报修草稿' : '直接报修'
          }}</el-button>
          <p class="text-body-sm text-ink-secondary">进入报修页面后，你可以核对和修改信息，最后由你确认提交。</p>
        </div>
      </section>
    </div>
  </main>
</template>
