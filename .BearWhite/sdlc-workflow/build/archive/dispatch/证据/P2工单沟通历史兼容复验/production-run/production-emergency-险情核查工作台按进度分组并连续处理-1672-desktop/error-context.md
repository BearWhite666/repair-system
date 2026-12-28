# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: production-emergency.spec.ts >> 险情核查工作台按进度分组并连续处理 1672
- Location: e2e\production-emergency.spec.ts:139:3

# Error details

```
Test timeout of 30000ms exceeded.
```

```
Error: locator.click: Test timeout of 30000ms exceeded.
Call log:
  - waiting for getByRole('dialog', { name: '确认险情' }).getByRole('button', { name: '确认险情', exact: true })
    - locator resolved to <button type="button" data-v-ca4a3920="" aria-disabled="false" class="el-button el-button--primary is-round">…</button>
  - attempting click action
    - waiting for element to be visible, enabled and stable
    - element is not stable
  - retrying click action
    - waiting for navigation to finish...
    - navigated to "http://127.0.0.1:5204/admin/emergencies?event=99"
    - waiting for element to be visible, enabled and stable
  - element was detached from the DOM, retrying

```

# Page snapshot

```yaml
- generic [ref=f2e3]:
  - complementary [ref=f2e4]:
    - generic [ref=f2e6]:
      - text: 校园报修
      - generic [ref=f2e7]: 管理控制台
    - navigation "管理导航" [ref=f2e8]:
      - generic [ref=f2e9]:
        - button "工作空间" [expanded] [ref=f2e10] [cursor=pointer]
        - list "尚未开放的工作空间模块" [ref=f2e13]:
          - listitem "工作台（暂未开放）" [ref=f2e14]:
            - generic [ref=f2e17]: 工作台
          - listitem "工单管理（暂未开放）" [ref=f2e18]:
            - generic [ref=f2e21]: 工单管理
        - link "调度安排" [ref=f2e22] [cursor=pointer]:
          - /url: /admin/dispatch
      - generic [ref=f2e26]: 系统管理
      - link "险情处理" [ref=f2e27] [cursor=pointer]:
        - /url: /admin/emergencies
      - link "用户管理" [ref=f2e31] [cursor=pointer]:
        - /url: /admin/users
      - link "故障分类" [ref=f2e35] [cursor=pointer]:
        - /url: /admin/categories
    - generic [ref=f2e40]:
      - button "个人资料" [ref=f2e41] [cursor=pointer]:
        - generic [aria-hidden] [ref=f2e42]: 系
        - generic [ref=f2e43]:
          - generic "系统管理员" [ref=f2e44]
          - generic [ref=f2e45]: 管理员
      - button "退出登录" [ref=f2e46] [cursor=pointer]
  - generic [ref=f2e49]:
    - banner [ref=f2e50]:
      - generic [ref=f2e51]:
        - button "折叠侧栏" [expanded] [ref=f2e52] [cursor=pointer]
        - generic [ref=f2e56]: 系统管理
        - generic [ref=f2e59]: 险情处理
      - generic [ref=f2e60]:
        - button "切换到暗色" [ref=f2e61] [cursor=pointer]
        - button "通知" [ref=f2e65] [cursor=pointer]
        - button "帮助" [ref=f2e68] [cursor=pointer]
    - main [ref=f2e71]:
      - generic [ref=f2e72]:
        - heading "险情处理" [level=1] [ref=f2e74]:
          - text: 险情处理
          - generic "本页险情" [ref=f2e75]: "3"
        - button "刷新" [ref=f2e77] [cursor=pointer]
      - generic [ref=f2e81]:
        - region "险情列表" [ref=f2e82]:
          - generic [ref=f2e83]:
            - heading "待我核查 2" [level=2] [ref=f2e84]:
              - text: 待我核查
              - generic [ref=f2e85]: "2"
            - 'button "宿舍 B 栋 · 102 · 事件 #99" [pressed] [ref=f2e86] [cursor=pointer]':
              - generic [ref=f2e89]:
                - strong [ref=f2e90]: 宿舍 B 栋 · 102
                - generic [ref=f2e91]: 插座冒烟，有焦糊味
              - time [ref=f2e92]: 昨天 10:32
            - 'button "教学楼 A 栋 · 301 · 事件 #100" [ref=f2e93] [cursor=pointer]':
              - generic [ref=f2e96]:
                - strong [ref=f2e97]: 教学楼 A 栋 · 301
                - generic [ref=f2e98]: 天花板持续漏水
              - time [ref=f2e99]: 昨天 10:18
          - generic [ref=f2e100]:
            - heading "等待维修确认 1" [level=2] [ref=f2e101]:
              - text: 等待维修确认
              - generic [ref=f2e102]: "1"
            - 'button "图书馆 · 二楼 · 事件 #102" [ref=f2e103] [cursor=pointer]':
              - generic [ref=f2e106]:
                - strong [ref=f2e107]: 图书馆 · 二楼
                - generic [ref=f2e108]: 已确认险情 · 维修中
              - time [ref=f2e109]: 昨天 09:46
        - region "险情详情" [ref=f2e110]:
          - generic [ref=f2e111]:
            - generic [ref=f2e112]:
              - heading "宿舍 B 栋 · 102" [level=2] [ref=f2e113]
              - generic [ref=f2e114]: 待核查
            - paragraph [ref=f2e115]:
              - generic [ref=f2e116]: 电气维修
              - generic [aria-hidden] [ref=f2e117]: /
              - generic [ref=f2e118]: 工单 RP20261226-102
              - generic [aria-hidden] [ref=f2e119]: /
              - time [ref=f2e120]: 昨天 10:32
          - generic [ref=f2e121]:
            - heading "AI 概述" [level=3] [ref=f2e122]
            - paragraph [ref=f2e125]: 插座冒烟并伴有焦糊味，可能存在电气火灾风险。
          - generic [ref=f2e126]:
            - generic [ref=f2e127]:
              - heading "报修原文" [level=3] [ref=f2e128]
              - paragraph [ref=f2e129]: 刚才给电脑充电时，靠窗的插座突然冒烟了，还有一股烧焦的味道。现在已经拔掉插头，麻烦尽快过来看一下。
            - generic "现场图片" [ref=f2e130]:
              - button "查看现场照片 1" [ref=f2e132] [cursor=pointer]:
                - img "现场照片 1" [ref=f2e134]
              - button "查看现场照片 2" [ref=f2e136] [cursor=pointer]:
                - img "现场照片 2" [ref=f2e138]
          - generic [ref=f2e139]:
            - paragraph [ref=f2e140]: 确认险情后，工单将优先排队
            - generic [ref=f2e141]:
              - button "排除险情" [ref=f2e142] [cursor=pointer]
              - button "确认险情" [ref=f2e144] [cursor=pointer]
```

