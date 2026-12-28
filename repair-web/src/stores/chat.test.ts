import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from './auth'
import { useChatStore } from './chat'
import { chatUnread, chatMessages, chatRead, type ChatPage } from '@/api/chat'
import { TOKEN_KEY } from '@/api/http'
vi.mock('@/api/chat', () => ({
  chatUnread: vi.fn(),
  chatMessages: vi.fn(),
  chatRead: vi.fn(),
  chatSend: vi.fn(),
  chatUpload: vi.fn(),
}))
const row = (id: string, senderId = '81') => ({
  id,
  senderId,
  senderName: '测试',
  senderRole: 'REPORTER' as const,
  text: id,
  image: null,
  createdAt: '2026-12-27T00:00:00Z',
})
const page = (ids: string[], overrides: Partial<ChatPage> = {}) => ({
  items: ids.map((id) => row(id)),
  readThrough: '0',
  latestId: ids.at(-1) ?? '0',
  unread: ids.length,
  hasOlder: false,
  hasNewer: false,
  readToken: 'signed-' + ids.at(-1),
  canSend: true,
  ...overrides,
})
function auth(roles: string[] = ['WORKER'], id = 80, token = 'fixture-token') {
  const store = useAuthStore()
  store.token = token
  store.user = { id, username: 'fixture', displayName: '测试', roles, permissions: [], mustChangePassword: false }
  localStorage.setItem(TOKEN_KEY, token)
  Object.defineProperty(document, 'hidden', { configurable: true, value: false })
  return store
}
async function activate() {
  const s = useChatStore()
  s.capability(true)
  await s.refreshUnread()
  return s
}
beforeEach(() => {
  vi.resetAllMocks()
  localStorage.clear()
  setActivePinia(createPinia())
  auth()
  vi.mocked(chatUnread).mockResolvedValue({ enabled: true, items: [{ ticketId: '77', unread: 2 }] })
})
describe('聊天会话前端数据边界', () => {
  it('旧服务能力缺失不请求，ADMIN兼任不获聊天能力', async () => {
    const s = useChatStore()
    s.capability(false)
    await s.refreshUnread()
    expect(chatUnread).not.toHaveBeenCalled()
    auth(['ADMIN', 'WORKER'])
    s.capability(true)
    await s.refreshUnread()
    expect(s.enabled).toBe(false)
    expect(chatUnread).not.toHaveBeenCalled()
  })
  it('大整数ID排序去重及分页签名水位不被后页覆盖', async () => {
    const s = await activate()
    vi.mocked(chatMessages)
      .mockResolvedValueOnce(page(['9007199254740993', '9007199254740994'], { hasNewer: true }))
      .mockResolvedValueOnce(page(['9007199254740994', '9007199254740995']))
    await s.open('77')
    await s.load('newer')
    expect(s.messages.map((x) => x.id)).toEqual(['9007199254740993', '9007199254740994', '9007199254740995'])
    expect(s.pendingReceipt?.throughId).toBe('9007199254740994')
    vi.mocked(chatRead).mockResolvedValueOnce({ readThrough: '9007199254740994', unread: 1 })
    expect(await s.acknowledge('9007199254740995')).toBe(false)
    expect(await s.acknowledge('9007199254740994')).toBe(true)
    expect(chatRead).toHaveBeenCalledWith('77', '9007199254740994', 'signed-9007199254740994')
    expect(s.pendingReceipt?.throughId).toBe('9007199254740995')
  })
  it('切换工单丢弃旧会话迟到的正文', async () => {
    const s = await activate()
    let finish: (x: ChatPage) => void = () => {}
    vi.mocked(chatMessages)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve
        }),
      )
      .mockResolvedValueOnce(page(['500']))
    const old = s.open('77')
    await s.open('78')
    finish(page(['400']))
    await old
    expect(s.ticket).toBe('78')
    expect(s.messages.map((x) => x.id)).toEqual(['500'])
  })
  it('切号清空消息、未读、签名水位及丢弃迟到响应', async () => {
    const s = await activate()
    let finish: (x: ChatPage) => void = () => {}
    vi.mocked(chatMessages).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      }),
    )
    const pending = s.open('77')
    auth(['WORKER'], 81, 'next-fixture')
    finish(page(['400']))
    await pending
    expect(s.ticket).toBe('')
    expect(s.messages).toEqual([])
    expect(s.pendingReceipt).toBeUndefined()
    expect(s.unreadFor('77')).toBe(0)
    expect(localStorage.getItem(TOKEN_KEY)).toBe('next-fixture')
  })
  it('权限失败立即清空当前正文与可发送状态', async () => {
    const s = await activate()
    vi.mocked(chatMessages)
      .mockResolvedValueOnce(page(['10']))
      .mockRejectedValueOnce(Object.assign(new Error('denied'), { status: 403 }))
    await s.open('77')
    await s.load('refresh')
    expect(s.denied).toBe(true)
    expect(s.messages).toEqual([])
    expect(s.canSend).toBe(false)
    expect(s.pendingReceipt).toBeUndefined()
  })
})
