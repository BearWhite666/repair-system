import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import ElementPlus, { ElDialog, ElMessageBox, ElSelect } from 'element-plus'
import type { VNode } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { categoryApi } from '@/api/category'
import {
  faqApi,
  knowledgeApi,
  type DraftInput,
  type FaqDetail,
  type KbDetail,
  type KbItem,
  type KbVersion,
} from '@/api/knowledge'
import AdminKnowledgeView from './AdminKnowledgeView.vue'
import KnowledgeTransferDialog from './KnowledgeTransferDialog.vue'

vi.mock('@/api/category', () => ({
  categoryApi: { options: vi.fn() },
}))
vi.mock('@/api/knowledge', async (importOriginal) => {
  const api = await importOriginal<typeof import('@/api/knowledge')>()
  return {
    ...api,
    faqApi: { ...api.faqApi, detail: vi.fn(), feedback: vi.fn() },
    knowledgeApi: {
      ...api.knowledgeApi,
      page: vi.fn(),
      detail: vi.fn(),
      versions: vi.fn(),
      move: vi.fn(),
      save: vi.fn(),
    },
  }
})

const confirmed = 'confirm' as Awaited<ReturnType<typeof ElMessageBox.confirm>>

const published: KbVersion = {
  title: '宿舍桌面损坏',
  answer: '请联系维修人员处理，勿自行拆卸。\n报修时说明位置。',
  primaryCategoryId: '1',
  categoryIds: [],
  sortOrder: 0,
  keywords: [],
  actions: [],
  sourceReference: '维修记录',
  verificationNote: '已核对',
  tools: [],
  userDoable: false,
  approved: true,
  version: 2,
  createdAt: '2026-12-31T08:00:00Z',
  publishedAt: '2026-12-31T08:01:00Z',
}
const row: KbItem = {
  id: '10',
  kind: 'FAQ',
  status: 'PUBLISHED',
  revision: 2,
  activeVersion: 2,
  draftVersion: null,
  title: published.title,
  primaryCategoryId: published.primaryCategoryId,
  sortOrder: 0,
  updatedAt: published.createdAt,
}
const detail: KbDetail = { entry: row, published, draft: null }
function publicDetail(safe: boolean): FaqDetail {
  return {
    id: row.id,
    version: published.version,
    question: published.title,
    categoryId: row.primaryCategoryId,
    source: '维修记录',
    answer: safe ? published.answer : null,
    selfHelpAllowed: false,
    steps: safe ? [{ actionId: '20', version: 1, title: '确认位置', instruction: '从安全位置记录房间号。' }] : [],
    notice: null,
    reportSuggestion: {},
    feedbackContext: 'context',
  }
}

interface ViewState {
  page: number
  indexOpen: boolean
  detail?: KbDetail
  selectedRow?: KbItem
  previewAnswer: string
  previewTitle: string
  form: DraftInput & { answer: string }
  previewWarning: string
  startNew: () => void
  save: () => Promise<void>
  move: (operation: 'publish' | 'disable' | 'restore', sourceVersion?: number) => Promise<void>
  loadList: () => Promise<unknown>
  select: (row: KbItem) => Promise<void>
  openPreview: (version?: KbVersion) => Promise<void>
  closePreview: () => void
  startEdit: () => void
  cancelEditing: () => void
  selectedIds: string[]
  selectAll: (value: boolean) => void
  batchStatus: (operation: 'restore' | 'disable') => Promise<void>
  paginate: (page: number) => void
}