# Test source

```ts
  277 |               incident.id === '102'
  278 |                 ? [
  279 |                     { version: 3, action: 'CONFIRM', reason: '现场核查已完成', actor: 101, at: '2026-12-26T02:02:00Z' },
  280 |                     { version: 1, action: 'REGISTER', reason: '', actor: 301, at: createdAt },
  281 |                   ]
  282 |                 : [],
  283 |             photos: incident.id === '99' ? photos : [],
  284 |           })
  285 |         }
  286 |         const { outcome, reason, version } = route.request().postDataJSON()
  287 |         submissions.push({ id: incident.id, outcome, reason, version })
  288 |         if (outcome === 'HAZARD') {
  289 |           Object.assign(incident, {
  290 |             phase: 'ALERT',
  291 |             confirmed: true,
  292 |             jobState: 'READY',
  293 |             actions: ['correct', 'review', 'handover'],
  294 |             version: 2,
  295 |           })
  296 |         } else {
  297 |           Object.assign(incident, { phase: 'NORMAL', dutyState: 'CLOSED', actions: [], version: 2 })
  298 |         }
  299 |         return ok(incident)
  300 |       },
  301 |     )
  302 | 
  303 |     async function workstationShot(label: string) {
  304 |       if (process.env.EMERGENCY_REVIEW_SHOTS) await page.evaluate(() => window.scrollTo(0, 0))
  305 |       await shot(page, label, width, process.env.EMERGENCY_REVIEW_SHOTS ?? '', false)
  306 |     }
  307 |     await page.goto('/admin/emergencies')
  308 |     const list = page.getByRole('region', { name: '险情列表' })
  309 |     const details = page.getByRole('region', { name: '险情详情' })
  310 |     const row = (building: string) => list.getByRole('button', { name: new RegExp(building) })
  311 |     await expect(list.getByRole('heading', { name: /待我核查/ })).toBeVisible()
  312 |     await checkAdminLayout(page, width, '.emergency-workspace')
  313 |     await expect(page.locator('h1 .directory-count')).toHaveText(String(overview.length))
  314 |     await expect(list.getByRole('heading', { name: /等待维修确认/ })).toBeVisible()
  315 |     const allRows = row('宿舍 B 栋').or(row('教学楼 A 栋')).or(row('图书馆')).or(row('学生公寓'))
  316 |     const other = width < 768 ? [/学生公寓/] : []
  317 |     if (width < 768) await expect(list.getByRole('heading', { name: /其他在办险情/ })).toBeVisible()
  318 |     await expect(allRows).toHaveText([/宿舍 B 栋/, /教学楼 A 栋/, ...other, /图书馆/])
  319 |     if (width < 768) await workstationShot('workbench-list')
  320 |     if (width === 1672) await captureReviewWidths(page, 'admin-default', list)
  321 |     await row('宿舍 B 栋').click()
  322 |     await expect(details.getByText('AI 概述', { exact: true })).toBeVisible()
  323 |     await expect(details.getByText(cases[0].aiSummary!)).toBeVisible()
  324 |     await expect(details.getByText(cases[0].description, { exact: true })).toBeVisible()
  325 |     await expect(details.getByRole('img', { name: /现场照片/ })).toHaveCount(2)
  326 |     await expect
  327 |       .poll(async () =>
  328 |         details
  329 |           .getByRole('img', { name: /现场照片/ })
  330 |           .evaluateAll((images) => images.every((img) => (img as HTMLImageElement).naturalWidth > 0)),
  331 |       )
  332 |       .toBe(true)
  333 |     const ai = await details.getByText('AI 概述', { exact: true }).boundingBox()
  334 |     const original = await details.getByText('报修原文', { exact: true }).boundingBox()
  335 |     expect(ai!.y).toBeLessThan(original!.y)
  336 |     await workstationShot('workbench-pending')
  337 |     const photo = details.getByRole('button', { name: '查看现场照片 1' })
  338 |     await photo.focus()
  339 |     await page.keyboard.press('Enter')
  340 |     const preview = page.locator('.el-image-viewer__wrapper')
  341 |     await expect(preview).toBeVisible()
  342 |     await page.keyboard.press('Escape')
  343 |     await expect(preview).toBeHidden()
  344 |     await details.getByRole('button', { name: '排除险情', exact: true }).click()
  345 |     const exclude = page.getByRole('dialog', { name: '排除险情' })
  346 |     await expect(exclude.getByLabel('核查备注（选填）')).toHaveValue('')
  347 |     await expect(exclude.getByRole('button', { name: '确认排除', exact: true })).toBeInViewport()
  348 |     await workstationShot('workbench-exclude')
  349 |     await exclude.getByRole('button', { name: '取消', exact: true }).click()
  350 |     await details.getByRole('button', { name: '确认险情', exact: true }).click()
  351 |     const confirm = page.getByRole('dialog', { name: '确认险情' })
  352 |     await expect(confirm.getByLabel('核查备注（选填）')).toHaveValue('')
  353 |     await expect(confirm.getByRole('button', { name: '确认险情', exact: true })).toBeInViewport()
  354 |     await workstationShot('workbench-confirm')
  355 |     await confirm.getByRole('button', { name: '取消', exact: true }).click()
  356 | 
  357 |     Object.assign(
  358 |       overview.find((incident) => incident.id === '102')!,
  359 |       {
  360 |         ticketStatus: 'PROCESSING',
  361 |         jobState: 'ASSIGNED',
  362 |         assigneeName: '陈志远',
  363 |         assignedAt: '2026-12-26T02:08:00Z',
  364 |       },
  365 |     )
  366 |     if (width < 768) await page.getByRole('button', { name: '返回事件列表' }).click()
  367 |     await row('图书馆').click()
  368 |     await expect(details.getByText('等待维修工确认现场安全')).toBeVisible()
  369 |     await expect(details.getByText(/陈志远/).first()).toBeVisible()
  370 |     await expect(details.locator('[aria-current="step"]')).toHaveText('维修中')
  371 |     await expect(details.getByRole('heading', { name: '处理记录' })).toBeVisible()
  372 |     await workstationShot('workbench-confirmed')
  373 |     await details.getByRole('button', { name: /核查下一条/ }).click()
  374 |     await expect(page).toHaveURL(/event=99/)
  375 |     await details.getByRole('button', { name: '确认险情', exact: true }).click()
  376 |     await expect(confirm.getByLabel('核查备注（选填）')).toHaveValue('')
> 377 |     await confirm.getByRole('button', { name: '确认险情', exact: true }).click()
      |                                                                      ^ Error: locator.click: Test timeout of 30000ms exceeded.
  378 |     await expect(confirm).toBeHidden()
  379 |     await expect(page).toHaveURL(/event=100/)
  380 |     const toast = page.locator('.el-message--success').filter({ hasText: '已确认险情' })
  381 |     await expect(toast).toBeVisible()
  382 |     await expect(toast).toHaveCSS('position', 'fixed')
  383 |     await expect(toast).toBeHidden({ timeout: 6000 })
  384 |     await expect(details.getByText(cases[1].description, { exact: true })).toBeVisible()
  385 |     await expect(details.getByText('暂无 AI 概述，请核对报修原文。')).toBeVisible()
  386 |     await details.getByRole('button', { name: '排除险情', exact: true }).click()
  387 |     await expect(exclude.getByLabel('核查备注（选填）')).toHaveValue('')
  388 |     await exclude.getByRole('button', { name: '确认排除', exact: true }).click()
  389 |     await expect(exclude).toBeHidden()
  390 |     await expect(page).toHaveURL(/\/admin\/emergencies$/)
  391 |     if (width < 768) await expect(list).toBeVisible()
  392 |     await expect(row('教学楼 A 栋')).toHaveCount(0)
  393 |     await expect(list.getByText('暂无待核查险情')).toBeVisible()
  394 |     await expect(page.locator('.el-message--success')).toHaveText('已排除险情')
  395 |     await workstationShot('empty-review')
  396 |     await expect(allRows).toHaveText([...other, /宿舍 B 栋/, /图书馆/])
  397 |     await row('宿舍 B 栋').click()
  398 |     await expect(details.getByText('等待维修工确认现场安全')).toBeVisible()
  399 |     await expect(details.getByText('优先排队中', { exact: true })).toBeVisible()
  400 |     await expect(details.getByText(cases[0].description, { exact: true })).toHaveCount(0)
  401 |     await details.getByRole('button', { name: '查看报修原文' }).click()
  402 |     await expect(details.getByText(cases[0].description, { exact: true })).toBeVisible()
  403 |     expect(submissions).toEqual([
  404 |       { id: '99', outcome: 'HAZARD', reason: '', version: 1 },
  405 |       { id: '100', outcome: 'NORMAL', reason: '', version: 1 },
  406 |     ])
  407 |   })
  408 | }
  409 | 
  410 | for (const width of [1440, 768, 390, 320]) {
  411 |   test('正式值班表、跨午夜班次与可达编辑 ' + width, async ({ page }) => {
  412 |     await page.setViewportSize({ width, height: width < 768 ? 844 : 960 })
  413 |     const me = await authenticate(page, 'ADMIN')
  414 |     let saves = 0
  415 |     let fullWeek = false
  416 |     let current = { ...shift }
  417 |     await page.route(
  418 |       (url) => url.pathname.startsWith('/api/'),
  419 |       async (route) => {
  420 |         const url = new URL(route.request().url())
  421 |         const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
  422 |         if (url.pathname === '/api/auth/me') return ok(me)
  423 |         if (url.pathname === '/api/emergencies/capability') return ok(capability)
  424 |         if (url.pathname === '/api/admin/emergencies/notifications' || url.pathname === '/api/notifications')
  425 |           return ok({ items: [], unread: 0 })
  426 |         if (url.pathname === '/api/admin/dispatch/duty/workers') return ok(directory)
  427 |         if (url.pathname === '/api/admin/dispatch/duty' && route.request().method() === 'GET') {
  428 |           if (fullWeek) {
  429 |             const daily = { ...shift, days: [1, 2, 3, 4, 5, 6, 7], primaryName: '林知夏' }
  430 |             return ok({
  431 |               items: [
  432 |                 { ...daily, start: '08:00', end: '20:00', backupName: '周文清' },
  433 |                 { ...daily, id: '2', start: '20:00', end: '08:00', backupName: '何知夏' },
  434 |               ],
  435 |               total: 2,
  436 |               page: 1,
  437 |               size: 50,
  438 |               gaps: [],
  439 |               zone: 'Asia/Shanghai',
  440 |             })
  441 |           }
  442 |           const pageNo = Number(url.searchParams.get('page') || 1)
  443 |           return ok({
  444 |             items:
  445 |               pageNo === 1
  446 |                 ? [current, ...Array.from({ length: 9 }, (_, i) => ({ ...shift, enabled: false, id: String(i + 2) }))]
  447 |                 : [{ ...shift, days: [1, 2, 3, 4, 5, 6, 7], start: '08:00', end: '20:00', id: '11' }],
  448 |             total: 11,
  449 |             page: pageNo,
  450 |             size: 10,
  451 |             gaps: [{ day: 1, start: '02:00', end: '08:00' }],
  452 |             zone: 'Asia/Shanghai',
  453 |           })
  454 |         }
  455 |         if (url.pathname === '/api/admin/dispatch/duty/1' && route.request().method() === 'PUT') {
  456 |           saves++
  457 |           const input = route.request().postDataJSON()
  458 |           expect(input).toMatchObject({
  459 |             days: [7],
  460 |             start: '23:00',
  461 |             end: '02:00',
  462 |             primaryId: '203',
  463 |             backupId: '202',
  464 |             version: 1,
  465 |           })
  466 |           if (saves === 1)
  467 |             return route.fulfill({
  468 |               status: 409,
  469 |               json: { code: 40901, message: 'DUTY_OVERLAP: 该值班时段与现有班次重叠' },
  470 |             })
  471 |           current = { ...current, primaryId: '203', primaryName: '候选维修工', version: 2 }
  472 |           return ok(current)
  473 |         }
  474 |         return route.abort()
  475 |       },
  476 |     )
  477 |     await page.goto('/admin/dispatch/duty')
```