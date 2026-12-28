# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: dispatch.spec.ts >> 管理员调度队列与配置 768
- Location: e2e\dispatch.spec.ts:94:3

# Error details

```
Error: page.evaluate: Execution context was destroyed, most likely because of a navigation
```

# Test source

```ts
  1   | import { test, expect } from '@playwright/test'
  2   | import type { Page } from '@playwright/test'
  3   | import { writeFile } from 'node:fs/promises'
  4   | import { resolve } from 'node:path'
  5   | 
  6   | const assignment = {
  7   |   id: '10',
  8   |   title: '教学楼走廊漏水',
  9   |   ticketNo: 'RP-001',
  10  |   category: '水电',
  11  |   building: '教学楼 A 栋',
  12  |   priority: 'HIGH',
  13  |   reason: 'WAITING',
  14  |   version: 0,
  15  | }
  16  | const otherTickets = [
  17  |   {
  18  |     ...assignment,
  19  |     id: '11',
  20  |     title: '图书馆照明闪烁',
  21  |     building: '图书馆三层',
  22  |     category: '照明',
  23  |     priority: 'NORMAL',
  24  |     reason: 'NO_CANDIDATE',
  25  |   },
  26  |   { ...assignment, id: '12', title: '宿舍门锁卡住', building: '松园 B 栋', category: '门窗', priority: 'NORMAL' },
  27  |   { ...assignment, id: '13', title: '洗手池下水慢', building: '实验楼', priority: 'NORMAL' },
  28  | ]
  29  | const directory = [
  30  |   { id: '11', label: '水电' },
  31  |   { id: '12', label: '照明' },
  32  |   { id: '13', label: '网络' },
  33  |   { id: '14', label: '家具' },
  34  |   ...Array.from({ length: 40 }, (_, i) => ({ id: String(1000 + i), label: '其他技能 ' + (i + 1) })),
  35  | ]
  36  | const buildings = [
  37  |   {
  38  |     id: 'A',
  39  |     label: '北校区 / 教学楼 A 栋',
  40  |     buildingCode: 'A',
  41  |     campusName: '北校区',
  42  |     zoneName: '',
  43  |     buildingName: '教学楼 A 栋',
  44  |   },
  45  | ]
  46  | const worker = { id: '21', name: '周明远', active: true, onDuty: true, version: 0, maxLoad: 5 }
  47  | const roster = [
  48  |   worker,
  49  |   { ...worker, id: '22', name: '林知夏', onDuty: false, maxLoad: 3 },
  50  |   { ...worker, id: '23', name: '沈嘉宁', maxLoad: 4 },
  51  |   { ...worker, id: '24', name: '陈予安', onDuty: false, maxLoad: 4 },
  52  |   { ...worker, id: '25', name: '许文清', onDuty: false, version: -1 },
  53  |   { ...worker, id: '26', name: '江闻博', onDuty: false, maxLoad: 6 },
  54  |   { ...worker, id: '27', name: '李思齐', onDuty: false, maxLoad: 4 },
  55  |   { ...worker, id: '28', name: '宋雨桐', active: false, onDuty: false, version: -1 },
  56  | ]
  57  | const ranked = [
  58  |   {
  59  |     workerId: '21',
  60  |     name: worker.name,
  61  |     score: 90,
  62  |     load: 1,
  63  |     maxLoad: 5,
  64  |     buildingMatch: true,
  65  |     historicalRating: '',
  66  |     capacityPoints: 16,
  67  |     ratingPoints: 9,
  68  |   },
  69  |   {
  70  |     workerId: '22',
  71  |     name: '林清禾',
  72  |     score: 69,
  73  |     load: 0,
  74  |     maxLoad: 5,
  75  |     buildingMatch: false,
  76  |     historicalRating: '',
  77  |     capacityPoints: 20,
  78  |     ratingPoints: 9,
  79  |   },
  80  | ]
  81  | 
  82  | async function shot(page: Page, label: string, width: number) {
> 83  |   expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
      |                     ^ Error: page.evaluate: Execution context was destroyed, most likely because of a navigation
  84  |   const target = process.env.DISPATCH_SHOTS
  85  |   if (target)
  86  |     await page.screenshot({
  87  |       path: resolve(target, label + '-' + width + '.png'),
  88  |       fullPage: true,
  89  |       animations: 'disabled',
  90  |     })
  91  | }
  92  | 
  93  | for (const width of [1440, 768, 390, 320]) {
  94  |   test('管理员调度队列与配置 ' + width, async ({ page }) => {
  95  |     await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
  96  |     await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-fixture'))
  97  |     let assigned = false
  98  |     let saved = false
  99  |     let verifyPaging = false
  100 |     let noCandidate = true
  101 |     await page.route(
  102 |       (url) => url.pathname.startsWith('/api/'),
  103 |       async (route) => {
  104 |         const url = new URL(route.request().url())
  105 |         const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
  106 |         const path = url.pathname
  107 |         if (path === '/api/auth/me')
  108 |           return ok({
  109 |             id: '90',
  110 |             roles: ['ADMIN'],
  111 |             permissions: [],
  112 |             displayName: '调度管理员',
  113 |             mustChangePassword: false,
  114 |           })
  115 |         if (path === '/api/admin/users') return ok({ items: [], total: 0, page: 1, size: 15 })
  116 |         if (path === '/api/admin/users/numbering-options') return ok([])
  117 |         if (path === '/api/notifications') return ok({ items: [], unread: 0 })
  118 |         if (path === '/api/admin/users/imports') return ok({ items: [], total: 0 })
  119 |         if (path === '/api/admin/dispatch/history')
  120 |           return ok(
  121 |             assigned
  122 |               ? [
  123 |                   {
  124 |                     ticketId: '10',
  125 |                     ticketNo: 'RP-001',
  126 |                     title: assignment.title,
  127 |                     workerName: worker.name,
  128 |                     mode: 'MANUAL',
  129 |                     score: 90,
  130 |                     reason: '技能匹配',
  131 |                     createdAt: '2026-12-20T05:00:00Z',
  132 |                   },
  133 |                 ]
  134 |               : [],
  135 |           )
  136 |         if (path === '/api/admin/dispatch/workers') {
  137 |           const all = verifyPaging
  138 |             ? [
  139 |                 ...roster,
  140 |                 ...Array.from({ length: 23 }, (_, i) => ({
  141 |                   ...worker,
  142 |                   id: String(100 + i),
  143 |                   name: '维修人员 ' + (i + 1),
  144 |                 })),
  145 |               ]
  146 |             : roster
  147 |           const size = Number(url.searchParams.get('size') ?? 30)
  148 |           const page = Number(url.searchParams.get('page') ?? 1)
  149 |           return ok({
  150 |             items: all.slice((page - 1) * size, page * size),
  151 |             total: all.length,
  152 |             page,
  153 |             size,
  154 |             categories: directory,
  155 |             buildings,
  156 |           })
  157 |         }
  158 |         if (path === '/api/admin/dispatch/workers/21') {
  159 |           if (route.request().method() === 'PUT') {
  160 |             expect(route.request().postDataJSON()).toEqual({
  161 |               version: 0,
  162 |               maxLoad: 5,
  163 |               categoryIds: ['12', '13', '14', '11'],
  164 |               buildingCodes: ['A'],
  165 |             })
  166 |             saved = true
  167 |           }
  168 |           return ok({
  169 |             version: 0,
  170 |             maxLoad: 5,
  171 |             categoryIds: width === 1440 ? ['12', '13', '14', '999'] : ['12', '13', '14'],
  172 |             buildingCodes: ['A'],
  173 |           })
  174 |         }
  175 |         if (path === '/api/admin/dispatch/queue')
  176 |           return ok({
  177 |             items: assigned
  178 |               ? []
  179 |               : [{ ...assignment, reason: noCandidate ? 'NO_CANDIDATE' : 'WAITING' }, ...otherTickets],
  180 |             total: assigned ? 0 : 4,
  181 |             page: 1,
  182 |             size: 15,
  183 |           })
```