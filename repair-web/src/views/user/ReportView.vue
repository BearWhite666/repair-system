<script setup lang="ts">
import '@/styles/mobile-portal-refinement.css'
import { simulation, registerEmergency, type Registration } from '@/api/emergencies'
import { getEmergencyCapability } from '@/api/productionEmergencies'

import { computed, nextTick, onActivated, onBeforeUnmount, onDeactivated, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import cameraPlus from '@iconify-icons/ph/camera-plus'
import wand from '@iconify-icons/ph/magic-wand'
import layers from '@iconify-icons/ph/stack'
import buildings from '@iconify-icons/ph/buildings'
import positionPin from '@iconify-icons/ph/map-pin'
import editTitle from '@iconify-icons/ph/pencil-line'
import closeMedia from '@iconify-icons/ph/x'
import addMedia from '@iconify-icons/ph/plus'
import videoMedia from '@iconify-icons/ph/play-circle'
import { Icon } from '@iconify/vue'
import { ElMessageBox, type FormInstance, type UploadFile } from 'element-plus'

import * as api from '@/api/report'
import type { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { acceptFaqReportConflicts, consumeFaqReportDraft, planFaqReportDraft } from '@/utils/faqReportDraft'

onBeforeRouteLeave(() => !sending.value)
const initial = (): api.Fields => ({
  description: '',
  categoryId: '',
  buildingCode: '',
  room: '',
  title: '',
  priority: 'NORMAL',
})
const registered = ref<Registration>()
const fields = reactive(initial())
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const levels = Object.keys(api.priorities) as api.Priority[]
let gesture: { id: number; x: number } | undefined
function startSlide(event: PointerEvent) {
  if (event.isPrimary && event.button === 0 && !sending.value) {
    gesture = { id: event.pointerId, x: event.clientX }
  }
}
function slide(event: PointerEvent) {
  if (gesture?.id !== event.pointerId || sending.value || !event.buttons) return
  const track = event.currentTarget as HTMLElement
  if (!track.hasPointerCapture(event.pointerId)) {
    if (Math.abs(event.clientX - gesture.x) < 4) return
    track.setPointerCapture(event.pointerId)
  }
  const { left, width } = track.getBoundingClientRect()
  const index = Math.floor(((event.clientX - left) / width) * levels.length)
  fields.priority = levels[Math.max(0, Math.min(index, levels.length - 1))]
}
function endSlide(event: PointerEvent) {
  if (gesture?.id === event.pointerId) gesture = undefined
}
const form = ref<FormInstance>()
const choices = ref<api.Options>()
const loading = ref(false)
const optionError = ref('')
const error = ref('')
const suggestion = ref<api.Suggestion>()
const hint = ref('')
const thinking = ref(false)
const accepted = ref(false)
const sending = ref(false)
const receipt = ref<api.Receipt>()
const dialog = ref(false)
const fileError = ref('')
type Attachment = { file: File; url: string; id?: string; busy: boolean; problem: string; deferred?: boolean }
const files = ref<Attachment[]>([])
const preview = ref<Attachment>()
const selected = computed(() => choices.value?.buildings.find((b) => b.code === fields.buildingCode))
const chosenCategory = computed(() => choices.value?.categories.find((c) => c.id === fields.categoryId)?.name)
const address = computed(() => [selected.value?.name, fields.room.trim()].filter(Boolean).join(' · '))
const categoryName = computed(() => choices.value?.categories.find((c) => c.id === suggestion.value?.categoryId)?.name)
const summary = computed(() => {
  const s = suggestion.value
  return s
    ? [categoryName.value, s.building, s.room, s.priority && api.priorities[s.priority], s.title]
        .filter(Boolean)
        .join(' · ')
    : ''
})
let version = 0
let previous = ''
let key = ''
const count = (s: string) => Array.from(s).length
watch(
  () => fields.description,
  () => {
    version++
    thinking.value = false
    hint.value = ''
    suggestion.value = undefined
    accepted.value = false
  },
)
let loadingOptions: Promise<void> | undefined
function load() {
  loadingOptions ??= fetchOptions().finally(() => {
    loadingOptions = undefined
  })
  return loadingOptions
}

async function fetchOptions() {
  loading.value = true
  optionError.value = ''
  try {
    choices.value = await api.options()
    if (!choices.value.categories.length || !choices.value.buildings.length)
      optionError.value = '暂无可选分类或楼栋，请联系管理员维护目录。'
  } catch (e) {
    choices.value = undefined
    optionError.value =
      (e as Error).message === 'INTERNAL_ERROR' ? '暂时无法加载分类和楼栋，请稍后重试。' : (e as Error).message
  } finally {
    loading.value = false
  }
}
void load()

const assistantApplied = ref(false)
const assistantCreated = ref(false)
const offeredPriority = ref<{ baseline: api.Priority; value: api.Priority }>()
const faqNotice = ref('')
const faqFeedbackFailed = ref(false)
const faqConflict = ref<{ baseline: api.Fields; proposed: Partial<api.Fields> }>()
let faqSequence = 0
let handling = ''

function clearFaqContext() {
  faqSequence++
  assistantApplied.value = false
  assistantCreated.value = false
  offeredPriority.value = undefined
  faqNotice.value = ''
  faqConflict.value = undefined
  faqFeedbackFailed.value = false
}

async function applyFaqDraft() {
  const nonce = route.query.handoff
  if (route.name !== 'user-report' || typeof nonce !== 'string' || !nonce || handling === nonce) return
  handling = nonce
  clearFaqContext()
  const activation = faqSequence
  const user = auth.user
  const session = auth.token
  const context = user?.roles.includes('REPORTER') ? consumeFaqReportDraft(nonce, user.id, session) : undefined
  const query = { ...route.query }
  delete query.handoff
  void router.replace({ query }).finally(() => {
    if (handling === nonce) handling = ''
  })
  if (!context) {
    faqNotice.value = '报修草稿建议已过期，可手动填写；原有内容不会改变。'
    return
  }
  const stillActive = () => faqSequence === activation && route.name === 'user-report' && auth.token === session
  assistantApplied.value = context.source === 'assistant'
  assistantCreated.value = assistantApplied.value && context.createdByAgent === true
  if (context.feedback)
    void context.feedback.then((ok) => {
      if (stillActive()) faqFeedbackFailed.value = !ok
    })
  await load()
  if (!stillActive()) return
  const pristine =
    fields.priority === 'NORMAL' &&
    !fields.description &&
    !fields.title &&
    !fields.categoryId &&
    !fields.buildingCode &&
    !fields.room &&
    !files.value.length
  const plan = planFaqReportDraft(context.suggestion, fields, choices.value)
  if (assistantApplied.value) {
    if (context.priority && fields.priority !== context.priority) {
      if (pristine) fields.priority = context.priority
      else offeredPriority.value = { baseline: fields.priority, value: context.priority }
    }
    // Only add originals that fit; never replace existing attachments or upload on handoff.
    for (const photo of context.photos ?? []) {
      const valid =
        choices.value &&
        files.value.length < choices.value.maxFiles &&
        !api.validateAttachment(photo, choices.value.maxBytes)
      if (!valid) {
        faqNotice.value = '部分诊断照片无法带入，请手动核对附件。'
        continue
      }
      if (
        files.value.some(
          ({ file }) =>
            file === photo ||
            (file.name === photo.name && file.size === photo.size && file.lastModified === photo.lastModified),
        )
      )
        continue
      files.value.push({ file: photo, url: URL.createObjectURL(photo), busy: false, problem: '', deferred: true })
    }
  }
  if (plan.skipped.length)
    faqNotice.value = [faqNotice.value, '部分分类或位置当前无法验证，未预填这些字段，请手动核对。']
      .filter(Boolean)
      .join(' ')
  if (assistantApplied.value) {
    const provenance = assistantCreated.value
      ? ''
      : context.conversation
        ? '智能体尚未生成草稿，已将报修人原话作为备用描述带入，请手动补全报修信息。'
        : '智能体尚未生成草稿，请手动填写报修信息。'
    const lengthNotice = !context.descriptionTruncated
      ? ''
      : assistantCreated.value
        ? '智能体正文超出 1000 字上限，已截取，请核对。'
        : '备用描述最多 1000 字，已优先保留最近补充。'
    faqNotice.value = [faqNotice.value, provenance, lengthNotice].filter(Boolean).join(' ')
  }
  if (Object.keys(plan.fields).length > 0) {
    Object.assign(fields, plan.fields)
    suggestion.value = undefined
    accepted.value = false
    form.value?.clearValidate()
  }
  if (Object.keys(plan.conflicts).length > 0) faqConflict.value = { baseline: { ...fields }, proposed: plan.conflicts }
}

function dismissFaqDraft() {
  faqConflict.value = undefined
  offeredPriority.value = undefined
}

function acceptFaqDraft() {
  const conflict = faqConflict.value
  if (!conflict && !offeredPriority.value) return
  if (conflict) Object.assign(fields, acceptFaqReportConflicts(fields, conflict.baseline, conflict.proposed))
  const priority = offeredPriority.value
  if (priority && fields.priority === priority.baseline) fields.priority = priority.value
  offeredPriority.value = undefined
  suggestion.value = undefined
  accepted.value = false
  form.value?.clearValidate()
  faqConflict.value = undefined
}

watch(
  () => auth.token,
  () => {
    if (assistantApplied.value) {
      Object.assign(fields, initial())
      previous = ''
      suggestion.value = undefined
      accepted.value = false
    }
    clearFaqContext()
    // ReportView is cached by the layout: do not keep any original diagnosis photos after account change.
    if (preview.value?.deferred) preview.value = undefined
    for (const item of files.value.filter((item) => item.deferred)) URL.revokeObjectURL(item.url)
    files.value = files.value.filter((item) => !item.deferred)
  },
  { flush: 'sync' },
)
onActivated(() => void applyFaqDraft())
onDeactivated(() => {
  faqSequence++
})
watch(
  () => route.query.handoff,
  () => void applyFaqDraft(),
  { immediate: true },
)

async function prefill() {
  if (!(await form.value?.validateField('description').catch(() => false))) return
  const current = ++version
  thinking.value = true
  accepted.value = false
  suggestion.value = undefined
  hint.value = ''
  try {
    const result = await api.suggest(fields.description)
    if (current !== version) return
    suggestion.value = result.data
    if (result.data.degraded) hint.value = '智能服务暂不可用，仍可手动填写。追踪号 ' + result.traceId
  } catch (e) {
    if (current === version) hint.value = (e as Error).message + '，可继续手动填写。'
  } finally {
    if (current === version) thinking.value = false
  }
}
async function applySuggestion() {
  const s = suggestion.value
  if (!s) return
  const buildings = choices.value?.buildings.filter((b) => b.name === s.building)
  const changes = {
    categoryId: s.categoryId,
    buildingCode: buildings?.length === 1 ? buildings[0].code : undefined,
    room: s.room,
    title: s.title,
    priority: s.priority === 'HIGH' ? undefined : s.priority,
  }
  if (
    Object.entries(changes).some(([k, v]) => v && fields[k as keyof api.Fields] && fields[k as keyof api.Fields] !== v)
  ) {
    try {
      await ElMessageBox.confirm('建议将替换已填写的对应内容，其他字段保持不变。', '采纳建议', {
        confirmButtonText: '替换',
        cancelButtonText: '取消',
      })
    } catch {
      return
    }
  }
  if (s !== suggestion.value) return
  Object.assign(fields, Object.fromEntries(Object.entries(changes).filter(([, v]) => v)))
  accepted.value = true
  form.value?.clearValidate()
}
async function sendFile(item: Attachment) {
  item.busy = true
  item.problem = ''
  try {
    item.id = await api.upload(item.file)
  } catch (e) {
    item.problem = (e as Error).message
  } finally {
    item.busy = false
  }
}
function choose(item: UploadFile) {
  if (!item.raw || !choices.value) return
  fileError.value =
    files.value.length >= choices.value.maxFiles
      ? '最多上传 3 个附件'
      : api.validateAttachment(item.raw, choices.value.maxBytes)
  if (fileError.value) return
  files.value.push({ file: item.raw, url: URL.createObjectURL(item.raw), busy: true, problem: '' })
  void sendFile(files.value[files.value.length - 1])
}
async function remove(item: Attachment) {
  item.busy = true
  try {
    if (item.id) await api.discard(item.id)
    URL.revokeObjectURL(item.url)
    files.value = files.value.filter((f) => f !== item)
    fileError.value = ''
  } catch (e) {
    fileError.value = (e as Error).message
  } finally {
    item.busy = false
  }
}
function release() {
  files.value.forEach((f) => URL.revokeObjectURL(f.url))
  files.value = []
}
onBeforeUnmount(release)
function keepVisible(e: FocusEvent) {
  const field = e.target as HTMLElement
  if (window.innerWidth < 768 && field.matches('input,textarea,button')) {
    requestAnimationFrame(() => {
      if (field.getBoundingClientRect().bottom > window.innerHeight - 90) field.scrollIntoView({ block: 'center' })
    })
  }
}
async function submit() {
  if (sending.value || receipt.value || (!selected.value && optionError.value)) return
  error.value = ''
  if (!(await form.value?.validate().catch(() => false)) || !selected.value) {
    await nextTick()
    document.querySelector<HTMLElement>('.is-error textarea,.is-error input')?.focus()
    return
  }
  if (sending.value || receipt.value || files.value.some((f) => (!f.id && !f.deferred) || f.busy)) return
  sending.value = true
  const priority = fields.priority
  const session = auth.token
  try {
    // In particular, a HIGH diagnosis photo must not be sent until the second confirmation succeeds.
    if (priority === 'HIGH') {
      if (!simulation && !(await getEmergencyCapability())?.canReport) {
        error.value = '紧急登记服务暂不可用，请立即联系校园安全值班渠道；本次未提交。'
        return
      }
      const ok = await ElMessageBox.confirm(
        simulation
          ? '仅作模拟演练。登记后会先核查现场情况，不保证优先派单，也不会通知真实值班人员。'
          : '登记后由人工核查，确认险情才进入优先队列。站内通知不能保证离线送达，请同时通过校园安全值班渠道求助。',
        '确认提交紧急报修？',
        { confirmButtonText: '确认登记', cancelButtonText: '取消' },
      ).then(
        () => true,
        () => false,
      )
      if (!ok) return
    }
    if (auth.token !== session || !selected.value) return
    for (const item of files.value.filter((f) => f.deferred && !f.id)) {
      await sendFile(item)
      if (auth.token !== session) return
      if (!item.id) {
        error.value = '诊断照片上传失败，请重试提交或移除该照片。'
        return
      }
    }
    const payload = {
      ...fields,
      building: selected.value.name,
      source: suggestion.value?.source ?? 'NONE',
      accepted: accepted.value,
      fileIds: files.value.map((f) => f.id!),
    }
    const fingerprint = JSON.stringify(payload)
    if (previous !== fingerprint) {
      key = Array.from(crypto.getRandomValues(new Uint32Array(4))).join('-')
      previous = fingerprint
    }
    if (priority === 'HIGH') {
      registered.value = await registerEmergency(key, { form: payload })
      release()
      previous = ''
      Object.assign(fields, initial())
      clearFaqContext()
      suggestion.value = undefined
      accepted.value = false
      form.value?.clearValidate()
      return
    }
    receipt.value = await api.submit(payload, key)
    dialog.value = true
  } catch (e) {
    const failure = e as ApiError
    error.value =
      priority === 'HIGH' && !simulation && failure.code === undefined
        ? '暂无法确认紧急登记结果。已保留原请求，请原内容重试并立即联系校园安全值班渠道。'
        : failure.message
    if (['CATEGORY_DISABLED', 'CATEGORY_NOT_FOUND', 'BUILDING_INVALID'].includes(failure.reason ?? '')) {
      if (failure.reason === 'BUILDING_INVALID') fields.buildingCode = ''
      else fields.categoryId = ''
      await load()
      await form.value?.validate().catch(() => false)
    }
  } finally {
    sending.value = false
  }
}
function resetSubmitted() {
  if (!receipt.value) return
  preview.value = undefined
  release()
  previous = ''
  form.value?.resetFields()
  clearFaqContext()
  receipt.value = undefined
  fileError.value = ''
  dialog.value = false
}
// KeepAlive 只保留未提交的草稿。查看工单或浏览器返回时也要清理已提交的回执。
onDeactivated(resetSubmitted)
function finishReceipt() {
  if (!receipt.value) return
  resetSubmitted()
  window.scrollTo(0, 0)
}
</script>

<template>
  <div class="mobile-report-view bg-page text-ink">
    <main class="mx-auto w-[92%] max-w-[1080px] py-6">
      <p v-if="$route.query.denied" role="alert" class="mb-3 text-danger-fg">
        {{
          $route.query.denied === 'admin'
            ? '无权访问管理后台，已返回当前工作区。'
            : '无权访问该工作区，已返回当前工作区。'
        }}
      </p>
      <div class="mobile-report-heading">
        <RouterLink to="/user/home" aria-label="返回首页" class="mobile-report-back hidden"
          ><Icon icon="ph:arrow-left"
        /></RouterLink>
        <h1 class="mb-5 text-display font-semibold">提交报修</h1>
      </div>
      <section
        v-if="faqNotice || faqConflict || offeredPriority || faqFeedbackFailed"
        class="mb-4 grid gap-2 rounded-control border border-line bg-surface p-3"
        :aria-label="assistantApplied ? (assistantCreated ? '智能体草稿' : '报修人原话') : '帮助中心建议'"
      >
        <p v-if="faqNotice" class="text-body-sm text-ink-secondary" role="status">{{ faqNotice }}</p>
        <p v-if="faqFeedbackFailed" class="text-body-sm text-ink-secondary" role="status">
          帮助反馈未保存，不影响填写或提交工单。
        </p>
        <div v-if="faqConflict || offeredPriority" class="grid gap-2 text-body-sm">
          <p>建议与部分已填写内容不同，默认保留你填的内容。</p>
          <div class="flex flex-wrap gap-2">
            <el-button round @click="dismissFaqDraft">保留我填写的内容</el-button>
            <el-button round @click="acceptFaqDraft">{{
              assistantApplied ? (assistantCreated ? '使用智能体草稿' : '使用原话草稿') : '使用帮助中心建议'
            }}</el-button>
          </div>
        </div>
      </section>
      <div v-if="simulation" class="mb-4 rounded-control bg-primary-subtle p-3 text-body-sm">
        模拟演练 · 不会发出真实求助。电路故障模拟告警，照明故障进入审核，漏水和门窗故障模拟无法判断。
      </div>
      <el-dialog
        v-if="registered"
        :model-value="true"
        title="紧急情况已登记"
        width="min(430px,92vw)"
        @close="registered = undefined"
      >
        <p>
          {{ simulation ? '模拟事件' : '险情事件' }} #{{ registered.id }} 已登记，尚未确认接管。{{
            simulation
              ? '请勿将此页面用于真实求助。'
              : '目前进入人工核查；站内提醒不保证离线送达，请同时通过校园安全值班渠道求助。'
          }}
        </p>
        <template #footer
          ><el-button @click="registered = undefined">继续报修</el-button>
          <RouterLink class="ml-3 text-link" :to="'/user/orders/' + registered.ticketId" @click="registered = undefined"
            >查看工单</RouterLink
          ></template
        >
      </el-dialog>
      <el-form
        ref="form"
        :model="fields"
        :disabled="sending"
        label-position="top"
        size="large"
        scroll-to-error
        class="report-form grid items-start gap-5 lg:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]"
        hide-required-asterisk
        @submit.prevent="submit"
        @focusin="keepVisible"
      >
        <div class="grid min-w-0 gap-5">
          <section
            class="mobile-report-description min-w-0 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6"
          >
            <h2 class="mb-4 text-title-sm font-semibold">故障描述</h2>
            <el-form-item
              prop="description"
              :rules="[
                { required: true, whitespace: true, message: '请填写故障描述' },
                { validator: () => count(fields.description.trim()) <= 1000, message: '描述最多 1000 字' },
              ]"
            >
              <el-input
                v-model="fields.description"
                aria-label="故障描述"
                type="textarea"
                :rows="4"
                placeholder="例如：图书馆三楼西侧的灯管一直闪烁"
              />
            </el-form-item>
            <div class="mobile-prefill-row flex items-center justify-between gap-2">
              <el-button
                link
                type="primary"
                :loading="thinking"
                :disabled="!fields.description.trim() || !choices"
                @click="prefill"
                ><Icon :icon="wand" v-if="!thinking" class="mr-2 h-5 w-5" />智能预填</el-button
              >
              <span class="text-body-sm text-ink-caption">{{ count(fields.description.trim()) }} / 1000</span>
            </div>
            <el-alert v-if="hint" type="info" class="mt-3 break-all" :closable="false" :title="hint" />
            <div v-if="summary" class="mt-3 rounded-md bg-primary-subtle p-3 text-body">
              <p class="break-words">{{ suggestion?.source === 'AI' ? '智能建议' : '规则建议' }} · {{ summary }}</p>
              <p v-if="accepted" role="status" class="mt-2 font-medium text-ink">已采纳</p>
              <el-button v-else link type="primary" @click="applySuggestion">采纳建议</el-button>
            </div>
          </section>
          <section class="mobile-report-info min-w-0 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6">
            <h2 class="mb-4 text-title-sm font-semibold">报修信息</h2>
            <div class="mobile-report-fields">
              <div v-if="optionError" role="alert" class="mb-3 text-danger-fg">
                {{ optionError }} <el-button link type="primary" @click="load">重试</el-button>
              </div>
              <el-form-item label="故障分类" prop="categoryId" :rules="[{ required: true, message: '请选择故障分类' }]">
                <template #label><Icon :icon="layers" aria-hidden="true" class="portal-field-icon" />故障分类</template>
                <el-select v-model="fields.categoryId" :loading="loading" placeholder="请选择故障分类">
                  <el-option v-for="c in choices?.categories" :key="c.id" :label="c.name" :value="c.id" /> </el-select
              ></el-form-item>
              <div class="grid gap-x-4 sm:grid-cols-2">
                <el-form-item label="楼栋" prop="buildingCode" :rules="[{ required: true, message: '请选择楼栋' }]">
                  <template #label
                    ><Icon :icon="buildings" aria-hidden="true" class="portal-field-icon" />楼栋</template
                  >
                  <el-select v-model="fields.buildingCode" filterable placeholder="搜索或选择楼栋">
                    <template #label="{ label }">
                      <span class="portal-wide-label">{{ label }}</span><span class="portal-compact-label">{{
                        selected?.name ?? label
                      }}</span>
                    </template>
                    <el-option
                      v-for="b in choices?.buildings"
                      :key="b.code"
                      :label="[b.campus, b.zone, b.name].filter(Boolean).join(' / ')"
                      :value="b.code"
                    /> </el-select
                ></el-form-item>
                <el-form-item
                  label="房间或具体位置"
                  prop="room"
                  :rules="[{ required: true, whitespace: true, message: '请填写具体位置' }]"
                >
                  <template #label
                    ><Icon :icon="positionPin" aria-hidden="true" class="portal-field-icon" /><span
                      class="portal-wide-label"
                      >房间或具体位置</span
                    ><span class="portal-compact-label">具体位置</span></template
                  >
                  <el-input v-model="fields.room" maxlength="255" placeholder="例如：301 室、三楼西侧" />
                </el-form-item>
              </div>
              <el-form-item
                label="标题（选填）"
                prop="title"
                :rules="[{ validator: () => count(fields.title) <= 100, message: '标题最多 100 字' }]"
                ><template #label
                  ><Icon :icon="editTitle" aria-hidden="true" class="portal-field-icon" /><span>标题</span
                  ><span class="portal-wide-label">（选填）</span></template
                >
                <el-input v-model="fields.title" placeholder="简要概括故障"
              /></el-form-item>
            </div>
            <el-form-item class="priority" label="优先级" prop="priority">
              <el-radio-group
                v-model="fields.priority"
                :data-level="fields.priority"
                @pointerdown="startSlide"
                @pointermove="slide"
                @pointerup="endSlide"
                @pointercancel="endSlide"
                ><el-radio-button v-for="(label, value) in api.priorities" :key="value" :value="value">{{
                  label
                }}</el-radio-button></el-radio-group
              >
            </el-form-item>
          </section>
        </div>
        <aside class="grid min-w-0 gap-5">
          <section
            class="mobile-report-attachments min-w-0 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6"
            :data-has-files="files.length > 0"
            :data-full="files.length >= 3"
          >
            <div class="mb-4 flex items-center justify-between">
              <h2 class="text-title-sm font-semibold">现场照片或视频</h2>
              <span class="portal-wide-label text-body-sm text-ink-caption">{{ files.length }} / 3</span>
              <details class="portal-limits">
                <summary :aria-label="'附件限制，已选 ' + files.length + ' 个，最多 3 个'">
                  {{ files.length }} / 3 <Icon icon="ph:info" aria-hidden="true" />
                </summary>
                <p>JPG、PNG、WebP、MP4，每个不超过 5 MiB，最多 3 个。</p>
              </details>
            </div>
            <el-upload
              class="mobile-report-uploader"
              drag
              multiple
              :disabled="!choices || sending"
              :auto-upload="false"
              :show-file-list="false"
              accept=".jpg,.jpeg,.png,.webp,.mp4"
              :on-change="choose"
            >
              <div class="mobile-report-upload-flex flex min-h-28 flex-col items-center justify-center gap-2 px-2">
                <Icon :icon="addMedia" class="portal-add-mark" aria-hidden="true" />
                <Icon :icon="cameraPlus" class="portal-camera-mark h-8 w-8 text-ink-secondary" aria-hidden="true" />
                <span class="portal-add-label font-medium text-ink">添加照片或视频</span>
                <span class="text-body-sm text-ink-caption"
                  >JPG、PNG、WebP、MP4<br />最多 3 个文件，每个不超过 5 MiB</span
                >
              </div></el-upload
            >
            <p v-if="fileError" role="alert" class="mt-2 text-body-sm text-danger-fg">{{ fileError }}</p>
            <div
              v-for="item in files"
              :key="item.url"
              class="mobile-report-file mt-3 rounded-md bg-surface-sunken p-3"
              :class="{
                'portal-media-problem': item.problem || item.busy,
                'portal-media-video': item.file.type === 'video/mp4',
              }"
            >
              <Icon
                v-if="item.file.type === 'video/mp4'"
                :icon="videoMedia"
                class="portal-video-mark"
                aria-hidden="true"
              />
              <img
                v-if="item.file.type.startsWith('image/')"
                :src="item.url"
                :alt="item.file.name + '预览'"
                class="mobile-report-thumbnail hidden"
              />
              <button
                type="button"
                class="portal-file-preview block w-full truncate text-left text-link"
                :aria-label="'预览 ' + item.file.name"
                @click="preview = item"
              >
                {{ item.file.name }}
              </button>
              <div class="flex flex-wrap items-center justify-between text-body-sm text-ink-secondary">
                <span
                  >{{ Math.ceil(item.file.size / 1024) }} KB ·
                  {{
                    item.busy
                      ? '处理中'
                      : item.problem
                        ? '上传失败'
                        : item.deferred && !item.id
                          ? '提交时上传'
                          : '已上传'
                  }}</span
                >
                <el-button v-if="item.problem && !item.deferred" class="portal-file-retry" link @click="sendFile(item)"
                  >重试</el-button
                >
                <el-button
                  class="portal-file-remove"
                  link
                  :disabled="item.busy"
                  :aria-label="'移除 ' + item.file.name"
                  @click="remove(item)"
                  ><Icon :icon="closeMedia" class="portal-remove-mark" aria-hidden="true" /><span>移除</span></el-button
                >
              </div>
              <p v-if="item.problem" role="alert" class="text-danger-fg">{{ item.problem }}</p>
            </div>
          </section>
          <section
            aria-label="报修摘要"
            class="min-w-0 rounded-xl border border-line bg-surface p-4 shadow-card md:p-6"
          >
            <h2 class="mb-5 text-title-sm font-semibold">报修摘要</h2>
            <dl class="overview grid gap-5 text-body">
              <div>
                <dt>故障分类</dt>
                <dd>{{ chosenCategory || '待选择' }}</dd>
              </div>
              <div>
                <dt>报修位置</dt>
                <dd>{{ address || '待填写' }}</dd>
              </div>
              <div>
                <dt>优先级</dt>
                <dd>{{ api.priorities[fields.priority] }}</dd>
              </div>
              <div class="border-t border-line pt-5">
                <dt>处理时限</dt>
                <dd>{{ choices ? choices.priorities[fields.priority] + ' 小时' : '—' }}</dd>
              </div>
            </dl>
            <div class="mobile-report-submit mt-6">
              <p class="mobile-report-eta hidden">
                <Icon icon="ph:clock" aria-hidden="true" />{{ api.priorities[fields.priority] }} ·
                {{ choices ? choices.priorities[fields.priority] + ' 小时' : '—' }}
              </p>
              <p v-if="error" role="alert" class="mb-2 text-danger-fg">{{ error }}</p>
              <el-button
                native-type="submit"
                round
                type="primary"
                class="submit w-full"
                :loading="sending"
                :disabled="loading || !!optionError || files.some((f) => f.busy || (!f.id && !f.deferred))"
                >{{ fields.priority === 'HIGH' ? '提交紧急报修' : '提交报修' }}</el-button
              >
            </div>
          </section>
        </aside>
      </el-form>
      <el-dialog
        v-model="dialog"
        title="报修已提交"
        width="min(560px, 94vw)"
        align-center
        destroy-on-close
        @closed="finishReceipt"
      >
        <template #header><span class="sr-only">报修已提交</span></template>
        <section v-if="receipt" class="text-ink">
          <div class="text-center">
            <Icon icon="ph:check-circle" class="mx-auto h-14 w-14 text-success-fg" aria-hidden="true" />
            <h2 class="mt-3 text-display font-semibold text-success-fg">报修已提交</h2>
            <p class="mt-2 text-body-sm text-ink-caption">你可以在「我的工单」中跟踪维修进度</p>
          </div>
          <div class="mt-5 max-h-[45dvh] overflow-y-auto rounded-xl bg-row-hover p-3 sm:p-5">
            <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line pb-4">
              <div>
                <p class="text-caption text-ink-caption">工单号</p>
                <p class="mt-1 select-all font-semibold tabular-nums">{{ receipt.ticketNo }}</p>
              </div>
              <el-tag round type="warning">待处理</el-tag>
            </div>
            <dl class="mt-4 grid grid-cols-[auto_minmax(0,1fr)] gap-x-3 gap-y-3 break-words text-body-sm">
              <dt class="text-ink-caption">故障分类</dt>
              <dd>{{ chosenCategory }}</dd>
              <dt class="text-ink-caption">报修位置</dt>
              <dd>{{ address }}</dd>
              <dt class="text-ink-caption">处理截止时间</dt>
              <dd class="tabular-nums">
                {{
                  new Date(receipt.slaDeadline).toLocaleString('zh-CN', {
                    year: 'numeric',
                    month: '2-digit',
                    day: '2-digit',
                    hour: '2-digit',
                    minute: '2-digit',
                    hour12: false,
                  })
                }}
              </dd>
              <dt class="text-ink-caption">故障描述</dt>
              <dd class="whitespace-pre-wrap">{{ fields.description }}</dd>
              <template v-if="files.length">
                <dt class="text-ink-caption">现场附件</dt>
                <dd>
                  <button
                    v-for="item in files"
                    :key="item.url"
                    class="block max-w-full truncate text-link hover:underline"
                    @click="preview = item"
                  >
                    {{ item.file.name }}
                  </button>
                </dd>
              </template>
            </dl>
          </div>
          <div class="mt-6 grid grid-cols-2 items-center gap-3">
            <el-button round size="large" class="w-full" @click="dialog = false">再报一单</el-button>
            <RouterLink
              class="flex min-h-11 items-center justify-center rounded-full bg-primary text-body font-medium text-primary-on hover:bg-primary-hover"
              :to="'/user/orders/' + receipt.id"
              >查看工单</RouterLink
            >
          </div>
        </section>
      </el-dialog>
      <el-dialog
        :model-value="!!preview"
        title="附件预览"
        width="min(720px, 92vw)"
        align-center
        @close="preview = undefined"
      >
        <template v-if="preview"
          ><video
            v-if="preview.file.type === 'video/mp4'"
            controls
            :src="preview.url"
            class="max-h-[70vh] w-full" /><img
            v-else
            :src="preview.url"
            :alt="preview.file.name"
            class="mx-auto max-h-[70vh] max-w-full"
        /></template>
      </el-dialog>
    </main>
  </div>
