import { beforeEach, describe, expect, it, vi } from 'vitest'
import { categoryApi } from '@/api/category'
import http from '@/api/http'
import type { Category } from '@/types/category'

vi.mock('@/api/http', () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), delete: vi.fn() },
}))
const row = { id: '9007199254740993', version: 4 } as Category

describe('category API', () => {
  beforeEach(() => vi.clearAllMocks())
  it('编辑保留字符串 ID 和原版本，避免覆盖状态', async () => {
    vi.mocked(http.put).mockResolvedValue({ data: { data: row } })
    await categoryApi.update(row, { name: '网络', description: null, sortOrder: -1, status: 'DISABLED' })
    expect(http.put).toHaveBeenCalledWith('/admin/categories/9007199254740993', {
      name: '网络',
      description: null,
      sortOrder: -1,
      version: 4,
    })
  })
  it('204 状态变更和删除不尝试解包 JSON', async () => {
    vi.mocked(http.patch).mockResolvedValue({ status: 204 })
    vi.mocked(http.delete).mockResolvedValue({ status: 204 })
    await categoryApi.status(row, 'DISABLED')
    await categoryApi.delete(row)
    expect(http.patch).toHaveBeenCalledWith('/admin/categories/9007199254740993/status', {
      status: 'DISABLED',
      version: 4,
    })
    expect(http.delete).toHaveBeenCalledWith('/admin/categories/9007199254740993', { params: { version: 4 } })
  })
})
