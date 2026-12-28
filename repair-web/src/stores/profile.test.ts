import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useAuthStore } from '@/stores/auth'
import { useProfileStore } from '@/stores/profile'
import { getOwnAvatar, getOwnProfile } from '@/api/profile'
import type { CurrentUser } from '@/types/auth'

vi.mock('@/api/profile', () => ({
  getOwnProfile: vi.fn(),
  getOwnAvatar: vi.fn(),
  updateOwnAvatar: vi.fn(),
  updateOwnContact: vi.fn(),
}))

const identity = (id: number, profileEnabled?: boolean): CurrentUser => ({
  id,
  username: 'test' + id,
  displayName: '合成用户' + id,
  permissions: [],
  roles: ['REPORTER'],
  mustChangePassword: false,
  profileEnabled,
})
const data = { displayName: '旧会话头像', employeeNo: 'TEST-1', roles: ['REPORTER'], hasAvatar: true }

describe('个人中心真实能力与会话边界', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.resetAllMocks()
  })

  it('旧版本无能力位不探测不存在的本人资料接口', async () => {
    const auth = useAuthStore()
    auth.token = 'legacy'
    auth.user = identity(1)
    const store = useProfileStore()
    await store.ensure()
    expect(store.supported).toBe(false)
    expect(getOwnProfile).not.toHaveBeenCalled()
  })

  it('资料接口临时错误不降级已声明的历史分桶能力', async () => {
    const auth = useAuthStore()
    auth.token = 'new'
    auth.user = identity(1, true)
    vi.mocked(getOwnProfile).mockRejectedValueOnce(new Error('暂不可用'))
    const store = useProfileStore()
    await store.ensure()
    expect(store.supported).toBe(true)
    expect(store.available).toBe(false)
    expect(store.error).toContain('请重试')
  })

  it('切换会话后丢弃迟到的前一账号个人资料和头像', async () => {
    const auth = useAuthStore()
    auth.token = 'first'
    auth.user = identity(1, true)
    let release!: (value: typeof data) => void
    vi.mocked(getOwnProfile)
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            release = resolve
          }),
      )
      .mockResolvedValue({ displayName: '新会话', employeeNo: 'TEST-2', roles: ['REPORTER'], hasAvatar: false })
    const store = useProfileStore()
    auth.token = ''
    auth.user = null
    auth.token = 'second'
    auth.user = identity(2, true)
    await store.ensure()
    release(data)
    await Promise.resolve()
    expect(store.data?.displayName).toBe('新会话')
    expect(getOwnAvatar).not.toHaveBeenCalled()
    expect(store.avatarUrl).toBe('')
  })
})
