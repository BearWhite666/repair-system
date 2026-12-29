import { flushPromises, shallowMount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { confirmOrder, orderDetail, orderDetails, orders, type Detail } from '@/api/progress'
import { getTicketReview, submitTicketReview } from '@/api/ticketReviews'
import UserOrdersView from './UserOrdersView.vue'

vi.mock('@/api/progress', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/progress')>()),
  orders: vi.fn(),
  orderDetail: vi.fn(),
  orderDetails: vi.fn(),
  confirmOrder: vi.fn(),
}))
vi.mock('@/api/ticketReviews', () => ({
  getTicketReview: vi.fn(),
  submitTicketReview: vi.fn(),
}))
vi.mock('@/api/productionEmergencies', () => ({ getEmergencyCapability: async () => null }))
vi.mock('@/stores/profile', () => ({ useProfileStore: () => ({ supported: true }) }))
vi.mock('@/stores/notifications', () => ({ useNotificationStore: () => ({ authorizedTargetRead: vi.fn() }) }))
vi.mock('@/stores/chat', () => ({ useChatStore: () => ({ enabled: false, unreadFor: () => 0 }) }))
vi.mock('element-plus', () => ({ ElMessage: { success: vi.fn(), warning: vi.fn() } }))

const completed = {
  id: '23',
  ticketNo: 'RP-23',
  categoryName: '照明',
  status: 'COMPLETED',
  confirmedAt: new Date().toISOString(),
  pendingReview: true,
} as Detail

function list(items: Detail[], total = items.length, page = 1, size = 10) {
  return { result: { items, page, total, size }, categories: [] }
}

async function mountPage(path: string, history = false, wide = false) {
  vi.stubGlobal('matchMedia', () => ({
    matches: wide,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  }))
  vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined)
  const Page = { template: '<div />' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/user/orders/:id?', name: 'user-orders', component: Page },
      { path: '/user/me/history/:id?', name: 'user-history', component: Page },
    ],
  })
  await router.push(path)
  const wrapper = shallowMount(UserOrdersView, {
    props: { history },
    global: {
      plugins: [router],
      stubs: {
        RouterLink: true,
        ElButton: { template: '<button><slot /></button>' },
        ElConfigProvider: true,
        ElDatePicker: true,
        ElDialog: true,
        ElSelect: true,
        ElSkeleton: true,
        ElTag: { template: '<span><slot /></span>' },
      },
    },
  })
  await flushPromises()
  return { wrapper, router }
}

