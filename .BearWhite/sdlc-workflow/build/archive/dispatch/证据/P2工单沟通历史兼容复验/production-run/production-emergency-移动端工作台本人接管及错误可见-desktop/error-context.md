# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: production-emergency.spec.ts >> 移动端工作台本人接管及错误可见
- Location: e2e\production-emergency.spec.ts:644:1

# Error details

```
Error: expect(locator).toBeVisible() failed

Locator: getByRole('region', { name: '险情值班任务' })
Expected: visible
Timeout: 5000ms
Error: element(s) not found

Call log:
  - Expect "toBeVisible" getByRole('region', { name: '险情值班任务' }) with timeout 5000ms
  - waiting for getByRole('region', { name: '险情值班任务' })

```

```yaml
- complementary:
  - navigation "维修导航"
  - button "维修工账号菜单"
- banner:
  - button "打开导航"
  - text: 工作空间
  - button "切换到暗色"
  - button "通知"
  - button "帮助"
- main:
  - heading "我的任务" [level=1]: 我的任务 0
  - text: 离岗
  - button "签到上岗" [disabled]
  - paragraph: 请联系管理员配置维修技能后签到。
  - region "分配给我的工单":
    - heading "分配给我的工单" [level=2]
    - paragraph: 当前任务
    - text: 0 单
    - status: 暂无分配给你的工单
    - text: 共 0 条工单
```

# Test source

