import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AdminDashboardView from './AdminDashboardView.vue'
import DirectorySelect from '@/components/DirectorySelect.vue'
import { dashboardOptions, dashboardOverview, dashboardPerformance, type Overview } from '@/api/dashboard'

const context = vi.hoisted(() => ({ permissions: ['DASHBOARD_VIEW', 'ASSESSMENT_VIEW'] }))
vi.mock('@/stores/auth', () => ({ useAuthStore: () => ({ user: context }) }))
vi.mock('@/api/dashboard', () => ({
  dashboardOptions: vi.fn(),
  dashboardOverview: vi.fn(),
  dashboardPerformance: vi.fn(),
  downloadDashboard: vi.fn(),
}))

function summary(total: number): Overview {
  return {
    total,
    pending: total,
    processing: 0,
    confirming: 0,
    completedToday: 0,
    overdue: 0,
    avgProcessingHours: null,
    satisfaction: null,
    categories: [{ label: '照明', count: total }],
    trend: [{ label: '2027-01-01', count: total }],
    ratings: [],
  }
}
function open() {
  return mount(AdminDashboardView, { global: { plugins: [ElementPlus] } })
}
describe('管理员工作台的真实页面交互', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    context.permissions = ['DASHBOARD_VIEW', 'ASSESSMENT_VIEW']
    vi.mocked(dashboardOptions).mockResolvedValue({
      categories: [{ value: '9', label: '照明' }],
      buildings: [],
      workers: [],
    })
  })
  afterEach(() => vi.restoreAllMocks())
  it('迅速修改筛选后丢弃迟到的旧响应，不要求再次点查询', async () => {
    let finish!: (v: Overview) => void
    vi.mocked(dashboardOverview)
      .mockReturnValueOnce(
        new Promise((r) => {
          finish = r
        }),
      )
      .mockResolvedValueOnce(summary(3))
    const view = open()
    await flushPromises()
    view.findAllComponents(DirectorySelect)[0]!.vm.$emit('update:modelValue', '9')
    await flushPromises()
    expect(vi.mocked(dashboardOverview).mock.calls.at(-1)?.[0].categoryId).toBe('9')
    finish(summary(99))
    await flushPromises()
    expect(view.get('dl').text()).toContain('3')
    expect(view.get('dl').text()).not.toContain('99')
    expect(vi.mocked(dashboardPerformance).mock.calls.at(-1)?.[0].categoryId).toBe('9')
    expect(view.get('[aria-label="每日新增工单"]').find('polyline').exists()).toBe(true)
    view.unmount()
  })
  it('没有考核权限不发绩效请求；空数据不显示捏造的平均值', async () => {
    context.permissions = ['DASHBOARD_VIEW']
    vi.mocked(dashboardOverview).mockResolvedValue(summary(0))
    const view = open()
    await flushPromises()
    expect(view.text()).toContain('—')
    expect(view.text()).toContain('当前条件下暂无工单')
    expect(view.text()).toContain('没有查看维修工考核的权限')
    expect(dashboardPerformance).not.toHaveBeenCalled()
    view.unmount()
  })
  it('绩效分支尚未接入与真实空记录是不同状态', async () => {
    vi.mocked(dashboardOverview).mockResolvedValue(summary(1))
    vi.mocked(dashboardPerformance).mockRejectedValue(Object.assign(new Error('missing'), { status: 404 }))
    const view = open()
    await flushPromises()
    expect(view.text()).toContain('维修工考核尚未接入')
    expect(view.text()).not.toContain('当前条件下暂无绩效记录')
    view.unmount()
  })
  it('按日查看趋势，展开和收起绩效，保留真实零分与缺失值', async () => {
    vi.mocked(dashboardOverview).mockResolvedValue({
      ...summary(3),
      satisfaction: 4,
      ratings: [{ label: '4', count: 2 }],
      trend: [
        { label: '2027-01-01', count: 1 },
        { label: '2027-01-02', count: 2 },
      ],
    })
    const items = Array.from({ length: 5 }, (_, i) => ({
      workerId: String(i),
      workerName: '维修员' + i,
      employeeNo: String(i),
      assignedCount: 1,
      completedCount: 0,
      satisfaction: null,
      reviewCount: 0,
      slaSampleCount: 0,
      score: i === 0 ? 0 : null,
      overdueCount: 0,
      overdueRate: null,
      reworkCount: 0,
      reworkRate: null,
      timedRounds: 0,
      avgProcessingHours: null,
    }))
    vi.mocked(dashboardPerformance).mockResolvedValue({ items, total: 5, page: 1, pageSize: 10 })
    const view = open()
    await flushPromises()
    const trend = view.get('[role="slider"]')
    await trend.trigger('keydown', { key: 'ArrowLeft' })
    expect(trend.text()).toContain('2027-01-01 · 1 张')
    expect(view.text()).toContain('2 条评价')
    expect(view.findAll('tbody tr')).toHaveLength(4)
    expect(view.get('tbody tr td:last-child').text()).toBe('0')
    const toggle = view.findAll('button').find((b) => b.text() === '查看全部')!
    await toggle.trigger('click')
    expect(view.findAll('tbody tr')).toHaveLength(5)
    expect(view.get('tbody tr:last-child td:last-child').text()).toBe('—')
    await toggle.trigger('click')
    expect(view.findAll('tbody tr')).toHaveLength(4)
    view.unmount()
  })
})