describe('报修人待评价工作区', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.mocked(orders).mockResolvedValue(list([]))
    vi.mocked(orderDetails).mockResolvedValue([completed, []])
    vi.mocked(getTicketReview).mockResolvedValue({ canReview: true, review: null, reason: null })
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('待确认后显示待评价，保留类别与日期并使用服务端分页和总数', async () => {
    const { wrapper, router } = await mountPage('/user/orders?categoryId=7&date=2026-12-29')
    expect(vi.mocked(orders).mock.calls[0]?.[0]).toMatchObject({ bucket: 'active', status: undefined, categoryId: '7' })
    const tabs = wrapper.findAll('.order-status-tabs button')
    expect(tabs.map((tab) => tab.text())).toEqual(['全部', '待处理', '维修中', '待确认', '待评价'])

    vi.mocked(orders).mockResolvedValueOnce(list([completed], 23, 1, 5))
    await tabs[4]!.trigger('click')
    await flushPromises()
    expect(orders).toHaveBeenLastCalledWith(
      expect.objectContaining({
        bucket: 'active',
        status: 'PENDING_REVIEW',
        categoryId: '7',
        page: 1,
        from: expect.any(String),
        to: expect.any(String),
      }),
    )
    expect(wrapper.text()).toContain('共 23 条')
    expect(wrapper.text()).toContain('1 / 5')

    vi.mocked(orders).mockResolvedValueOnce(list([completed], 23, 2, 5))
    await wrapper
      .findAll('button')
      .find((button) => button.text() === '下一页')!
      .trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({ status: 'PENDING_REVIEW', page: '2' })
    expect(orders).toHaveBeenLastCalledWith(expect.objectContaining({ page: 2, status: 'PENDING_REVIEW' }))
    wrapper.unmount()
  })

  it('区分真实空队列与旧后端不识别筛选', async () => {
    vi.mocked(orders).mockRejectedValueOnce(Object.assign(new Error(), { status: 400, reason: 'INVALID_QUERY' }))
    const { wrapper } = await mountPage('/user/orders?status=PENDING_REVIEW')
    expect(wrapper.text()).toContain('此筛选待后端更新')
    expect(wrapper.text()).not.toContain('暂无待评价工单')
    await wrapper.findAll('.order-status-tabs button')[0]!.trigger('click')
    await flushPromises()
    await wrapper.findAll('.order-status-tabs button')[4]!.trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('暂无待评价工单')
    wrapper.unmount()
  })

  it.each([true, false, undefined])('按真实待评价标记定位深链接：%s', async (pendingReview) => {
    vi.mocked(orderDetails).mockResolvedValue([{ ...completed, pendingReview }, []])
    const { wrapper, router } = await mountPage(
      pendingReview ? '/user/me/history/23' : '/user/orders/23',
      pendingReview === true,
    )
    expect(router.currentRoute.value.name).toBe(pendingReview ? 'user-orders' : 'user-history')
    wrapper.unmount()
  })

  it('只确认后进入待评价，提交评价后清单移除但选中详情留在原工作区', async () => {
    const rated = {
      id: '92',
      ticketId: '23',
      score: 4,
      comment: null,
      createdAt: new Date().toISOString(),
      repairWorkerId: '17',
    }
    vi.mocked(orderDetails)
      .mockResolvedValueOnce([
        { ...completed, status: 'PENDING_CONFIRM', pendingReview: false, version: 6, canConfirm: true },
        [],
      ])
      .mockResolvedValueOnce([completed, []])
      .mockResolvedValueOnce([{ ...completed, pendingReview: false }, []])
    vi.mocked(orders)
      .mockResolvedValueOnce(list([]))
      .mockResolvedValueOnce(list([completed]))
      .mockResolvedValueOnce(list([]))
    vi.mocked(submitTicketReview).mockImplementation(async () => {
      vi.mocked(getTicketReview).mockResolvedValue({ canReview: false, review: rated, reason: null })
      return rated
    })
    const { wrapper, router } = await mountPage('/user/orders/23?status=PENDING_REVIEW')
    const view = wrapper.vm as unknown as {
      openReview: (action: 'confirm' | 'rate') => void
      submitReview: () => Promise<void>
      stars: number
    }
    view.openReview('confirm')
    await view.submitReview()
    await flushPromises()
    expect(confirmOrder).toHaveBeenCalledWith('23', 6, undefined)
    expect(router.currentRoute.value.fullPath).toBe('/user/orders/23?status=PENDING_REVIEW')
    expect(wrapper.text()).toContain('去评价')
    expect(wrapper.text()).toContain('共 1 条')

    view.openReview('rate')
    view.stars = 4
    await view.submitReview()
    await flushPromises()
    expect(submitTicketReview).toHaveBeenCalledWith('23', { score: 4, comment: undefined })
    expect(router.currentRoute.value.fullPath).toBe('/user/orders/23?status=PENDING_REVIEW')
    expect(wrapper.text()).toContain('暂无待评价工单')
    expect(wrapper.text()).not.toContain('去评价')
    expect(wrapper.find('ticket-review-record-stub').exists()).toBe(true)
    wrapper.unmount()
  })

  it('确认满72小时后复核服务器，仍可留在当前详情补评', async () => {
    vi.useFakeTimers({ toFake: ['Date', 'setTimeout', 'clearTimeout'] })
    vi.setSystemTime(Date.parse('2027-01-01T00:00:00Z') - 1)
    vi.spyOn(document, 'hidden', 'get').mockReturnValue(false)
    const due = { ...completed, confirmedAt: '2026-12-29T00:00:00Z' }
    vi.mocked(orderDetails).mockResolvedValue([due, []])
    vi.mocked(orders)
      .mockResolvedValueOnce(list([due]))
      .mockResolvedValueOnce(list([]))
    vi.mocked(orderDetail).mockResolvedValue({ ...due, pendingReview: false })
    const { wrapper, router } = await mountPage('/user/orders/23?status=PENDING_REVIEW')
    expect(orderDetail).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(1100)
    await flushPromises()
    expect(orderDetail).toHaveBeenCalledTimes(1)
    expect(orders).toHaveBeenCalledTimes(2)
    expect(router.currentRoute.value.name).toBe('user-orders')
    expect(wrapper.text()).toContain('暂无待评价工单')
    expect(wrapper.text()).toContain('去评价')
    wrapper.unmount()
  })
})
