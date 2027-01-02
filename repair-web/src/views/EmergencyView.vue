<script setup lang="ts">
import AppSkeleton from '@/components/AppSkeleton.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { ElMessage } from 'element-plus'
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AdminPage from '@/components/AdminPage.vue'
import { useAuthStore } from '@/stores/auth'
import { inbox, type Notice, act, incidents, review, simulate, type Review, type Incident } from '@/api/emergencies'
import type { ApiError } from '@/api/http'

const auth = useAuthStore(),
  route = useRoute(),
  router = useRouter()
const admin = computed(() => auth.user?.roles.includes('ADMIN'))
const uid = computed(() => Number(auth.user?.id))
const page = ref(1),
  rows = ref<Incident[]>([]),
  data = ref<Review>(),
  loading = ref(true),
  busy = ref(false)
const error = ref(''),
  notice = ref(''),
  filter = ref('全部'),
  clock = ref(Date.now())
const showInbox = ref(false),
  messages = ref<Notice[]>([])
async function openInbox() {
  try {
    messages.value = await inbox()
    showInbox.value = true
  } catch (e) {
    notice.value = (e as Error).message
  }
}
const selected = computed(() => Number(route.query.event) || 0)
const c = computed(() => data.value?.incident)
const names = { ALERT: '疑似险情', REVIEW: '待审核', ROUTING: '分流中', NORMAL: '已恢复普通排队', RESOLVED: '已结案' }
const actions: Record<string, string> = {
  REGISTER: '紧急登记',
  SIMULATED: '模拟分流',
  UNDETERMINED: '无法判断，转人工',
  CLAIM: '接管事件',
  ESCALATE: '超时转接',
  CORRECT: '纠正误判',
  CLEAR: '确认非险情',
  CONFIRM: '人工确认险情',
  RESOLVE: '告警结案',
}
const options = {
  NORMAL: ['确认非险情', '解除审核冻结，未派工单按原提交时间排队。'],
  HAZARD: ['核实为险情', '登记模拟告警，未派工单获得优先资格。告警需重新接管。'],
  CORRECT: ['纠正误判', '撤销未执行的优先派单并转回审核，不改变已派工单。'],
  RESOLVED: ['确认结案', '结束告警跟进，未派单恢复普通排队。维修状态不变。'],
}
type Choice = keyof typeof options
const pending = ref<{ id: number; version: number; choice: Choice }>(),
  reason = ref(''),
  dialogError = ref('')
const drafts = new Map<string, string>()
const canClaim = (x: Incident) =>
  !x.claimant && ['ALERT', 'REVIEW'].includes(x.phase) && (admin.value || x.owner === uid.value)
const canReview = computed(() => c.value?.claimant && (admin.value || c.value.claimant === uid.value))
const filtered = computed(() =>
  rows.value.filter(
    (x) => filter.value === '全部' || (filter.value === '待我接管' ? canClaim(x) : names[x.phase] === filter.value),
  ),
)
const assignment = computed(() => {
  const t = data.value?.ticket
  if (!t) return ''
  if (t.status !== 'PENDING') return t.status === 'COMPLETED' ? '维修完成' : '已派单'
  if (!t.jobState) return '无自动派单任务'
  if (t.jobState === 'HOLD') return '审核冻结'
  if (t.jobState === 'FAILED') return '派单失败'
  return (t.priority ? '优先排队' : '普通排队') + (t.jobState === 'WAITING' ? ' · 暂无合适维修工' : '')
})
function owner(x: Incident, id = x.owner) {
  return id === x.primaryId ? '主岗' : id === x.backup ? '备岗' : id === x.supervisor ? '管理员' : '账号 ' + id
}
function time(iso: string) {
  return new Date(iso).toLocaleTimeString('zh-CN', { hour12: false })
}
function remaining(x: Incident) {
  if (!x.deadline) return '已结束'
  const delta = Math.ceil((Date.parse(x.deadline) - clock.value) / 1000)
  const n = Math.abs(delta)
  return (
    (delta <= 0 ? '已逾期 ' : '') + String(Math.floor(n / 60)).padStart(2, '0') + ':' + String(n % 60).padStart(2, '0')
  )
}
let request = 0,
  offset = 0,
  interval: number,
  seconds: number
