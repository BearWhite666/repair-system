import { describe, expect, it, vi } from 'vitest'
import http from './http'
import { dashboardPerformance } from './dashboard'
import type { PerformanceRow } from './assessment'

vi.mock('./http', () => ({ default: { get: vi.fn() } }))

describe('看板和维修工考核共用权威绩效接口', () => {
  it('保留上海日期与所有过滤条件，通过考核 API 原样接收真实样本和空值', async () => {
    const row: PerformanceRow = {
      workerId: '42',
      workerName: '示例维修工',
      employeeNo: '0042',
      assignedCount: 10,
      completedCount: 8,
      slaSampleCount: 8,
      overdueCount: 2,
      overdueRate: 25,
      reworkCount: 1,
      reworkRate: 12.5,
      reviewCount: 0,
      satisfaction: null,
      timedRounds: 0,
      avgProcessingHours: null,
      score: null,
    }
    const page = { items: [row], total: 11, page: 2, pageSize: 10 }
    vi.mocked(http.get).mockResolvedValueOnce({ data: { code: 0, data: page } })
    const params = {
      from: '2026-12-01',
      to: '2026-12-31',
      categoryId: '9',
      buildingCode: 'LIB',
      workerId: '42',
    }
    const signal = new AbortController().signal
    expect(await dashboardPerformance(params, 2, signal)).toEqual(page)
    expect(http.get).toHaveBeenCalledTimes(1)
    expect(http.get).toHaveBeenCalledWith('/admin/assessment/performance', {
      params: { ...params, page: 2, pageSize: 10 },
      signal,
    })
  })
})
