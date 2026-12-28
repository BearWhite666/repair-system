# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: production-emergency.spec.ts >> 跨页管理员通知按真实 caseId 打开险情且保留导入通知
- Location: e2e\production-emergency.spec.ts:557:1

# Error details

```
Test timeout of 30000ms exceeded.
```

```
Error: locator.click: Test timeout of 30000ms exceeded.
Call log:
  - waiting for getByRole('button', { name: /通知，2 条未读/ })

```

# Page snapshot

```yaml
- generic [ref=e3]:
  - complementary [ref=e4]:
    - generic [ref=e6]:
      - text: 校园报修
      - generic [ref=e7]: 管理控制台
    - navigation "管理导航" [ref=e8]:
      - generic [ref=e9]:
        - button "工作空间" [expanded] [ref=e10] [cursor=pointer]
        - list "尚未开放的工作空间模块" [ref=e13]:
          - listitem "工作台（暂未开放）" [ref=e14]:
            - generic [ref=e17]: 工作台
          - listitem "工单管理（暂未开放）" [ref=e18]:
            - generic [ref=e21]: 工单管理
        - link "调度安排" [ref=e22] [cursor=pointer]:
          - /url: /admin/dispatch
      - generic [ref=e26]: 系统管理
      - link "险情处理" [ref=e27] [cursor=pointer]:
        - /url: /admin/emergencies
      - link "用户管理" [ref=e31] [cursor=pointer]:
        - /url: /admin/users
      - link "故障分类" [ref=e35] [cursor=pointer]:
        - /url: /admin/categories
    - generic [ref=e40]:
      - button "个人资料" [ref=e41] [cursor=pointer]:
        - generic [aria-hidden] [ref=e42]: 隔
        - generic [ref=e43]:
          - generic "隔离测试用户" [ref=e44]
          - generic [ref=e45]: 管理员
      - button "退出登录" [ref=e46] [cursor=pointer]
  - generic [ref=e49]:
    - banner [ref=e50]:
      - generic [ref=e51]:
        - button "折叠侧栏" [expanded] [ref=e52] [cursor=pointer]
        - generic [ref=e56]: 系统管理
        - generic [ref=e59]: 故障分类
      - generic [ref=e60]:
        - button "切换到暗色" [ref=e61] [cursor=pointer]
        - button "通知" [ref=e65] [cursor=pointer]
        - button "帮助" [ref=e68] [cursor=pointer]
    - main [ref=e72]:
      - generic [ref=e73]:
        - heading "故障分类" [level=1] [ref=e75]:
          - text: 故障分类
          - generic [ref=e76]: "0"
        - button "新增分类" [ref=e78] [cursor=pointer]
      - group "分类状态" [ref=e82]:
        - button "全部分类" [pressed] [ref=e83] [cursor=pointer]
        - button "启用" [ref=e84] [cursor=pointer]
        - button "停用" [ref=e85] [cursor=pointer]
      - generic [ref=e88]:
        - button "查询" [ref=e90] [cursor=pointer]
        - textbox "搜索分类名称" [ref=e93]
      - region "分类列表" [ref=e95]:
        - table [ref=e96]:
          - rowgroup [ref=e97]:
            - row [ref=e98]:
              - columnheader "分类名称" [ref=e99]
              - columnheader "状态" [ref=e100]
              - columnheader "操作" [ref=e101]
          - rowgroup
        - paragraph [ref=e102]: 暂无分类
      - generic [ref=e103]:
        - generic [ref=e104]: 共 0 个分类
        - button "每页条数：10 条 / 页" [ref=e106] [cursor=pointer]:
          - generic [ref=e107]: 10 条 / 页
        - generic [ref=e110]:
          - button "Go to previous page" [disabled] [ref=e111]
          - list [ref=e112]:
            - listitem "page 1" [ref=e113]: "1"
          - button "Go to next page" [disabled] [ref=e114]
```

# Test source

