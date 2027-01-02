import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { expect, it, vi } from 'vitest'
import AdminReviewFollowups from './AdminReviewFollowups.vue'
import { listReviewFollowups } from '@/api/ticketReviews'

vi.mock('@/api/ticketReviews', () => ({
  getReviewSummary: async () => ({ ratedCount: 5, averageScore: 2 }),
  listReviewFollowups: vi.fn(async (status: string, page: number) => ({
    total: 5,
    rows: [
      {
        id: '1',
        ticketId: '9',
        title: '水管漏水',
        ticketNo: 'RP001',
        score: 2,
        comment: page === 1 ? '仍然漏水' : null,
        reviewCreatedAt: '2027-01-01T10:00:00+08:00',
        status,
        result: '已联系',
      },
    ],
  })),
}))

it('回访优先显示星级与评价，分页后切换状态回到第一页', async () => {
  const view = mount(AdminReviewFollowups, { global: { plugins: [ElementPlus] } })
  await flushPromises()
  expect(view.find('[aria-label="2 / 5 分"]').exists()).toBe(true)
  expect(view.text().indexOf('仍然漏水')).toBeLessThan(view.text().indexOf('水管漏水'))
  await view.get('.btn-next').trigger('click')
  await flushPromises()
  expect(view.text()).toContain('未填写评价内容')
  await view
    .findAll('button')
    .find((b) => b.text() === '已处理')!
    .trigger('click')
  await flushPromises()
  expect(listReviewFollowups).toHaveBeenLastCalledWith('CLOSED', 1, 4, expect.any(AbortSignal))
  await view
    .findAll('button')
    .find((b) => b.text() === '查看结果')!
    .trigger('click')
  expect(view.text()).toContain('已联系')
  view.unmount()
})