</template>

<style scoped>
/* 组合控件由圆角外框显示焦点，避免内部输入框再绘制一圈。 */
.report-form :deep(.el-select__wrapper.is-focused .el-select__input:focus-visible),
.report-form :deep(.el-input__wrapper.is-focus .el-input__inner:focus-visible) {
  outline: none;
}
.report-form :deep(.el-form-item.is-error .el-select__wrapper.is-focused) {
  box-shadow: var(--bx-shadow-input-danger), var(--bx-shadow-focus);
}
.report-form
  :deep(
    .el-form-item:not(.is-error)
      :is(.el-input__wrapper, .el-select__wrapper, .el-textarea__inner):not(:focus, .is-focus, .is-focused)
  ) {
  background: var(--bx-color-row-hover);
  box-shadow: none;
}
.report-form
  :deep(
    .el-form-item:not(.is-error)
      :is(.el-input__wrapper, .el-select__wrapper, .el-textarea__inner):hover:not(:focus, .is-focus, .is-focused)
  ) {
  background: var(--bx-color-soft);
}
.report-form :deep(.el-textarea__inner) {
  padding: var(--bx-space-3) var(--bx-space-4);
  line-height: var(--bx-leading-relaxed);
}
.report-form :deep(.el-upload-dragger) {
  background: var(--bx-color-bg);
  border: 1px dashed var(--bx-border-strong);
  border-radius: var(--bx-radius-upload);
  padding: var(--bx-space-5) var(--bx-space-2);
}
.report-form :deep(.el-upload-dragger:is(:hover, .is-dragover)) {
  border-color: var(--bx-color-primary);
  background: var(--bx-color-primary-subtle);
}
.report-form .priority {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--bx-space-2);
  margin-bottom: 0;
  padding-top: var(--bx-space-4);
  border-top: 1px solid var(--bx-border-default);
}
.priority :deep(.el-form-item__label) {
  margin: 0;
}
.priority :deep(.el-form-item__content) {
  flex: auto;
  justify-content: flex-end;
}
.priority :deep(.el-radio-group) {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  position: relative;
  isolation: isolate;
  touch-action: pan-y;
  user-select: none;
  cursor: grab;
  border-radius: var(--bx-radius-group);
  background: var(--bx-color-soft);
}
.priority :deep(.el-radio-group::before) {
  content: '';
  position: absolute;
  inset: var(--bx-space-1) auto var(--bx-space-1) var(--bx-space-1);
  width: calc(100% / 3 - 2 * var(--bx-space-1));
  border-radius: var(--bx-radius-control);
  background: var(--bx-color-surface);
  box-shadow: var(--bx-shadow-sm);
  transition: left var(--bx-duration-medium) var(--bx-ease-standard);
}
.priority :deep([data-level='NORMAL']::before) {
  left: calc(100% / 3 + var(--bx-space-1));
}
.priority :deep([data-level='HIGH']::before) {
  left: calc(200% / 3 + var(--bx-space-1));
}
.priority :deep(.el-radio-button) {
  position: relative;
  padding-block: var(--bx-space-1);
}
.priority :deep(.el-radio-button .el-radio-button__inner) {
  width: 100%;
  min-width: var(--bx-space-16);
  color: var(--bx-text-secondary);
  background: transparent;
  border: none;
  border-radius: var(--bx-radius-control);
  box-shadow: none;
  padding-inline: var(--bx-space-3);
}
.priority :deep(.el-radio-button.is-active .el-radio-button__original-radio + .el-radio-button__inner) {
  background: transparent;
  box-shadow: none;
  color: var(--bx-text-primary);
  font-weight: var(--bx-font-semibold);
}
.overview div {
  display: flex;
  justify-content: space-between;
  gap: var(--bx-space-4);
}
.overview dt {
  color: var(--bx-text-caption);
  flex-shrink: 0;
}
.overview dd {
  overflow-wrap: anywhere;
  text-align: right;
}
.report-form .submit {
  height: var(--bx-space-12);
}
/* 让校验提示占据独立一行，换行时也能撑开表单项。 */
:deep(.el-form-item__error) {
  position: static;
  flex-basis: 100%;
  padding-top: var(--bx-space-2);
  line-height: var(--bx-leading-tight);
}
</style>
