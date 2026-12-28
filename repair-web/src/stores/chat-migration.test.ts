import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { chatMessages, chatRead, chatSend, chatUnread, type ChatMessage } from '@/api/chat'
import { TOKEN_KEY } from '@/api/http'
import { useAuthStore } from './auth'
import { useChatStore } from './chat'

vi.mock('@/api/chat', () => ({
  chatMessages: vi.fn(),
  chatRead: vi.fn(),
  chatSend: vi.fn(),
  chatUnread: vi.fn(),
  chatUpload: vi.fn(),
}))

let pinia: ReturnType<typeof createPinia>
const message = (id: string): ChatMessage => ({
  id,
  senderId: '2',
  senderName: '夹具用户',
  senderRole: 'REPORTER',
  text: id,
  image: null,
  createdAt: '2026-12-28T00:00:00Z',
})
const page = (ids: string[], unread = ids.length) => ({
  items: ids.map(message),
  readThrough: '0',
  latestId: ids.at(-1) ?? '0',
  unread,
  hasOlder: false,
  hasNewer: false,
  readToken: 'signed-' + ids.at(-1),
  canSend: true,
})

beforeEach(() => {
  vi.resetAllMocks()
  pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.token = 'fixture'
  auth.user = {
    id: 1,
    username: 'fixture',
    displayName: '夹具用户',
    roles: ['WORKER'],
    permissions: [],
    mustChangePassword: false,
  }
  localStorage.setItem(TOKEN_KEY, auth.token)
  vi.spyOn(document, 'hidden', 'get').mockReturnValue(false)
  vi.mocked(chatUnread).mockResolvedValue({ enabled: true, items: [{ ticketId: '77', unread: 1 }] })
  vi.mocked(chatMessages).mockResolvedValue(page(['10']))
})

afterEach(() => {
  disposePinia(pinia)
  localStorage.clear()
  vi.restoreAllMocks()
})

async function openChat() {
  const store = useChatStore()
  store.capability(true)
  await store.refreshUnread()
  await store.open('77')
  return store
}

describe('聊天存储层浏览器断言下沉', () => {
  it('读取回执失败保留未读，明确重试才提交同一签名水位', async () => {
    const store = await openChat()
    vi.mocked(chatRead).mockRejectedValueOnce({ status: 500 }).mockResolvedValueOnce({ readThrough: '10', unread: 0 })
    expect(await store.acknowledge('10')).toBe(false)
    expect(store.unreadFor('77')).toBe(1)
    expect(store.readError).toContain('请重试')
    expect(store.pendingReceipt?.throughId).toBe('10')
    vi.mocked(chatUnread).mockResolvedValue({ enabled: true, items: [] })
    expect(await store.acknowledge('10')).toBe(true)
    expect(chatRead).toHaveBeenNthCalledWith(1, '77', '10', 'signed-10')
    expect(chatRead).toHaveBeenNthCalledWith(2, '77', '10', 'signed-10')
    expect(store.unreadFor('77')).toBe(0)
  })

  it('发送失败无乐观追加，重试从旧游标补齐其他设备消息', async () => {
    const store = await openChat()
    const command = { clientMessageId: 'same-client-message', text: '原消息' }
    vi.mocked(chatSend).mockRejectedValueOnce({ status: 500 }).mockResolvedValueOnce(message('12'))
    await expect(store.send(command)).rejects.toEqual({ status: 500 })
    expect(store.messages.map(({ id }) => id)).toEqual(['10'])
    expect(chatMessages).toHaveBeenCalledTimes(1)
    vi.mocked(chatMessages).mockResolvedValueOnce(page(['11', '12']))
    expect(await store.send(command)).toBe(true)
    expect(chatSend).toHaveBeenNthCalledWith(1, '77', command)
    expect(chatSend).toHaveBeenNthCalledWith(2, '77', command)
    expect(chatMessages).toHaveBeenLastCalledWith('77', { after: '10' })
    expect(store.messages.map(({ id }) => id)).toEqual(['10', '11', '12'])
  })
})