```ts
  482 |     await expect(grid.getByRole('columnheader')).toHaveCount(8)
  483 |     await expect(grid.locator('.tick')).toHaveCount(13)
  484 |     await expect(grid.getByRole('button', { name: /次日02:00/ })).toHaveCount(2)
  485 |     await expect(grid.getByRole('button', { name: /08:00–20:00/ })).toHaveCount(7)
  486 |     await expect(grid.locator('tbody tr').first().locator('td').first()).toContainText('测试备岗')
  487 |     await expect(grid.locator('tbody tr').last().locator('td').last()).toContainText('测试主岗')
  488 |     await shot(page, 'duty-table', width)
  489 |     const button = page.getByRole('button', { name: /编辑 周日 班次/ }).first()
  490 |     if (width < 768) await expect(button).toBeInViewport()
  491 |     await button.scrollIntoViewIfNeeded()
  492 |     await expect(button).toBeInViewport()
  493 |     await button.click()
  494 |     const dialog = page.getByRole('dialog', { name: '编辑值班班次' })
  495 |     await expect(dialog).toBeVisible()
  496 |     await expect(dialog.getByRole('heading', { name: '编辑值班班次' })).toBeInViewport()
  497 |     await expect(dialog.locator('.el-dialog__headerbtn')).toBeInViewport()
  498 |     await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeInViewport()
  499 |     await expect(dialog.getByRole('checkbox', { name: '周日' })).toBeChecked()
  500 |     await expect(dialog.getByLabel('开始时间')).toHaveValue('23:00')
  501 |     await expect(dialog.getByLabel('结束时间')).toHaveValue('02:00')
  502 |     await dialog.getByRole('button', { name: /选择主岗/ }).click()
  503 |     const candidate = page.getByRole('option', { name: '候选维修工' })
  504 |     await expect(candidate).toBeVisible()
  505 |     const box = await candidate.boundingBox()
  506 |     expect(box).not.toBeNull()
  507 |     expect(box!.x).toBeGreaterThanOrEqual(0)
  508 |     expect(box!.x + box!.width).toBeLessThanOrEqual(width + 1)
  509 |     await candidate.click()
  510 |     await shot(page, 'duty-editor', width)
  511 |     await dialog.getByRole('button', { name: '保存', exact: true }).click()
  512 |     await expect(dialog.getByRole('alert')).toContainText('重叠')
  513 |     await expect(dialog.getByRole('button', { name: /候选维修工/ })).toBeVisible()
  514 |     await dialog.getByRole('button', { name: '保存', exact: true }).click()
  515 |     await expect(dialog).toBeHidden()
  516 |     await expect(page.locator('.el-message--success').filter({ hasText: '值班安排已保存' })).toBeVisible()
  517 |     expect(saves).toBe(2)
  518 |     await page.getByText(/已停用班次/).click()
  519 |     await expect(page.locator('details button')).toHaveCount(9)
  520 |     fullWeek = true
  521 |     await page.reload()
  522 |     await expect(grid.locator('.shift')).toHaveCount(21)
  523 |     await checkAdminLayout(page, width, '.week-scroll')
  524 |     const geometry = await grid.evaluate((table) => {
  525 |       const ticks = [...table.querySelectorAll('.tick')].map((el) => el.getBoundingClientRect())
  526 |       const heights = ticks.map((rect) => rect.height)
  527 |       const edges = [ticks[0].top, ...[4, 10].map((i) => ticks[i].top + ticks[i].height / 2), ticks[12].bottom]
  528 |       const errors = [...table.querySelectorAll('.shift')].map((el, i) => {
  529 |         const rect = el.getBoundingClientRect()
  530 |         const band = Math.floor(i / 7)
  531 |         return Math.max(Math.abs(rect.top - edges[band]), Math.abs(rect.bottom - edges[band + 1]))
  532 |       })
  533 |       return [Math.max(...heights) - Math.min(...heights), Math.max(...errors)]
  534 |     })
  535 |     expect(Math.max(...geometry)).toBeLessThanOrEqual(1)
  536 |     await expect(grid.locator('.shift').filter({ hasText: '周文清' })).toHaveCount(7)
  537 |     await shot(page, 'week', width)
  538 |     if (width === 1440) {
  539 |       const cards = grid.locator('.shift-card')
  540 |       const card = cards.nth(7)
  541 |       const top = await card.evaluate((el) => el.getBoundingClientRect().top)
  542 |       const previous = await cards.first().evaluate((el) => el.getBoundingClientRect().bottom)
  543 |       expect(top - previous).toBeCloseTo(8, 0)
  544 |       await card.hover()
  545 |       const offset = () => card.evaluate((el) => el.getBoundingClientRect().top)
  546 |       await expect.poll(offset).toBeCloseTo(top - 4, 0)
  547 |       await shot(page, 'week-hover', width)
  548 |       await page.mouse.move(0, 0)
  549 |       await expect.poll(offset).toBeCloseTo(top, 0)
  550 |       await grid.locator('.shift').nth(6).focus()
  551 |       await page.keyboard.press('Tab')
  552 |       await expect.poll(offset).toBeCloseTo(top - 4, 0)
  553 |     }
  554 |   })
  555 | }
  556 | 
  557 | test('跨页管理员通知按真实 caseId 打开险情且保留导入通知', async ({ page }) => {
  558 |   const me = await authenticate(page, 'ADMIN')
  559 |   let requested = ''
  560 |   await page.route(
  561 |     (url) => url.pathname.startsWith('/api/'),
  562 |     async (route) => {
  563 |       const path = new URL(route.request().url()).pathname
  564 |       const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
  565 |       if (path === '/api/auth/me') return ok(me)
  566 |       if (path === '/api/emergencies/capability') return ok(capability)
  567 |       if (path === '/api/admin/categories') return ok({ items: [], total: 0, page: 1, size: 10 })
  568 |       if (path.includes('/admin/users/import')) return ok({ items: [], total: 0 })
  569 |       if (path === '/api/admin/emergencies/notifications')
  570 |         return ok({ items: [notice, { ...notice, id: '502', caseId: '88' }], unread: 2 })
  571 |       if (path === '/api/notifications')
  572 |         return ok({ items: [notice, { ...notice, id: '502', caseId: '88' }], unread: 2 })
  573 |       if (path === '/api/admin/emergencies') return ok([event])
  574 |       if (path === '/api/admin/emergencies/99') {
  575 |         requested = '99'
  576 |         return ok(review(event))
  577 |       }
  578 |       return route.abort()
  579 |     },
  580 |   )
  581 |   await page.goto('/admin/categories')
> 582 |   await page.getByRole('button', { name: /通知，2 条未读/ }).click()
      |                                                        ^ Error: locator.click: Test timeout of 30000ms exceeded.
  583 |   await expect(page.getByRole('dialog', { name: '通知' }).locator('.el-dialog__footer')).toHaveCount(0)
  584 |   await expect(page.getByRole('dialog', { name: '通知' }).getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  585 |   await shot(page, 'notifications', 1280)
  586 |   await page
  587 |     .getByRole('listitem')
  588 |     .filter({ hasText: '险情无人接管 · #99' })
  589 |     .getByRole('link', { name: '查看险情' })
  590 |     .click()
  591 |   await expect(page).toHaveURL(/event=99/)
  592 |   await expect(page.getByText('测试现场原文')).toBeVisible()
  593 |   await expect(page.getByText(/本页 1 起险情无人接管/)).toBeVisible()
  594 |   expect(requested).toBe('99')
  595 |   await expect(page.getByText('推进 90 秒')).toHaveCount(0)
  596 |   await expect(page.getByText('模拟释放容量')).toHaveCount(0)
  597 |   await expect(page.getByText('暂无等待维修确认的险情')).toBeVisible()
  598 |   await shot(page, 'unclaimed', 1280)
  599 |   await captureReviewWidths(page, 'unclaimed', page.getByText('测试现场原文'))
  600 |   const confirmed = {
  601 |     ...event,
  602 |     phase: 'ALERT',
  603 |     confirmed: true,
  604 |     summary: '人工核实为险情',
  605 |     dutyState: 'CLAIMED',
  606 |     owner: '201',
  607 |     ownerName: '林知夏',
  608 |     actions: ['correct'],
  609 |   }
  610 |   await page.route('**/api/admin/emergencies/99', (route) =>
  611 |     route.fulfill({
  612 |       json: {
  613 |         code: 0,
  614 |         data: {
  615 |           ...review(confirmed),
  616 |           ticket: { ...review(confirmed).ticket, jobState: 'READY', priority: 1 },
  617 |           history: ['CONFIRM', 'CLAIM', 'REGISTER', 'REMIND'].map((action, i) => ({
  618 |             action,
  619 |             version: 4 - i,
  620 |             reason: i ? '' : '现场核查发现漏水',
  621 |             actor: 201,
  622 |             at: notice.createdAt,
  623 |           })),
  624 |         },
  625 |       },
  626 |     }),
  627 |   )
  628 |   await page.route('**/api/admin/emergencies?*', (route) =>
  629 |     route.fulfill({ json: { code: 0, data: [confirmed, { ...event, id: '100' }] } }),
  630 |   )
  631 |   await page.getByRole('button', { name: '刷新', exact: true }).last().click()
  632 |   await expect(page.getByRole('region', { name: '险情列表' }).getByText('已确认险情', { exact: true })).toBeVisible()
  633 |   await expect(page.getByText('等待维修工确认现场安全')).toBeVisible()
  634 |   await expect(page.getByRole('dialog', { name: '通知' })).toBeHidden()
  635 |   await expect(page.getByRole('region', { name: '险情列表' }).getByText('站内通知', { exact: true })).toHaveCount(0)
  636 |   await shot(page, 'confirmed', 1280)
  637 |   await page.getByRole('button', { name: /查看更早记录/ }).click()
  638 |   await expect(page.getByText('持续提醒')).toBeVisible()
  639 | })
  640 | 
  641 | test('移动端工作台本人接管及错误可见', async ({ page }) => {
  642 |   await page.setViewportSize({ width: 390, height: 844 })
  643 |   const me = await authenticate(page, 'WORKER')
  644 |   let claimed = false,
  645 |     fail = false
  646 |   const own = {
  647 |     ...event,
  648 |     owner: '201',
  649 |     ownerName: '测试主岗',
  650 |     dutyState: 'PRIMARY',
  651 |     actions: ['claim'],
  652 |     deadline: new Date(Date.now() + 120000).toISOString(),
  653 |   }
  654 |   await page.route(
  655 |     (url) => url.pathname.startsWith('/api/'),
  656 |     async (route) => {
  657 |       const path = new URL(route.request().url()).pathname
  658 |       const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
  659 |       if (path === '/api/auth/me') return ok(me)
  660 |       if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canDuty: true })
  661 |       if (path === '/api/worker/me/duty') return ok({ onDuty: false, configured: false, version: -1, maxLoad: 5 })
  662 |       if (path === '/api/worker/tasks') return ok({ result: { items: [], total: 0, size: 10, page: 1 } })
  663 |       if (path === '/api/notifications') return ok({ items: [], unread: 0 })
  664 |       if (path === '/api/worker/me/emergencies')
  665 |         return fail
  666 |           ? route.fulfill({ status: 500, json: { code: 50001, message: '读取失败' } })
  667 |           : ok([
  668 |               claimed
  669 |                 ? { ...own, dutyState: 'CLAIMED', claimant: '201', deadline: null, actions: ['review', 'handover'] }
  670 |                 : own,
  671 |             ])
  672 |       if (path === '/api/admin/emergencies/99')
  673 |         return ok(
  674 |           review(
  675 |             claimed
  676 |               ? { ...own, dutyState: 'CLAIMED', claimant: '201', deadline: null, actions: ['review', 'handover'] }
  677 |               : own,
  678 |           ),
  679 |         )
  680 |       if (path === '/api/admin/emergencies/99/claim') {
  681 |         claimed = true
  682 |         expect(route.request().postDataJSON().version).toBe(1)
```