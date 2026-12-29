import { flushPromises, shallowMount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readSlaPolicy, saveSlaPolicy } from '@/api/dispatch'
import DispatchSlaPolicy from './DispatchSlaPolicy.vue'

vi.mock('@/api/dispatch', () => ({ readSlaPolicy: vi.fn(), saveSlaPolicy: vi.fn() }))

function setup() {
  const wrapper = shallowMount(DispatchSlaPolicy, { global: { plugins: [ElementPlus] } })
  const state = wrapper.vm as unknown as {
    available: boolean
    selected: boolean
    loadError: string
    saveError: string
    show: () => void
    save: () => Promise<void>
  }
  return { wrapper, state }
}

const off = { autoReassign: false, effectiveFrom: null, version: 2 }
const on = { autoReassign: true, effectiveFrom: '2026-12-29T00:00:00Z', version: 3 }

describe('管理员超时策略', () => {
  beforeEach(() => vi.resetAllMocks())

  it('进入后读取，切换后仅在明确保存时写入当前版本；冲突后重新读取，不覆盖对方设置', async () => {
    vi.mocked(readSlaPolicy).mockResolvedValueOnce(off).mockResolvedValueOnce(off).mockResolvedValueOnce(on)
    vi.mocked(saveSlaPolicy).mockRejectedValueOnce({ status: 409, reason: 'SLA_POLICY_CHANGED' })
    const { wrapper, state } = setup()
    await flushPromises()
    expect(state.available).toBe(true)
    state.show()
    await flushPromises()
    state.selected = true
    expect(saveSlaPolicy).not.toHaveBeenCalled()
    await state.save()
    expect(saveSlaPolicy).toHaveBeenCalledExactlyOnceWith(true, 2)
    expect(readSlaPolicy).toHaveBeenCalledTimes(3)
    expect(state.selected).toBe(true)
    expect(state.saveError).toContain('策略已被更新')
    await state.save()
    expect(saveSlaPolicy).toHaveBeenCalledTimes(1)
    wrapper.unmount()
  })

  it.each([403, 404])('权限不足或旧服务 %s 不展示设置控制', async (status) => {
    vi.mocked(readSlaPolicy).mockRejectedValueOnce({ status })
    const { wrapper, state } = setup()
    await flushPromises()
    expect(state.available).toBe(false)
    expect(saveSlaPolicy).not.toHaveBeenCalled()
    wrapper.unmount()
  })

  it('读取暂时失败仍有重试入口，不允许用未知版本保存', async () => {
    vi.mocked(readSlaPolicy).mockRejectedValue({ status: 503 })
    const { wrapper, state } = setup()
    await flushPromises()
    expect(state.available).toBe(true)
    expect(state.loadError).toContain('请重试')
    await state.save()
    expect(saveSlaPolicy).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