```ts
  597 |   expect(requested).toBe('99')
  598 |   await expect(page.getByText('推进 90 秒')).toHaveCount(0)
  599 |   await expect(page.getByText('模拟释放容量')).toHaveCount(0)
  600 |   await expect(page.getByText('暂无等待维修确认的险情')).toBeVisible()
  601 |   await shot(page, 'unclaimed', 1280)
  602 |   await captureReviewWidths(page, 'unclaimed', page.getByText('测试现场原文'))
  603 |   const confirmed = {
  604 |     ...event,
  605 |     phase: 'ALERT',
  606 |     confirmed: true,
  607 |     summary: '人工核实为险情',
  608 |     dutyState: 'CLAIMED',
  609 |     owner: '201',
  610 |     ownerName: '林知夏',
  611 |     actions: ['correct'],
  612 |   }
  613 |   await page.route('**/api/admin/emergencies/99', (route) =>
  614 |     route.fulfill({
  615 |       json: {
  616 |         code: 0,
  617 |         data: {
  618 |           ...review(confirmed),
  619 |           ticket: { ...review(confirmed).ticket, jobState: 'READY', priority: 1 },
  620 |           history: ['CONFIRM', 'CLAIM', 'REGISTER', 'REMIND'].map((action, i) => ({
  621 |             action,
  622 |             version: 4 - i,
  623 |             reason: i ? '' : '现场核查发现漏水',
  624 |             actor: 201,
  625 |             at: notice.createdAt,
  626 |           })),
  627 |         },
  628 |       },
  629 |     }),
  630 |   )
  631 |   await page.route('**/api/admin/emergencies?*', (route) =>
  632 |     route.fulfill({ json: { code: 0, data: [confirmed, { ...event, id: '100' }] } }),
  633 |   )
  634 |   await page.getByRole('button', { name: '刷新', exact: true }).last().click()
  635 |   await expect(page.getByRole('region', { name: '险情列表' }).getByText('已确认险情', { exact: true })).toBeVisible()
  636 |   await expect(page.getByText('等待维修工确认现场安全')).toBeVisible()
  637 |   await expect(page.getByRole('dialog', { name: '通知' })).toBeHidden()
  638 |   await expect(page.getByRole('region', { name: '险情列表' }).getByText('站内通知', { exact: true })).toHaveCount(0)
  639 |   await shot(page, 'confirmed', 1280)
  640 |   await page.getByRole('button', { name: /查看更早记录/ }).click()
  641 |   await expect(page.getByText('持续提醒')).toBeVisible()
  642 | })
  643 | 
  644 | test('移动端工作台本人接管及错误可见', async ({ page }) => {
  645 |   await page.setViewportSize({ width: 390, height: 844 })
  646 |   const me = await authenticate(page, 'WORKER')
  647 |   let claimed = false,
  648 |     fail = false
  649 |   const own = {
  650 |     ...event,
  651 |     owner: '201',
  652 |     ownerName: '测试主岗',
  653 |     dutyState: 'PRIMARY',
  654 |     actions: ['claim'],
  655 |     deadline: new Date(Date.now() + 120000).toISOString(),
  656 |   }
  657 |   await page.route(
  658 |     (url) => url.pathname.startsWith('/api/'),
  659 |     async (route) => {
  660 |       const path = new URL(route.request().url()).pathname
  661 |       const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
  662 |       if (path === '/api/auth/me') return ok(me)
  663 |       if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canDuty: true })
  664 |       if (path === '/api/worker/me/duty') return ok({ onDuty: false, configured: false, version: -1, maxLoad: 5 })
  665 |       if (path === '/api/worker/tasks') return ok({ result: { items: [], total: 0, size: 10, page: 1 } })
  666 |       if (path === '/api/notifications') return ok({ items: [], unread: 0 })
  667 |       if (path === '/api/worker/me/emergencies')
  668 |         return fail
  669 |           ? route.fulfill({ status: 500, json: { code: 50001, message: '读取失败' } })
  670 |           : ok([
  671 |               claimed
  672 |                 ? { ...own, dutyState: 'CLAIMED', claimant: '201', deadline: null, actions: ['review', 'handover'] }
  673 |                 : own,
  674 |             ])
  675 |       if (path === '/api/admin/emergencies/99')
  676 |         return ok(
  677 |           review(
  678 |             claimed
  679 |               ? { ...own, dutyState: 'CLAIMED', claimant: '201', deadline: null, actions: ['review', 'handover'] }
  680 |               : own,
  681 |           ),
  682 |         )
  683 |       if (path === '/api/admin/emergencies/99/claim') {
  684 |         claimed = true
  685 |         expect(route.request().postDataJSON().version).toBe(1)
  686 |         return ok({ ...own, dutyState: 'CLAIMED' })
  687 |       }
  688 |       return route.abort()
  689 |     },
  690 |   )
  691 |   await page.goto('/duty/emergencies')
  692 |   await expect(page).toHaveURL(/\/duty\/emergencies$/)
  693 |   const list = page.getByRole('region', { name: '险情列表' })
  694 |   await expect(list.getByText('主岗待接管', { exact: true })).toBeVisible()
  695 |   await captureReviewWidths(page, 'duty-default', list)
  696 |   await page.goto('/worker/tasks')
> 697 |   await expect(page.getByRole('region', { name: '险情值班任务' })).toBeVisible()
      |                                                              ^ Error: expect(locator).toBeVisible() failed
  698 |   await page.getByRole('link', { name: /待人工核查 · 事件 #99/ }).click()
  699 |   await expect(page).toHaveURL(/\/duty\/emergencies\?event=99/)
  700 |   await captureReviewWidths(page, 'duty-detail', page.getByRole('button', { name: '接管事件' }))
  701 |   await page.getByRole('button', { name: '接管事件' }).click()
  702 |   await expect(page.getByText('已接管险情，此操作不代表维修接单。')).toBeVisible()
  703 |   await expect(page.getByRole('button', { name: '排除险情' })).toBeVisible()
  704 |   await shot(page, 'worker-claimed', 390)
  705 |   await captureReviewWidths(page, 'claimed', page.getByRole('button', { name: '排除险情' }))
  706 |   fail = true
  707 |   await page.goto('/duty/emergencies')
  708 |   await expect(page.getByRole('alert').filter({ hasText: '读取失败' })).toBeVisible()
  709 | })
  710 | 
  711 | test('正式紧急登记限流、确认及未知结果原请求重试', async ({ page }) => {
  712 |   const me = await authenticate(page, 'REPORTER')
  713 |   const limitedMessage = '紧急报修次数已达上限，本次未提交。请联系校园安全值班渠道。'
  714 |   let limited = true
  715 |   let attempts = 0,
  716 |     key = ''
  717 |   await page.route(
  718 |     (url) => url.pathname.startsWith('/api/'),
  719 |     async (route) => {
  720 |       const req = route.request(),
  721 |         path = new URL(req.url()).pathname
  722 |       const ok = (data: unknown, status = 200) => route.fulfill({ status, json: { code: 0, data } })
  723 |       if (path === '/api/auth/me') return ok(me)
  724 |       if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canReport: true })
  725 |       if (path === '/api/reports/form-options')
  726 |         return ok({
  727 |           categories: [{ id: '10', name: '照明' }],
  728 |           buildings: [{ code: 'A', campus: '主校区', name: '图书馆' }],
  729 |           priorities: { HIGH: 4, NORMAL: 24, LOW: 72 },
  730 |           maxFiles: 3,
  731 |           maxBytes: 5242880,
  732 |         })
  733 |       if (path === '/api/reports/prefill')
  734 |         return ok({
  735 |           source: 'RULE',
  736 |           degraded: true,
  737 |           categoryId: '10',
  738 |           building: '图书馆',
  739 |           room: '201',
  740 |           priority: 'HIGH',
  741 |           title: '险情',
  742 |         })
  743 |       if (path === '/api/emergencies') {
  744 |         const body = req.postDataJSON()
  745 |         expect(body).toMatchObject({ urgentConfirmed: true, form: { priority: 'HIGH' } })
  746 |         expect(body.newDanger).toBeUndefined()
  747 |         if (limited) {
  748 |           limited = false
  749 |           return route.fulfill({
  750 |             status: 429,
  751 |             json: { code: 42901, message: limitedMessage, data: { submitted: false } },
  752 |           })
  753 |         }
  754 |         attempts++
  755 |         if (attempts === 1) {
  756 |           key = req.headers()['idempotency-key']!
  757 |           return route.abort()
  758 |         }
  759 |         expect(req.headers()['idempotency-key']).toBe(key)
  760 |         return ok({ id: '99', ticketId: '40', submitted: true }, 202)
  761 |       }
  762 |       return route.abort()
  763 |     },
  764 |   )
  765 |   await page.goto('/user/report')
  766 |   await page.locator('textarea').fill('测试现场险情')
  767 |   await page.getByRole('button', { name: '智能预填' }).click()
  768 |   await page.getByText('采纳建议').click()
  769 |   await expect(page.getByRole('region', { name: '报修摘要' })).toContainText('普通')
  770 |   await page.getByText('紧急', { exact: true }).first().click()
  771 |   await captureReviewWidths(page, 'urgent', page.getByRole('button', { name: '提交紧急报修' }))
  772 |   await page.getByRole('button', { name: '提交紧急报修' }).click()
  773 |   await page.getByRole('button', { name: '确认登记' }).click()
  774 |   const limit = page.getByText(limitedMessage)
  775 |   await expect(limit).toBeVisible()
  776 |   await expect(page.getByRole('dialog', { name: '紧急情况已登记' })).toHaveCount(0)
  777 |   await expect(page.locator('textarea')).toHaveValue('测试现场险情')
  778 |   await captureReviewWidths(page, 'limit', limit)
  779 |   await page.getByRole('button', { name: '提交紧急报修' }).click()
  780 |   await page.getByRole('button', { name: '确认登记' }).click()
  781 |   await expect(page.getByText(/暂无法确认紧急登记结果/)).toBeVisible()
  782 |   await page.getByRole('button', { name: '提交紧急报修' }).click()
  783 |   await page.getByRole('button', { name: '确认登记' }).click()
  784 |   await expect(page.getByRole('dialog', { name: '紧急情况已登记' })).toContainText('尚未确认接管')
  785 |   expect(attempts).toBe(2)
  786 | })
  787 | 
  788 | for (const width of [1440, 320]) {
  789 |   test('完成维修：已消除/未消除与普通任务 ' + width, async ({ page }) => {
  790 |     await page.setViewportSize({ width, height: width < 768 ? 640 : 960 })
  791 |     const me = await authenticate(page, 'WORKER')
  792 |     const base = {
  793 |       ticketNo: 'RP-TEST',
  794 |       building: '图书馆',
  795 |       room: '201',
  796 |       categoryId: '10',
  797 |       categoryName: '照明',
```