async function refresh() {
  const run = ++request
  try {
    const items = await incidents(page.value)
    if (run !== request) return
    rows.value = items
    const id = selected.value || filtered.value.find((x) => x.id === c.value?.id)?.id || filtered.value[0]?.id
    if (!id) {
      data.value = undefined
      error.value = ''
      return
    }
    const result = await review(id)
    if (run !== request) return
    data.value = result
    offset = Date.parse(result.serverTime) - Date.now()
    clock.value = Date.now() + offset
    error.value = ''
  } catch (e) {
    if (run === request) {
      error.value = (e as Error).message
      if ((e as ApiError).code === 40301) {
        data.value = undefined
        rows.value = []
      }
    }
  } finally {
    if (run === request) loading.value = false
  }
}
function openMessage(id: number) {
  showInbox.value = false
  void select(id)
}
function paginate(delta: number) {
  page.value += delta
  void select()
}
async function select(id?: number) {
  if (busy.value) return
  ++request
  data.value = undefined
  loading.value = true
  notice.value = ''
  await router.replace({ query: id ? { event: id } : {} })
  await refresh()
}
function open(choice: Choice) {
  if (!c.value) return
  const { id, version } = c.value
  pending.value = { id, version, choice }
  reason.value = drafts.get(id + choice) || ''
  dialogError.value = ''
}
function close() {
  if (pending.value) drafts.set(pending.value.id + pending.value.choice, reason.value)
  pending.value = undefined
}
async function perform(kind: 'claim' | 'decision' | 'advance' | 'release') {
  if (busy.value) return
  const task = pending.value
  if (kind === 'decision' && (!task || !reason.value.trim())) return
  busy.value = true
  if (!selected.value && c.value && (kind === 'decision' || kind === 'claim'))
    await router.replace({ query: { event: c.value.id } })
  notice.value = ''
  dialogError.value = ''
  try {
    if (kind === 'advance' || kind === 'release') {
      await simulate(kind)
      ElMessage.success(kind === 'advance' ? '演练时间已推进 90 秒' : '已模拟释放容量并检查补派')
    } else if (kind === 'claim' && c.value) {
      await act(c.value.id, c.value.version, 'claim')
      ElMessage.success('接管成功，请继续处理')
    } else if (task) {
      const result = await act(
        task.id,
        task.version,
        task.choice === 'CORRECT' ? 'correct' : 'review',
        reason.value.trim(),
        task.choice,
      )
      drafts.delete(task.id + task.choice)
      pending.value = undefined
      ElMessage.success(names[result.phase] + ' · 已记录处理依据')
    }
  } catch (e) {
    const conflict = (e as ApiError).code === 40901
    if (conflict) {
      close()
      notice.value = '事件已变化，操作未提交。草稿已保留，请核对最新状态。'
    } else if (task) dialogError.value = (e as Error).message
    else notice.value = (e as Error).message
  } finally {
    await refresh()
    busy.value = false
  }
}
onMounted(() => {
  void refresh()
  interval = window.setInterval(() => {
    if (!busy.value && !document.hidden) void refresh()
  }, 4000)
  seconds = window.setInterval(() => (clock.value = Date.now() + offset), 1000)
})
onUnmounted(() => {
  ++request
  clearInterval(interval)
  clearInterval(seconds)
})
</script>
<template>
  <AdminPage
    :count="filtered.length"
    count-label="本页筛选后的险情"
    title="险情处理"
    :description="'模拟演练 · ' + auth.user?.displayName + ' · 不会发送真实通知'"
  >
    <template #actions>
      <template v-if="admin">
        <el-button round :disabled="busy" @click="perform('release')">模拟释放容量</el-button>
        <el-button round :disabled="busy" @click="perform('advance')">推进 90 秒</el-button>
      </template>
      <el-button round :disabled="busy" @click="openInbox">模拟收件箱</el-button>
      <el-button round type="primary" :disabled="busy" @click="refresh">刷新</el-button>
    </template>
    <p v-if="error && rows.length" role="alert" class="mb-2 text-body-sm text-danger-fg">{{ error }}</p>
    <p v-if="notice" role="status" class="mb-4 rounded-control bg-primary-subtle p-3">{{ notice }}</p>
    <div class="grid items-start gap-5 lg:grid-cols-[minmax(280px,34%)_minmax(0,1fr)]">
      <section
        class="overflow-hidden rounded-table border border-line bg-surface"
        :class="{ 'hidden lg:block': selected }"
      >
        <div class="flex flex-wrap items-center justify-between gap-2 p-4">
          <h2 class="font-semibold">在办事件 · {{ filtered.length }}</h2>
          <el-select v-model="filter" aria-label="筛选本页事件" style="width: 132px" @change="select()">
            <el-option
              v-for="f in ['全部', '待我接管', '待审核', '疑似险情', '分流中']"
              :key="f"
              :value="f"
              :label="f"
            />
          </el-select>
        </div>
        <button
          v-for="x in filtered"
          :key="x.id"
          type="button"
          class="block w-full border-t border-line p-4 text-left hover:bg-row-hover"
          :class="{ 'bg-primary-subtle': c?.id === x.id }"
          :aria-pressed="c?.id === x.id"
          @click="select(x.id)"
        >
          <span class="flex items-center justify-between gap-2"
            ><el-tag round :type="x.phase === 'ALERT' ? 'danger' : 'warning'">{{ names[x.phase] }}</el-tag
            ><span class="text-body-sm tabular-nums">{{ remaining(x) }}</span></span
          >
          <span class="my-2 block truncate font-semibold">#{{ x.id }}　{{ x.summary || '已登记，等待分流' }}</span>
          <span class="text-body-sm text-ink-caption"
            >工单 {{ x.ticket }}　·　{{ owner(x) }}{{ x.claimant ? '已接管' : '待接管' }}</span
          >
        </button>
        <AdminEmptyState v-if="error && !rows.length" error icon="ph:cloud-slash" :title="error" class="p-4">
          <el-button round @click="refresh">重试</el-button>
        </AdminEmptyState>
        <AppSkeleton v-else-if="!filtered.length && loading" variant="list" label="正在加载事件…" />
        <p v-else-if="!filtered.length" class="p-6 text-center text-ink-caption">暂无符合条件的事件</p>
        <div v-if="page > 1 || rows.length === 50" class="flex items-center justify-between border-t border-line p-3">
          <el-button :disabled="page === 1" @click="paginate(-1)">上一页</el-button>{{ page
          }}<el-button :disabled="rows.length < 50" @click="paginate(1)">下一页</el-button>
        </div>
      </section>
      <div class="grid min-w-0 gap-4" :class="{ 'hidden lg:grid': !selected }">
        <button v-if="selected" class="justify-self-start text-link lg:hidden" @click="select()">返回事件队列</button>
        <template v-if="data && c">
          <section class="grid min-w-0 gap-5 rounded-table border border-line bg-surface p-4 md:p-6">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div>
                <p class="text-caption text-ink-caption">
                  事件 #{{ c.id }}　·　{{ data.ticket.ticketNo }}　·　{{ time(data.ticket.createdAt) }} 提交
                </p>
                <h2 class="break-all text-title font-semibold">
                  {{ data.ticket.building }} {{ data.ticket.room }} · {{ data.ticket.category }}
                </h2>
              </div>
              <el-tag round :type="c.phase === 'ALERT' ? 'danger' : 'info'">{{ names[c.phase] }}</el-tag>
            </div>
            <div
              v-if="c.deadline"
              class="flex flex-wrap items-center justify-between gap-2 rounded-control bg-primary-subtle p-4"
            >
              <div>
                <strong>{{ owner(c) }}{{ c.claimant ? '已接管' : c.phase === 'ROUTING' ? '负责' : '待接管' }}</strong>
                <p class="text-body-sm">
                  {{
                    c.phase === 'ROUTING'
                      ? '已登记，等待模拟分流'
                      : c.level === 2
                        ? '已升级管理员'
                        : (c.claimant ? '处理' : '接管') + '超时转交' + (c.level === 0 ? '备岗' : '管理员')
                  }}
                </p>
              </div>
              <strong class="text-title tabular-nums">{{ remaining(c) }}</strong>
            </div>
            <div v-if="c.summary">
              <p class="mb-1 text-body-sm text-ink-caption">分流与核查依据</p>
              <p class="break-all">{{ c.summary }}</p>
            </div>
            <div v-for="(text, i) in data.descriptions" :key="i">
              <p class="mb-1 text-body-sm text-ink-caption">{{ i ? '现场补充' : '报修原文' }}</p>
              <p class="whitespace-pre-wrap break-all">{{ text }}</p>
            </div>
            <p>
              派单状态　<el-tag round>{{ assignment }}</el-tag>
            </p>
            <div class="flex flex-wrap justify-between gap-2 rounded-control bg-row-hover p-3 text-body-sm">
              <span>当前占用　{{ data.capacity.occupied || '空闲' }}</span
              ><span>下一张　{{ data.capacity.nextTicket || '暂无' }}</span>
            </div>
            <div v-if="c.deadline" class="flex flex-wrap justify-end gap-2 border-t border-line pt-4">
              <el-button v-if="canClaim(c)" type="primary" round :disabled="busy || !!error" @click="perform('claim')"
                >接管事件</el-button
              >
              <template v-if="c.phase === 'REVIEW' && canReview">
                <el-button round :disabled="busy || !!error" @click="open('NORMAL')">确认非险情</el-button>
                <el-button round type="primary" :disabled="busy || !!error" @click="open('HAZARD')"
                  >核实为险情</el-button
                >
              </template>
              <template v-if="c.phase === 'ALERT'">
                <el-button
                  v-if="admin || canReview"
                  round
                  type="danger"
                  plain
                  :disabled="busy || !!error"
                  @click="open('CORRECT')"
                  >纠正误判</el-button
                >
                <el-button v-if="canReview" round type="primary" :disabled="busy || !!error" @click="open('RESOLVED')"
                  >处理完毕，结案</el-button
                >
              </template>
              <p v-if="!canClaim(c) && !canReview" class="text-body-sm text-ink-caption">当前由{{ owner(c) }}负责</p>
            </div>
          </section>
          <section class="min-w-0 rounded-table border border-line bg-surface p-4 md:p-6">
            <h3 class="mb-3 font-semibold">处理记录与模拟通知</h3>
            <div v-for="h in data.history" :key="h.version" class="flex gap-3 border-t border-line py-3 text-body-sm">
              <span class="tabular-nums text-ink-caption">{{ time(h.at) }}</span>
              <div class="min-w-0 break-all">
                {{ actions[h.action] || h.action }}<span v-if="h.actor"> · 账号 {{ h.actor }}</span
                ><span v-if="h.recipient"> · 已通知{{ owner(c, h.recipient) }}</span>
                <p v-if="h.reason" class="text-ink-secondary">{{ h.reason }}</p>
              </div>
            </div>
          </section></template
        >
        <AppSkeleton v-else-if="loading" variant="detail" class="p-4" label="正在加载事件详情…" />
        <p v-else class="p-6 text-center text-ink-caption">请选择事件查看详情</p>
      </div>
    </div>
    <el-dialog
      :model-value="!!pending"
      :title="pending ? options[pending.choice][0] : ''"
      width="min(460px,92vw)"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      @close="close"
    >
      <template v-if="pending"
        ><p class="mb-4">事件 #{{ pending.id }} · {{ options[pending.choice][1] }}</p>
        <el-input
          v-model="reason"
          aria-label="处理依据"
          type="textarea"
          :rows="4"
          :disabled="busy"
          maxlength="300"
          show-word-limit
          placeholder="请填写处理依据（必填）"
        />
        <p v-if="dialogError" role="alert" class="mt-3 text-danger-fg">{{ dialogError }}</p></template
      >
      <template #footer
        ><el-button :disabled="busy" @click="close">取消</el-button
        ><el-button type="primary" :loading="busy" :disabled="!reason.trim()" @click="perform('decision')"
          >确认提交</el-button
        ></template
      >
    </el-dialog>
    <el-dialog v-model="showInbox" title="模拟收件箱" width="min(520px,92vw)">
      <p class="mb-3 text-body-sm text-ink-caption">最近 30 条模拟通知，查看不会接管事件。</p>
      <p v-if="!messages.length">暂无通知</p>
      <button
        v-for="(m, i) in messages"
        :key="i"
        class="block w-full border-t border-line py-3 text-left hover:bg-row-hover"
        @click="openMessage(m.caseId)"
      >
        {{ time(m.at) }}　事件 #{{ m.caseId }} · {{ m.kind === 'ALERT' ? '疑似险情' : '待审核' }} · 接收人
        {{ m.recipient }}
      </button>
    </el-dialog>
  </AdminPage>
</template>
