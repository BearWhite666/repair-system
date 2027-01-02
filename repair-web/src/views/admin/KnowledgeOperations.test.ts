import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { describe, expect, it, vi } from 'vitest'
import { knowledgeApi, type KbIndexItem } from '@/api/knowledge'
import KnowledgeOperations from './KnowledgeOperations.vue'

vi.mock('@/api/knowledge', () => ({
  knowledgeApi: { index: vi.fn(), rebuild: vi.fn() },
}))

describe('知识库索引同步', () => {
  it('按需查询索引任务，并将真实编号用于重试', async () => {
    vi.clearAllMocks()
    const failed: KbIndexItem = {
      jobId: '8',
      entryId: '15',
      targetRevision: 3,
      operation: 'UPSERT',
      status: 'FAILED',
      attempts: 3,
      errorCode: 'INDEX_OFFLINE',
      updatedAt: '2027-01-01T08:00:00Z',
    }
    const pending = { ...failed, status: 'PENDING', errorCode: null, attempts: 0 }
    vi.mocked(knowledgeApi.index)
      .mockResolvedValueOnce({ items: [failed], total: 1, page: 1, size: 8 })
      .mockResolvedValueOnce({ items: [pending], total: 1, page: 1, size: 8 })
    vi.mocked(knowledgeApi.rebuild).mockResolvedValueOnce(pending)
    const view = mount(KnowledgeOperations, { props: { active: false }, global: { plugins: [ElementPlus] } })
    await flushPromises()
    expect(knowledgeApi.index).not.toHaveBeenCalled()
    await view.setProps({ active: true })
    await flushPromises()
    expect(knowledgeApi.index).toHaveBeenCalledWith(1, 8, expect.any(AbortSignal))
    expect(view.text()).toContain('知识条目 #15')
    expect(view.text()).not.toContain('INDEX_OFFLINE')
    await view.get('[aria-label="查看知识条目 #15详情"]').trigger('click')
    expect(view.text()).toContain('INDEX_OFFLINE')
    await view
      .findAll('button')
      .find((button) => button.text() === '重试同步')!
      .trigger('click')
    await flushPromises()
    expect(knowledgeApi.rebuild).toHaveBeenCalledExactlyOnceWith('15')
    expect(knowledgeApi.index).toHaveBeenCalledTimes(2)
    expect(view.text()).toContain('待同步')
    expect(view.text()).not.toContain('重试同步')
    view.unmount()
  })
})
