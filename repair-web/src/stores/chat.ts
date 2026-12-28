import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { chatUnread, chatMessages, chatSend, chatRead, chatUpload, type ChatMessage, type ChatPage } from '@/api/chat'
import { TOKEN_KEY, type ApiError } from '@/api/http'
import { useAuthStore } from './auth'
import { compareNoticeSequence as compare } from './notificationFeed'

/** 聊天消息使用独立的本人会话游标，通知清除不影响该游标。 */
export const useChatStore = defineStore('chat', () => {
  const auth = useAuthStore()
  const enabled = ref(false)
  const unread = ref<Record<string, number>>({})
  const ticket = ref('')
  const messages = ref<ChatMessage[]>([])
  const ready = ref(false)
  const loading = ref(false)
  const canSend = ref(false)
  const hasOlder = ref(false)
  const hasNewer = ref(false)
  const readThrough = ref('0')
  const firstUnread = ref('')
  const error = ref('')
  const readError = ref('')
  const denied = ref(false)
  const receipts = ref<{ throughId: string; token: string }[]>([])
  const pendingReceipt = computed(() => receipts.value[0])
  const reading = ref(false)
  const unreadFor = computed(() => (id: string) => unread.value[id] ?? 0)
  let supported = false
  let epoch = 0
  let generation = 0
  let unreadRequest = 0
  let unreadRunning = false
  let unreadAgain = false
  let refreshAgain = false
  const allowed = () =>
    !!auth.user &&
    !auth.user.roles.includes('ADMIN') &&
    !!auth.token &&
    !auth.mustChangePassword &&
    localStorage.getItem(TOKEN_KEY) === auth.token
  const owns = (e: number, g?: number, id?: string) =>
    allowed() && epoch === e && (g === undefined || g === generation) && (id === undefined || ticket.value === id)
  function close() {
    ++generation
    ticket.value = ''
    messages.value = []
    ready.value = false
    loading.value = false
    canSend.value = false
    hasOlder.value = false
    hasNewer.value = false
    readThrough.value = '0'
    firstUnread.value = ''
    error.value = ''
    readError.value = ''
    denied.value = false
    receipts.value = []
    reading.value = false
    refreshAgain = false
  }
  function reset() {
    ++epoch
    ++unreadRequest
    supported = false
    enabled.value = false
    unread.value = {}
    unreadRunning = false
    unreadAgain = false
    close()
  }
  watch([() => auth.token, () => String(auth.user?.id ?? ''), () => auth.mustChangePassword], reset, { flush: 'sync' })
  function capability(value: boolean) {
    if (value && allowed()) {
      supported = true
      return
    }
    if (supported || enabled.value) reset()
  }
  async function refreshUnread() {
    if (!supported || !allowed()) return
    if (unreadRunning) {
      unreadAgain = true
      return
    }
    const e = epoch,
      request = ++unreadRequest
    unreadRunning = true
    try {
      const result = await chatUnread()
      if (!owns(e) || request !== unreadRequest) return
      enabled.value = result?.enabled === true
      if (!enabled.value) {
        unread.value = {}
        close()
        return
      }
      unread.value = Object.fromEntries(
        result.items
          .filter((x) => /^[1-9]\d*$/.test(x.ticketId) && Number.isSafeInteger(x.unread) && x.unread > 0)
          .map((x) => [x.ticketId, x.unread]),
      )
    } catch (e1) {
      if (!owns(e) || request !== unreadRequest) return
      const status = (e1 as ApiError).status
      if (status === 404 || status === 405 || status === 501 || status === 403) {
        supported = false
        enabled.value = false
        unread.value = {}
        close()
      }
    } finally {
      if (owns(e) && request === unreadRequest) {
        unreadRunning = false
        if (unreadAgain) {
          unreadAgain = false
          void refreshUnread()
        }
      }
    }
  }
  function merge(rows: ChatMessage[]) {
    const byId = new Map(messages.value.map((item) => [item.id, item]))
    for (const row of rows) byId.set(row.id, row)
    messages.value = [...byId.values()].sort((a, b) => compare(a.id, b.id))
  }
  function updateCount(id: string, count: number) {
    unread.value = { ...unread.value, [id]: Math.max(0, count) }
  }
  function apply(id: string, page: ChatPage, kind: 'initial' | 'older' | 'newer' | 'refresh') {
    if (kind === 'initial') {
      firstUnread.value =
        page.items.find((x) => x.senderId !== String(auth.user?.id ?? '') && compare(x.id, page.readThrough) > 0)?.id ??
        ''
      hasOlder.value = page.hasOlder
    }
    if (kind === 'older') hasOlder.value = page.hasOlder
    if (kind !== 'older') hasNewer.value = page.hasNewer
    merge(page.items)
    if (compare(page.readThrough, readThrough.value) > 0) readThrough.value = page.readThrough
    updateCount(id, page.unread)
    canSend.value = page.canSend
    receipts.value = receipts.value.filter((item) => compare(item.throughId, readThrough.value) > 0)
    const last = page.items.at(-1)
    if (
      last &&
      page.readToken &&
      page.items.some(
        (item) => item.senderId !== String(auth.user?.id ?? '') && compare(item.id, readThrough.value) > 0,
      ) &&
      compare(last.id, readThrough.value) > 0
    ) {
      const current = receipts.value.filter((item) => item.throughId !== last.id)
      receipts.value = [...current, { throughId: last.id, token: page.readToken }].sort((a, b) =>
        compare(a.throughId, b.throughId),
      )
    }
    ready.value = true
    error.value = ''
  }
  async function load(kind: 'initial' | 'older' | 'newer' | 'refresh') {
    const id = ticket.value,
      e = epoch,
      g = generation
    if (!id || !enabled.value || denied.value || !owns(e, g, id)) return false
    if (loading.value) {
      if (kind === 'refresh') refreshAgain = true
      return false
    }
    loading.value = true
    try {
      const cursor =
        kind === 'older'
          ? messages.value[0]?.id
          : kind === 'newer' || kind === 'refresh'
            ? messages.value.at(-1)?.id
            : undefined
      const page = await chatMessages(id, cursor ? (kind === 'older' ? { before: cursor } : { after: cursor }) : {})
      if (!owns(e, g, id)) return false
      apply(id, page, kind)
      return true
    } catch (e1) {
      if (!owns(e, g, id)) return false
      const status = (e1 as ApiError).status
      if (status === 403 || status === 404) {
        messages.value = []
        ready.value = false
        denied.value = true
        canSend.value = false
        receipts.value = []
        updateCount(id, 0)
        void refreshUnread()
      }
      error.value = denied.value ? '当前无权查看该工单会话，或会话已不可用。' : '消息暂时无法读取，请重试。'
      return false
    } finally {
      if (owns(e, g, id)) {
        loading.value = false
        if (refreshAgain) {
          refreshAgain = false
          void load('refresh')
        }
      }
    }
  }
  async function open(id: string) {
    close()
    if (!enabled.value || !/^[1-9]\d*$/.test(id)) return false
    ticket.value = id
    return load('initial')
  }
  async function acknowledge(throughId: string) {
    const receipt = pendingReceipt.value,
      id = ticket.value,
      e = epoch,
      g = generation
    if (!receipt || receipt.throughId !== throughId || reading.value || !owns(e, g, id) || document.hidden) return false
    reading.value = true
    readError.value = ''
    try {
      const result = await chatRead(id, receipt.throughId, receipt.token)
      if (!owns(e, g, id)) return false
      if (compare(result.readThrough, readThrough.value) >= 0) readThrough.value = result.readThrough
      updateCount(id, result.unread)
      receipts.value = receipts.value.filter((item) => compare(item.throughId, readThrough.value) > 0)
      void refreshUnread()
      return true
    } catch (e1) {
      if (owns(e, g, id)) {
        readError.value = '未能同步会话已读，请重试。'
        const status = (e1 as ApiError).status
        if ([403, 404].includes(status ?? 0)) void load('refresh')
        else if (status === 400 || status === 409) {
          // 仅重新获取签名覆盖的已呈现范围，不盲目使用新到消息的水位。
          const index = messages.value.findIndex((row) => row.id === receipt.throughId)
          const previous = messages.value[index - 1]?.id ?? '0'
          try {
            const refreshed = await chatMessages(id, { after: previous })
            if (owns(e, g, id)) {
              receipts.value = receipts.value.filter((item) => item.throughId !== receipt.throughId)
              apply(id, refreshed, 'refresh')
              readError.value = '读取范围已刷新，请确认消息并重试。'
            }
          } catch {
            /* 保留原未读和重试提示 */
          }
        }
      }
      return false
    } finally {
      if (owns(e, g, id)) reading.value = false
    }
  }
  async function send(command: { clientMessageId: string; text?: string; imageId?: string }) {
    const id = ticket.value,
      e = epoch,
      g = generation
    if (!canSend.value || !ready.value || !owns(e, g, id)) throw new Error('当前会话不可发送')
    let row: ChatMessage
    try {
      row = await chatSend(id, command)
    } catch (e1) {
      if (owns(e, g, id) && [403, 404, 409].includes((e1 as ApiError).status ?? 0)) void load('refresh')
      throw e1
    }
    if (!owns(e, g, id)) return false
    // 发送回执可能越过其他设备的新消息；通过连续历史补偿，而不是直接扩展游标。
    if (row && !messages.value.length) await load('initial')
    else await load('refresh')
    void refreshUnread()
    return owns(e, g, id)
  }
  async function upload(file: File) {
    const id = ticket.value,
      e = epoch,
      g = generation
    if (!canSend.value || !owns(e, g, id)) throw new Error('当前会话不可上传')
    let res: { id: string; url: string }
    try {
      res = await chatUpload(id, file)
    } catch (e1) {
      if (owns(e, g, id) && [403, 404, 409].includes((e1 as ApiError).status ?? 0)) void load('refresh')
      throw e1
    }
    if (!owns(e, g, id)) throw new Error('会话已切换')
    return res.id
  }
  function signal() {
    if (!supported || document.hidden) return
    void refreshUnread()
    if (ticket.value && ready.value) void load('refresh')
  }
  return {
    enabled,
    unreadFor,
    ticket,
    messages,
    ready,
    loading,
    canSend,
    hasOlder,
    hasNewer,
    readThrough,
    firstUnread,
    error,
    readError,
    denied,
    pendingReceipt,
    reading,
    capability,
    refreshUnread,
    open,
    close,
    load,
    acknowledge,
    send,
    upload,
    signal,
  }
})
