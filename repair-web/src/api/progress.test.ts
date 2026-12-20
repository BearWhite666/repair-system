import { expect, it } from 'vitest'
import { dateRange, titleOf, type Order } from './progress'
it('按本地自然日生成左闭右开区间', () => {
  const d = dateRange('2026-12-31')
  expect(d.from).toBe(new Date(2026, 11, 31).toISOString())
  expect(d.to).toBe(new Date(2027, 0, 1).toISOString())
  expect(dateRange('')).toEqual({})
})
it('空标题使用分类', () => expect(titleOf({ categoryName: '照明', title: ' ' } as Order)).toBe('照明报修'))