let view: VueWrapper | undefined
function open() {
  view = mount(AdminKnowledgeView, {
    global: {
      plugins: [ElementPlus],
      stubs: { KnowledgeOperations: true, KnowledgeTransferDialog: true, transition: true },
    },
  })
  return { view, state: view.vm as unknown as ViewState }
}
describe('知识库管理页真实交互回归', () => {
  beforeEach(() => {
    vi.resetAllMocks()
    vi.stubGlobal(
      'matchMedia',
      vi.fn(() => ({
        matches: false,
        addListener: vi.fn(),
        removeListener: vi.fn(),
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
      })),
    )
    vi.mocked(categoryApi.options).mockResolvedValue([])
    vi.mocked(knowledgeApi.page).mockResolvedValue({ items: [row], total: 1, page: 1, size: 20 })
    vi.mocked(knowledgeApi.detail).mockResolvedValue(detail)
    vi.mocked(knowledgeApi.versions).mockResolvedValue([published])
    vi.mocked(faqApi.detail).mockResolvedValue(publicDetail(true))
  })
  afterEach(() => {
    view?.unmount()
    view = undefined
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })
  it('直接查看全库索引同步，关闭后保留草稿输入', async () => {
    const { view, state } = open()
    await flushPromises()
    expect(view.text()).not.toMatch(/检索运行|检索反馈|导出统计/)
    state.startNew()
    state.form.answer = '未保存的回答'
    await flushPromises()
    await view
      .findAll('button')
      .find((item) => item.text() === '索引同步')!
      .trigger('click')
    await flushPromises()
    const dialog = view.findAllComponents(ElDialog).find((item) => item.props('title') === '索引同步')!
    expect(dialog.props('modelValue')).toBe(true)
    dialog.vm.$emit('update:modelValue', false)
    await flushPromises()
    expect(state.indexOpen).toBe(false)
    expect(state.form.answer).toBe('未保存的回答')
  })
  it('正式预览每次实时读取公开数据，且不记录阅读反馈', async () => {
    const { state } = open()
    await flushPromises()
    await state.select(row)
    await flushPromises()
    expect(faqApi.detail).toHaveBeenCalledTimes(1)
    await state.openPreview(published)
    expect(faqApi.detail).toHaveBeenCalledTimes(2)
    expect(state.previewAnswer).toBe(published.answer)
    state.closePreview()
    vi.mocked(faqApi.detail).mockResolvedValueOnce(publicDetail(false))
    await state.openPreview(published)
    expect(faqApi.detail).toHaveBeenCalledTimes(3)
    expect(state.previewTitle).toBe('当前发布内容预览')
    expect(state.previewAnswer).toBe('')
    expect(faqApi.feedback).not.toHaveBeenCalled()
  })
  it('当前页超过新的末页时自动回落并重查', async () => {
    const { state } = open()
    await flushPromises()
    vi.mocked(knowledgeApi.page)
      .mockResolvedValueOnce({ items: [], page: 2, size: 20, total: 20 })
      .mockResolvedValueOnce({ items: [row], page: 1, size: 20, total: 20 })
    state.page = 2
    await state.loadList()
    expect(state.page).toBe(1)
    expect(
      vi
        .mocked(knowledgeApi.page)
        .mock.calls.slice(-2)
        .map(([, params]) => params.page),
    ).toEqual([2, 1])
  })
  it('导入后重读选中条目的修订，当前筛选不再包含时清除选择', async () => {
    const { view, state } = open()
    await flushPromises()
    await state.select(row)
    await flushPromises()
    vi.mocked(knowledgeApi.detail).mockResolvedValueOnce({ ...detail, entry: { ...row, revision: 3 } })
    view.getComponent(KnowledgeTransferDialog).vm.$emit('imported')
    await flushPromises()
    expect(state.detail?.entry.revision).toBe(3)
    vi.mocked(knowledgeApi.page).mockResolvedValueOnce({ items: [], total: 0, page: 1, size: 20 })
    view.getComponent(KnowledgeTransferDialog).vm.$emit('imported')
    await flushPromises()
    expect(state.detail).toBeUndefined()
    expect(state.selectedRow).toBeUndefined()
  })
  it('停用旧 FAQ 没有正文时保留真实空态，不用历史步骤拼接答案', async () => {
    const { view, state } = open()
    await flushPromises()
    const disabled: KbItem = { ...row, status: 'DISABLED', activeVersion: null }
    const history: KbVersion = {
      ...published,
      answer: null,
      actions: [{ actionId: '20', version: 2 }],
      steps: [{ kind: 'LEGACY', actionId: '20', version: 2 }],
    }
    vi.mocked(knowledgeApi.detail).mockResolvedValueOnce({ entry: disabled, published: null, draft: null })
    vi.mocked(knowledgeApi.versions).mockResolvedValueOnce([history])
    await state.select(disabled)
    await flushPromises()
    expect(view.text()).toContain('暂无解决说明，可提交报修')
    expect(view.text()).not.toContain('自查步骤')
    await state.openPreview(history)
    expect(state.previewTitle).toBe('历史版本预览')
    expect(state.previewAnswer).toBe('')
    state.closePreview()
    state.startEdit()
    await flushPromises()
    expect(state.form.answer).toBe('')
    expect(knowledgeApi.detail).toHaveBeenCalledExactlyOnceWith('faqs', disabled.id, expect.any(AbortSignal))
    state.cancelEditing()
  })
  it('新建问题输入纯文本换行正文，草稿仅保存 FAQ 字段，不创建步骤', async () => {
    const { view, state } = open()
    await flushPromises()
    state.startNew()
    await flushPromises()
    expect(view.text()).not.toContain('自查步骤')
    state.form.title = '宿舍桌面损坏'
    state.form.primaryCategoryId = '1'
    state.form.sourceReference = '维修记录'
    state.form.verificationNote = '已核对'
    await view.get('textarea[aria-label="解决说明"]').setValue('请联系维修人员。\n不要自行拆卸。')
    const answer = '请联系维修人员。\n不要自行拆卸。'
    expect(state.form.answer).toBe(answer)
    await state.openPreview()
    expect(state.previewWarning).toBe('草稿尚未核验。')
    expect(state.previewAnswer).toBe(answer)
    state.closePreview()
    vi.mocked(knowledgeApi.save).mockResolvedValueOnce(detail)
    await state.save()
    expect(knowledgeApi.save).toHaveBeenCalledTimes(1)
    const [kind, payload] = vi.mocked(knowledgeApi.save).mock.calls[0]!
    expect(kind).toBe('faqs')
    expect(payload.answer).toBe(answer)
    expect(payload).not.toHaveProperty('actions')
    expect(payload).not.toHaveProperty('steps')
    expect(knowledgeApi.move).not.toHaveBeenCalled()
  })
  it('核验标记仅在内容实际编辑后取消，打开已有稿件不会误取消', async () => {
    const { view, state } = open()
    await flushPromises()
    await state.select(row)
    await flushPromises()
    state.startEdit()
    await flushPromises()
    expect(state.form.approved).toBe(true)
    const fields = [
      ['问题标题', 'input', '新问题'],
      ['关键词', 'input', '新关键词'],
      ['内部来源', 'input', '新来源'],
      ['核验说明', 'textarea', '新核验说明'],
      ['解决说明', 'textarea', '新正文'],
    ] as const
    for (const [label, selector, value] of fields) {
      state.form.approved = true
      await view.vm.$nextTick()
      const field = view.findAll('.el-form-item').find((item) => item.text().includes(label))!
      await field.get(selector).setValue(value)
      expect(state.form.approved, label).toBe(false)
    }
    state.form.approved = true
    const categoryField = view.findAll('.el-form-item').find((item) => item.text().includes('主要故障分类'))!
    categoryField.getComponent(ElSelect).vm.$emit('update:modelValue', '2')
    categoryField.getComponent(ElSelect).vm.$emit('change', '2')
    await view.vm.$nextTick()
    expect(state.form.approved).toBe(false)
  })
  it('Unicode 正文超过 2000 不保存，旧空正文草稿不发布', async () => {
    const { state } = open()
    await flushPromises()
    state.startNew()
    state.form.title = '问题'
    state.form.primaryCategoryId = '1'
    state.form.sourceReference = '维修记录'
    state.form.verificationNote = '已核对'
    state.form.answer = '😀'.repeat(2001)
    await state.save()
    expect(knowledgeApi.save).not.toHaveBeenCalled()
    state.form.answer = ''
    const empty: KbDetail = {
      entry: { ...row, status: 'DRAFT', activeVersion: null, draftVersion: 2 },
      published: null,
      draft: { ...published, answer: null },
    }
    vi.mocked(knowledgeApi.save).mockResolvedValueOnce(empty)
    await state.save()
    expect(vi.mocked(knowledgeApi.save).mock.calls[0]?.[1].answer).toBeNull()
    await state.move('publish')
    expect(knowledgeApi.move).not.toHaveBeenCalled()
  })
  it('批量启用只恢复最新曾发布版本，混合状态及部分失败逐项反馈', async () => {
    const disabled: KbItem = {
      ...row,
      id: '11',
      title: '可恢复条目',
      status: 'DISABLED',
      activeVersion: null,
      draftVersion: 9,
    }
    const rejected: KbItem = { ...disabled, id: '12', title: '安全校验失败条目' }
    const stale: KbItem = { ...disabled, id: '13', title: '并发修改条目' }
    const draft: KbItem = { ...row, id: '14', status: 'DRAFT', activeVersion: null }
    const items = [row, disabled, rejected, stale, draft]
    vi.mocked(knowledgeApi.page).mockResolvedValue({ items, page: 1, size: 20, total: items.length })
    vi.mocked(knowledgeApi.detail).mockImplementation(async (_kind, id) => ({
      entry: { ...items.find((item) => item.id === id)!, ...(id === stale.id ? { revision: 3 } : {}) },
      published: null,
      draft: null,
    }))
    vi.mocked(knowledgeApi.versions).mockResolvedValue([
      { ...published, version: 9, publishedAt: null, approved: false },
      { ...published, version: 1 },
      { ...published, version: 5 },
    ])
    vi.mocked(knowledgeApi.move).mockResolvedValueOnce(detail).mockRejectedValueOnce(new Error('引用动作已变化'))
    const confirm = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue(confirmed)
    const alert = vi.spyOn(ElMessageBox, 'alert').mockResolvedValue(confirmed)
    const { view, state } = open()
    await flushPromises()
    const list = view.get('section[aria-labelledby="kb-list-title"]')
    await list.get('input[type="checkbox"]').setValue(true)
    expect(view.get('button.enable').text()).toContain('3')
    expect(view.get('button.disable').text()).toContain('1')
    await view.get('button.enable').trigger('click')
    await flushPromises()
    expect(confirm.mock.calls[0]?.[0]).toContain('跳过 2 项')
    expect(knowledgeApi.versions).toHaveBeenCalledTimes(2)
    expect(knowledgeApi.move).toHaveBeenCalledTimes(2)
    expect(knowledgeApi.move).toHaveBeenNthCalledWith(1, 'faqs', disabled, 'restore', 5)
    expect(knowledgeApi.move).toHaveBeenNthCalledWith(2, 'faqs', rejected, 'restore', 5)
    expect(alert).toHaveBeenCalledTimes(1)
    const result = alert.mock.calls[0]?.[0] as VNode
    const [summary, failed] = result.children as VNode[]
    expect(summary?.children).toContain('成功 1 项，失败 2 项')
    expect((failed?.children as VNode[]).map((node) => node.children)).toEqual([
      '安全校验失败条目（#12）：引用动作已变化',
      '并发修改条目（#13）：状态或版本已更新，请重新选择',
    ])
    expect(state.selectedIds).toEqual([])
  })
  it('常见问题批量停用仅已发布项，确认取消与切换分页不误操作', async () => {
    const active: KbItem = { ...row }
    const disabled: KbItem = { ...active, id: '11', status: 'DISABLED', activeVersion: null }
    const items = [active, disabled]
    vi.mocked(knowledgeApi.page).mockResolvedValue({ items, page: 1, size: 20, total: 21 })
    vi.mocked(knowledgeApi.detail).mockResolvedValue({ entry: active, published, draft: null })
    vi.mocked(knowledgeApi.move).mockResolvedValue(detail)
    const confirm = vi.spyOn(ElMessageBox, 'confirm').mockRejectedValueOnce('cancel').mockResolvedValue(confirmed)
    const { view, state } = open()
    await flushPromises()
    state.selectAll(true)
    await state.batchStatus('disable')
    expect(knowledgeApi.move).not.toHaveBeenCalled()
    await state.batchStatus('disable')
    expect(knowledgeApi.move).toHaveBeenCalledExactlyOnceWith('faqs', active, 'disable', undefined)
    expect(knowledgeApi.versions).not.toHaveBeenCalled()
    state.selectAll(true)
    await view.vm.$nextTick()
    expect(view.find('button.disable').exists()).toBe(true)
    vi.mocked(knowledgeApi.page).mockResolvedValueOnce({ items: [disabled], page: 2, size: 20, total: 21 })
    state.paginate(2)
    await flushPromises()
    expect(state.selectedIds).toEqual([])
    expect(view.find('button.disable').exists()).toBe(false)
    await state.batchStatus('disable')
    expect(confirm).toHaveBeenCalledTimes(2)
    expect(knowledgeApi.move).toHaveBeenCalledTimes(1)
  })
})
