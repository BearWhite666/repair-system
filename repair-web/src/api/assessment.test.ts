import { describe, expect, it } from 'vitest'
import { monthRange, shanghaiMonth } from './assessment'

describe('维修工考核日历', () => {
  it('上海午夜跨月，不受浏览器时区影响', () => {
    expect(shanghaiMonth(new Date('2026-12-31T15:59:59Z'))).toBe('2026-12')
    expect(shanghaiMonth(new Date('2026-12-31T16:00:00Z'))).toBe('2027-01')
  })

  it('接口末日包含，正确处理闰年、跨年以及无效月份', () => {
    expect(monthRange('2028-02')).toEqual({ from: '2028-02-01', to: '2028-02-29' })
    expect(monthRange('2026-12')).toEqual({ from: '2026-12-01', to: '2026-12-31' })
    expect(monthRange('2026-13')).toBeNull()
    expect(monthRange('')).toBeNull()
  })
})
