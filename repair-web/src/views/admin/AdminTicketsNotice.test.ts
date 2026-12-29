import { flushPromises, shallowMount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { reactive } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { managementTicket, managementTickets, type ManagementDetail } from '@/api/taskManagement'
import type { NoticeOpenTarget } from '@/stores/notifications'
import AdminTicketsView from './AdminTicketsView.vue'

vi.mock('@/api/taskManagement', () => ({ managementTicket: vi.fn(), managementTickets: vi.fn() }))
vi.mock('vue-router', () => ({
  useRoute: () => route,
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  RouterLink: { template: '<a />' },
}))
vi.mock('@/stores/notifications', () => ({ useNotificationStore: () => notices }))

const route = reactive({ name: 'admin-tickets', params: { id: '10' }, query: {} })
const notices = reactive<{ openNoticeTarget?: NoticeOpenTarget; authorizedTargetRead: ReturnType<typeof vi.fn> }>({
  authorizedTargetRead: vi.fn(),
})

function detail(id: string) {
  return { ticket: { id }, timeline: [] } as unknown as ManagementDetail
}

function openNotice(id: string, key: number): NoticeOpenTarget {
  return { name: 'admin-tickets', id, key, read: { id: '9', createdSeq: String(key), epoch: 1 } }
}

describe('管理员从通知查看关联工单', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    route.params.id = '10'
    route.name = 'admin-tickets'
    notices.openNoticeTarget = undefined
    vi.mocked(managementTickets).mockResolvedValue({
      result: { items: [], total: 0, page: 1, size: 10 },
      categories: [],
    })
  })

  it('同页重新授权，错误或其它对象不标读，成功读取则只消费当次意图', async () => {
    vi.mocked(managementTicket)
      .mockResolvedValueOnce(detail('10'))
      .mockRejectedValueOnce(new Error('无权查看'))
      .mockResolvedValueOnce(detail('11'))
      .mockResolvedValueOnce(detail('10'))
    const wrapper = shallowMount(AdminTicketsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()
    expect(notices.authorizedTargetRead).not.toHaveBeenCalled()
    for (const key of [1, 2]) {
      notices.openNoticeTarget = openNotice('10', key)
      await flushPromises()
      expect(notices.authorizedTargetRead).not.toHaveBeenCalled()
    }
    notices.openNoticeTarget = openNotice('10', 3)
    await flushPromises()
    expect(managementTicket).toHaveBeenCalledTimes(4)
    expect(notices.authorizedTargetRead).toHaveBeenCalledExactlyOnceWith(openNotice('10', 3), '10')
    wrapper.unmount()
  })

  it('换路由时取消旧请求，较迟返回的授权读取不标读旧通知', async () => {
    let complete!: (value: ManagementDetail) => void
    vi.mocked(managementTicket)
      .mockResolvedValueOnce(detail('10'))
      .mockImplementationOnce(() => new Promise((resolve) => (complete = resolve)))
      .mockResolvedValueOnce(detail('11'))
    const wrapper = shallowMount(AdminTicketsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()
    notices.openNoticeTarget = openNotice('10', 1)
    await flushPromises()
    route.params.id = '11'
    await flushPromises()
    complete(detail('10'))
    await flushPromises()
    expect(managementTicket).toHaveBeenCalledTimes(3)
    expect(notices.authorizedTargetRead).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
