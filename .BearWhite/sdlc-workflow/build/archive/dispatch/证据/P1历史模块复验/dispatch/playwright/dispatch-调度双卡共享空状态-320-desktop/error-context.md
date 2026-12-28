# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: dispatch.spec.ts >> 调度双卡共享空状态 320
- Location: e2e\dispatch.spec.ts:577:3

# Error details

```
Error: expect(locator).toHaveText(expected) failed

Locator: getByRole('region', { name: '派单详情' }).getByRole('status').filter({ hasText: '该工单已不在当前待派队列' })
Expected: "该工单已不在当前待派队列"
Timeout: 5000ms
Error: element(s) not found

Call log:
  - Expect "toHaveText" getByRole('region', { name: '派单详情' }).getByRole('status').filter({ hasText: '该工单已不在当前待派队列' }) with timeout 5000ms
  - waiting for getByRole('region', { name: '派单详情' }).getByRole('status').filter({ hasText: '该工单已不在当前待派队列' })

```

```yaml
- tabpanel "待派单 0 ，共 0 单":
  - region "派单详情":
    - button "返回待派单"
    - heading "派单给维修工" [level=1]
    - alert: 该工单已不可查看或不在待派队列。
```

# Test source

```ts
  540 |       },
  541 |     )
  542 |     await page.goto('/admin/dispatch/workers')
  543 |     for (const name of ['周明远', '林知夏', '沈嘉宁', '宋雨桐'])
  544 |       await page.getByRole('checkbox', { name: '选择' + name }).check()
  545 |     await expect(page.getByText('已停用账号不参与覆盖')).toBeVisible()
  546 |     await page.getByRole('button', { name: '批量编辑' }).click()
  547 |     const modal = page.getByRole('dialog', { name: '批量覆盖派单配置' })
  548 |     await expect(modal.getByText('本页 3 位维修工')).toBeVisible()
  549 |     const limit = modal.getByRole('spinbutton', { name: '接单上限' })
  550 |     await expect(limit).toHaveValue('')
  551 |     await modal.getByRole('button', { name: '核对覆盖内容' }).click()
  552 |     await expect(modal.getByRole('region', { name: '覆盖范围' })).toHaveCount(0)
  553 |     await limit.fill('4')
  554 |     await modal.getByRole('button', { name: '核对覆盖内容' }).click()
  555 |     await expect(modal.getByText('清空原有技能')).toBeVisible()
  556 |     await expect(modal.getByText('清空原有楼栋')).toBeVisible()
  557 |     await expect(modal.getByText('周明远、林知夏、沈嘉宁')).toBeVisible()
  558 |     expect(writes).toEqual([])
  559 |     await shot(page, 'worker-batch-review', width)
  560 |     await modal.getByRole('button', { name: '返回修改' }).click()
  561 |     await expect(limit).toHaveValue('4')
  562 |     expect(reads).toEqual([])
  563 |     await modal.getByRole('button', { name: '核对覆盖内容' }).click()
  564 |     await modal.getByRole('button', { name: '确认覆盖' }).click()
  565 |     await expect(modal.getByText('已覆盖 1 人 · 无变化 1 人 · 失败 1 人')).toBeVisible()
  566 |     await expect(modal.getByText('配置已变化，请重新核对后再编辑。')).toBeVisible()
  567 |     expect(writes).toEqual([{ id: '21', body: { version: 0, maxLoad: 4, categoryIds: [], buildingCodes: [] } }])
  568 |     expect(reads.sort()).toEqual(['21', '22', '23'])
  569 |     await shot(page, 'worker-batch-result', width)
  570 |     await modal.getByRole('button', { name: '完成' }).click()
  571 |     await expect(page.getByRole('checkbox', { name: '选择沈嘉宁' })).toBeChecked()
  572 |     await expect(page.getByRole('checkbox', { name: '选择周明远' })).not.toBeChecked()
  573 |   })
  574 | }
  575 | 
  576 | for (const width of [1440, 390, 320]) {
  577 |   test('调度双卡共享空状态 ' + width, async ({ page }, testInfo) => {
  578 |     await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
  579 |     await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-empty-fixture'))
  580 |     let failure = false
  581 |     let filtered = false
  582 |     await page.route(
  583 |       (url) => url.pathname.startsWith('/api/'),
  584 |       async (route) => {
  585 |         const url = new URL(route.request().url())
  586 |         const path = url.pathname
  587 |         const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
  588 |         if (path === '/api/auth/me')
  589 |           return ok({
  590 |             id: '90',
  591 |             roles: ['ADMIN'],
  592 |             permissions: [],
  593 |             displayName: '系统管理员',
  594 |             mustChangePassword: false,
  595 |           })
  596 |         if (path === '/api/emergencies/capability')
  597 |           return ok({
  598 |             mode: 'PRODUCTION',
  599 |             available: true,
  600 |             canManage: true,
  601 |             canDuty: false,
  602 |             canReport: false,
  603 |             manualReview: true,
  604 |           })
  605 |         if (path === '/api/admin/emergencies/notifications' || path === '/api/notifications')
  606 |           return ok({ items: [], unread: 0 })
  607 |         if (path === '/api/admin/dispatch/workers')
  608 |           return ok({ items: [], total: 0, page: 1, size: 10, categories: directory, buildings })
  609 |         if (path === '/api/admin/dispatch/queue') {
  610 |           filtered = !!url.searchParams.get('categoryId')
  611 |           if (failure) return route.fulfill({ status: 500, json: { code: 50001, message: '读取失败' } })
  612 |           return ok({ items: [], total: 0, page: 1, size: 15 })
  613 |         }
  614 |         return route.abort()
  615 |       },
  616 |     )
  617 |     await page.goto('/admin/dispatch')
  618 |     const left = page.getByRole('region', { name: '待派单工单' })
  619 |     let headerGap: number | undefined
  620 |     if (width === 320) {
  621 |       const theme = page.getByRole('button', { name: /切换到[暗亮]色/ })
  622 |       const label = page.locator('header').filter({ has: theme }).getByText('系统管理', { exact: true })
  623 |       const icon = theme.locator('svg')
  624 |       await expect(label).toBeVisible()
  625 |       await expect(icon).toBeVisible()
  626 |       const labelBox = (await label.boundingBox())!
  627 |       const iconBox = (await icon.boundingBox())!
  628 |       headerGap = iconBox.x - (labelBox.x + labelBox.width)
  629 |       expect(headerGap).toBeGreaterThanOrEqual(8)
  630 |     }
  631 |     const right = page.getByRole('region', { name: '派单详情' })
  632 |     const leftStatus = left.getByRole('status').filter({ hasText: '暂无待派单工单' })
  633 |     await expect(left.getByRole('heading', { name: '待派单' })).toBeVisible()
  634 |     await expect(page.getByRole('link', { name: '值班安排' })).toBeVisible()
  635 |     await expect(leftStatus).toBeVisible()
  636 |     async function measure(card: ReturnType<Page['locator']>, title: string) {
  637 |       const text = card.getByRole('status').filter({ hasText: title })
  638 |       const content = text.locator('..')
  639 |       const circle = content.locator('span').first()
> 640 |       await expect(text).toHaveText(title)
      |                          ^ Error: expect(locator).toHaveText(expected) failed
  641 |       await expect(circle.locator('svg')).toBeVisible()
  642 |       const cardBox = (await card.boundingBox())!
  643 |       const iconBox = (await circle.boundingBox())!
  644 |       const textBox = (await text.boundingBox())!
  645 |       expect(iconBox.width).toBeGreaterThanOrEqual(50)
  646 |       expect(Math.abs(iconBox.width - iconBox.height)).toBeLessThanOrEqual(1)
  647 |       expect(Math.abs(iconBox.x + iconBox.width / 2 - (cardBox.x + cardBox.width / 2))).toBeLessThanOrEqual(1)
  648 |       expect(Math.abs(textBox.x + textBox.width / 2 - (cardBox.x + cardBox.width / 2))).toBeLessThanOrEqual(1)
  649 |       expect(textBox.y).toBeGreaterThan(iconBox.y + iconBox.height)
  650 |       expect(await circle.evaluate((el) => getComputedStyle(el).borderRadius)).not.toBe('0px')
  651 |       return { card: cardBox, icon: iconBox, title: textBox, titleText: title }
  652 |     }
  653 | 
  654 |     const leftGeometry = await measure(left, '暂无待派单工单')
  655 |     let rightGeometry: Awaited<ReturnType<typeof measure>> | undefined
  656 |     if (width >= 1024) {
  657 |       rightGeometry = await measure(right, '请选择待派工单')
  658 |       expect(Math.abs(leftGeometry.card.height - rightGeometry.card.height)).toBeLessThanOrEqual(1)
  659 |     } else {
  660 |       await expect(right).toHaveCount(0)
  661 |     }
  662 |     expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  663 |     if (process.env.DISPATCH_EMPTY_SHOTS)
  664 |       await page.screenshot({
  665 |         path: resolve(process.env.DISPATCH_EMPTY_SHOTS, 'empty-dispatch-' + width + '.png'),
  666 |         fullPage: true,
  667 |         animations: 'disabled',
  668 |       })
  669 |     await testInfo.attach('empty-geometry', {
  670 |       body: JSON.stringify({ width, headerGap, left: leftGeometry, right: rightGeometry }, null, 2),
  671 |       contentType: 'application/json',
  672 |     })
  673 |     await page.getByRole('button', { name: /^故障分类/ }).click()
  674 |     await page.getByText('水电', { exact: true }).click()
  675 |     await expect(left.getByRole('status').filter({ hasText: '没有符合条件的工单' })).toBeVisible()
  676 |     expect(filtered).toBe(true)
  677 |     await left.getByRole('button', { name: '清空筛选' }).click()
  678 |     await expect(leftStatus).toBeVisible()
  679 |     expect(filtered).toBe(false)
  680 |     failure = true
  681 |     await page.getByRole('button', { name: '刷新工单' }).click()
  682 |     await expect(left.getByRole('alert')).toBeVisible()
  683 |     await expect(leftStatus).toHaveCount(0)
  684 |     if (width >= 1024) await expect(right.getByRole('status').filter({ hasText: '待派工单暂无法读取' })).toBeVisible()
  685 |     failure = false
  686 |     await left.getByRole('button', { name: '重试' }).click()
  687 |     await expect(leftStatus).toBeVisible()
  688 |     if (width < 1024) {
  689 |       await page.goto('/admin/dispatch?ticket=missing')
  690 |       await expect(right.getByRole('heading', { name: '派单给维修工' })).toBeVisible()
  691 |       await measure(right, '该工单已不在当前待派队列')
  692 |       await expect(right.getByRole('button', { name: '返回待派单' })).toBeVisible()
  693 |     }
  694 |   })
  695 | }
  696 | 
  697 | for (const width of [1440, 1100, 390, 320]) {
  698 |   test('紧凑派单历史与单条展开 ' + width, async ({ page }, testInfo) => {
  699 |     await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
  700 |     await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-history-fixture'))
  701 |     const records = [
  702 |       {
  703 |         ...assignment,
  704 |         ticketId: '10',
  705 |         title: '教学楼走廊漏水',
  706 |         workerName: '周明远',
  707 |         mode: 'AUTO',
  708 |         score: 68.4,
  709 |         reason: '技能匹配；跨楼栋支援；负载 3/100；暂无评分',
  710 |         createdAt: '2026-12-26T13:31:00Z',
  711 |       },
  712 |       {
  713 |         ...assignment,
  714 |         ticketId: '11',
  715 |         title: '宿舍 A 栋照明故障',
  716 |         workerName: '林知夏',
  717 |         mode: 'MANUAL',
  718 |         score: 90,
  719 |         reason: '技能匹配；负责该楼栋；负载 1/3；历史评分 4.5',
  720 |         createdAt: '2026-12-26T13:24:00Z',
  721 |       },
  722 |       {
  723 |         ...assignment,
  724 |         ticketId: '12',
  725 |         title: '图书馆阅览区靠近走廊的灯具无法正常使用',
  726 |         workerName: '沈嘉宁',
  727 |         mode: 'AUTO',
  728 |         score: 76.2,
  729 |         reason: '技能匹配；跨楼栋支援；负载 2/5；暂无评分',
  730 |         createdAt: '2026-12-26T12:58:00Z',
  731 |       },
  732 |       {
  733 |         ...assignment,
  734 |         ticketId: '13',
  735 |         title: '宿舍门锁卡住',
  736 |         workerName: '陈予安',
  737 |         mode: 'MANUAL',
  738 |         score: 88,
  739 |         reason: '技能匹配；负责该楼栋；负载 1/4；暂无评分',
  740 |         createdAt: '2026-12-26T12:18:00Z',
```