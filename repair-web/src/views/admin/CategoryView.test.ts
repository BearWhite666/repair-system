import { flushPromises, shallowMount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ElementPlus from 'element-plus'
import CategoryView from '@/views/admin/CategoryView.vue'
import AdminEmptyState from '@/components/AdminEmptyState.vue'
import { categoryApi } from '@/api/category'
import type { Category, CategoryPage } from '@/types/category'

vi.mock('@/api/category', () => ({
  categoryApi: { page: vi.fn(), create: vi.fn(), update: vi.fn(), status: vi.fn(), delete: vi.fn() },
}))
vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ user: { roles: ['ADMIN'] }, fetchMe: vi.fn(), logout: vi.fn() }),
}))
vi.mock('vue-router', () => ({ useRouter: () => ({ replace: vi.fn() }) }))

interface ViewState {
  rows: Category[]
  loadError: string
  changePage: (value: number) => void
  load: () => Promise<boolean>
}

function result(name: string): CategoryPage {
  return { items: [{ id: name, name } as Category], page: 1, size: 20, total: 40 }
}

describe('分类列表的请求竞态', () => {
  beforeEach(() => vi.clearAllMocks())
  it('快速翻页时较迟返回的旧页不会覆盖新页', async () => {
    let finishFirst!: (page: CategoryPage) => void
    vi.mocked(categoryApi.page)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finishFirst = resolve
        }),
      )
      .mockResolvedValueOnce(result('第二页'))
    const wrapper = shallowMount(CategoryView, { global: { plugins: [ElementPlus], stubs: { RouterLink: true } } })
    const state = wrapper.vm as unknown as ViewState
    state.changePage(2)
    await flushPromises()
    expect(state.rows[0]?.name).toBe('第二页')
    finishFirst(result('旧第一页'))
    await flushPromises()
    expect(state.rows[0]?.name).toBe('第二页')
    wrapper.unmount()
  })
  it('首次加载失败使用统一空态而不是警告长条', async () => {
    vi.mocked(categoryApi.page).mockRejectedValueOnce(new Error('服务暂不可用'))
    const wrapper = shallowMount(CategoryView, {
      global: { plugins: [ElementPlus], stubs: { RouterLink: true, AdminPage: { template: '<div><slot /></div>' } } },
    })
    await flushPromises()
    const state = wrapper.findComponent(AdminEmptyState)
    expect(state.exists()).toBe(true)
    expect(state.props()).toMatchObject({ error: true, icon: 'ph:cloud-slash', title: '服务暂不可用' })
    expect(wrapper.find('.bg-danger-bg').exists()).toBe(false)
    wrapper.unmount()
  })

  it('刷新失败时保留上次数据并展示服务端编号', async () => {
    vi.mocked(categoryApi.page).mockResolvedValueOnce(result('照明'))
    const wrapper = shallowMount(CategoryView, { global: { plugins: [ElementPlus], stubs: { RouterLink: true } } })
    await flushPromises()
    vi.mocked(categoryApi.page).mockRejectedValueOnce(
      Object.assign(new Error('服务暂不可用'), { code: 50001, traceId: 'trace-123' }),
    )
    const state = wrapper.vm as unknown as ViewState
    await state.load()
    expect(state.rows[0]?.name).toBe('照明')
    expect(state.loadError).toContain('trace-123')
    wrapper.unmount()
  })
})
