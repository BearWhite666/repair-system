import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { knowledgeApi } from '@/api/knowledge'
import AdminFileUpload from '@/components/AdminFileUpload.vue'
import KnowledgeTransferDialog from './KnowledgeTransferDialog.vue'

vi.mock('@/api/knowledge', () => ({ knowledgeApi: { importFile: vi.fn() } }))

function view() {
  return mount(KnowledgeTransferDialog, {
    props: { kind: 'faqs', modelValue: true },
    global: { plugins: [ElementPlus], stubs: { teleport: true } },
  })
}

describe('知识库草稿导入', () => {
  beforeEach(() => vi.resetAllMocks())

  it('用共用上传控件提交 Markdown，并显示部分成功和行级错误', async () => {
    vi.mocked(knowledgeApi.importFile).mockResolvedValue({
      total: 2,
      saved: 1,
      issues: [{ row: 3, field: 'record', message: '分类不存在' }],
    })
    const dialog = view()
    await flushPromises()
    const upload = dialog.getComponent(AdminFileUpload)
    const file = new File(['title: 宿舍桌面损坏\nanswer: 请联系维修人员处理。'], 'faq.md', {
      type: 'text/markdown',
    })
    Object.defineProperty(upload.get('input').element, 'files', { configurable: true, value: [file] })
    await upload.get('input').trigger('change')
    expect(dialog.text()).toContain('faq.md')
    expect(dialog.text()).not.toContain('自查步骤')
    await dialog.get('form').trigger('submit')
    await flushPromises()
    expect(knowledgeApi.importFile).toHaveBeenCalledExactlyOnceWith('faqs', file)
    expect(dialog.emitted('imported')).toHaveLength(1)
    expect(dialog.text()).toContain('已保存 1 / 2 条草稿')
    expect(dialog.text()).toContain('第 3 行')
    expect(dialog.text()).toContain('分类不存在')
    expect(dialog.find('input[type="file"]').exists()).toBe(false)
    dialog.unmount()
  })

  it('只接受非空且不超过 2 MiB 的 CSV 或 Markdown 文件', async () => {
    const dialog = view()
    await flushPromises()
    const upload = dialog.getComponent(AdminFileUpload)
    upload.vm.$emit('select', new File(['content'], 'bad.xlsx'))
    await flushPromises()
    expect(dialog.get('[role="alert"]').text()).toContain('不超过 2 MiB')
    await dialog.get('form').trigger('submit')
    expect(knowledgeApi.importFile).not.toHaveBeenCalled()
    dialog.unmount()
  })
})
