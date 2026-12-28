# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: users.spec.ts >> user management and import layout at 768
- Location: e2e\users.spec.ts:41:3

# Error details

```
Error: expect(locator).toContainText(expected) failed

Locator: getByRole('dialog', { name: '批量导入' }).getByRole('status')
Expected substring: "导入中"
Timeout: 5000ms
Error: element(s) not found

Call log:
  - Expect "toContainText" getByRole('dialog', { name: '批量导入' }).getByRole('status') with timeout 5000ms
  - waiting for getByRole('dialog', { name: '批量导入' }).getByRole('status')
    - waiting for navigation to finish...
    - navigated to "http://127.0.0.1:5203/admin/users/import#import-history"

```

```yaml
- complementary:
  - navigation "管理导航":
    - list "尚未开放的工作空间模块":
      - listitem "工作台（暂未开放）"
      - listitem "工单管理（暂未开放）"
    - link "调度安排":
      - /url: /admin/dispatch
    - link "用户管理":
      - /url: /admin/users
    - link "故障分类":
      - /url: /admin/categories
  - button "管理员账号菜单"
- banner:
  - button "展开侧栏"
  - text: 系统管理 用户管理 / 导入用户
  - button "切换到暗色"
  - button "通知"
  - button "帮助"
- main:
  - heading "导入用户" [level=1]
  - paragraph: 批量添加用户，查看每次导入的处理结果。
  - link "返回用户管理":
    - /url: /admin/users
  - button "批量导入"
  - region "我的导入记录":
    - heading "我的导入记录" [level=2]
    - text: 1 条
    - button "刷新"
    - table:
      - rowgroup:
        - row "任务编号 状态 已处理 导入结果 操作":
          - columnheader "任务编号"
          - columnheader "状态"
          - columnheader "已处理"
          - columnheader "导入结果"
          - columnheader "操作"
      - rowgroup:
        - row "任务 a7c3e0b1-job 处理完成 2 / 2 成功 1 失败 1 查看结果":
          - cell "任务 a7c3e0b1-job": a7c3e0b1
          - cell "处理完成"
          - cell "2 / 2"
          - cell "成功 1 失败 1"
          - cell "查看结果":
            - button "查看结果"
    - text: 共 1 条
    - button "Go to previous page" [disabled]:
      - img
    - list:
      - listitem "page 1": "1"
    - button "Go to next page" [disabled]:
      - img
```

# Test source

```ts
  385 |         if (!position) throw new Error('Missing toolbar action')
  386 |         expect(position.x).toBeGreaterThanOrEqual(0)
  387 |         expect(position.x + position.width).toBeLessThanOrEqual(viewport + 0.5)
  388 |       }
  389 |     }
  390 |     await assertToolbarFits(width)
  391 |     if (width === 390) {
  392 |       await page.setViewportSize({ width: 320, height: 844 })
  393 |       await assertToolbarFits(320)
  394 |       await page.setViewportSize({ width, height: 844 })
  395 |     }
  396 |     await shot('import-toolbar')
  397 |     await openImport.click()
  398 |     const importModal = page.getByRole('dialog')
  399 |     await expect(importModal).toContainText('确认导入')
  400 |     await expect(importModal.getByRole('link', { name: /导入记录|全部记录/ })).toHaveCount(0)
  401 |     const cancelImport = importModal.getByRole('button', { name: '取消', exact: true })
  402 |     const confirmImport = importModal.getByRole('button', { name: '确认导入' })
  403 |     await expect(cancelImport).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
  404 |     await expect(cancelImport).toHaveCSS('border-top-style', 'solid')
  405 |     const confirmSize = await confirmImport.evaluate((button) => {
  406 |       const style = getComputedStyle(button)
  407 |       return { height: style.height, radius: style.borderRadius }
  408 |     })
  409 |     await expect(cancelImport).toHaveCSS('height', confirmSize.height)
  410 |     await expect(cancelImport).toHaveCSS('border-radius', confirmSize.radius)
  411 |     await shot('upload')
  412 |     if (width === 390) {
  413 |       await cancelImport.click()
  414 |       await expect(importModal).toBeHidden()
  415 |       await page.getByRole('button', { name: '批量导入' }).click()
  416 |       await expect(importModal).toBeVisible()
  417 |     }
  418 |     await page
  419 |       .getByLabel('选择 CSV')
  420 |       .setInputFiles({ name: 'bad.csv', mimeType: 'text/csv', buffer: Buffer.from('username\ntest') })
  421 |     await expect(page.getByRole('dialog').getByRole('alert')).toContainText('首行缺少 8 列')
  422 |     await expect(page.getByRole('button', { name: '确认导入' })).toBeDisabled()
  423 |     await shot('upload-validation')
  424 |     if (width === 1440) {
  425 |       await page.getByLabel('选择 CSV').setInputFiles({
  426 |         name: 'preview.csv',
  427 |         mimeType: 'text/csv',
  428 |         buffer: Buffer.from(
  429 |           'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\nfirst,测试一,STUDENT,2026,0317,,,REPORTER,one\nsecond,测试二,STUDENT,2026,0317,,"第一行\n第二行",REPORTER,two\n',
  430 |         ),
  431 |       })
  432 |       await expect(page.getByRole('dialog').getByRole('status')).toContainText('检测到 2 条记录')
  433 |       await expect(page.getByRole('button', { name: '导入 2 条' })).toBeEnabled()
  434 |       await shot('upload-ready')
  435 |     }
  436 |     if (width === 1440) {
  437 |       await importModal.getByRole('button', { name: '导入 2 条' }).click()
  438 |       const allRecords = importModal.getByRole('link', { name: '查看全部记录' })
  439 |       await expect(allRecords).toBeHidden()
  440 |       await expect(importModal.getByRole('status')).toContainText('处理完成')
  441 |       await expect(importModal.getByText('四位组织代码无效或未启用')).toBeVisible()
  442 |       await shot('import-result-link')
  443 |       await allRecords.click()
  444 |       await expect(page.getByRole('heading', { name: '我的导入记录' })).toBeFocused()
  445 |       await page.goBack()
  446 |       await expect(importHistoryLink).toBeVisible()
  447 |       await expect(importModal).toBeHidden()
  448 |     } else {
  449 |       await cancelImport.click()
  450 |       await expect(importModal).toBeHidden()
  451 |     }
  452 |     await importHistoryLink.focus()
  453 |     await importHistoryLink.press('Enter')
  454 |     await expect(page).toHaveURL(/\/admin\/users\/import#import-history$/)
  455 |     const historyHeading = page.getByRole('heading', { name: '我的导入记录' })
  456 |     await expect(historyHeading).toBeFocused()
  457 |     await expect(historyHeading).toBeInViewport()
  458 |     await expect(page.getByRole('heading', { name: '导入用户' })).toBeVisible()
  459 |     await checkWorkspace('.import-history')
  460 |     if (width >= 768) await expect.poll(async () => (await pageGeometry()).x).toBe(categoryGeometry.x)
  461 |     await expect(rail).toBeVisible()
  462 |     await expect(adminNav.getByRole('link', { name: '用户管理' })).toHaveAttribute('aria-current', 'location')
  463 |     await expect(page.getByLabel('选择 CSV')).toHaveCount(0)
  464 |     await page.getByRole('button', { name: '批量导入' }).click()
  465 |     const uploadDialog = page.getByRole('dialog', { name: '批量导入' })
  466 |     await expect(uploadDialog.getByRole('button', { name: '确认导入' })).toBeDisabled()
  467 |     await uploadDialog.getByLabel('选择 CSV').setInputFiles({
  468 |       name: '错误格式.txt',
  469 |       mimeType: 'text/plain',
  470 |       buffer: Buffer.from('bad'),
  471 |     })
  472 |     await expect(uploadDialog.getByRole('alert')).toContainText('CSV')
  473 |     await shot('import-file-error')
  474 |     await uploadDialog.getByLabel('选择 CSV').setInputFiles({
  475 |       name: 'fixture.csv',
  476 |       mimeType: 'text/csv',
  477 |       buffer: Buffer.from(
  478 |         'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\ntest,测试用户,STUDENT,2026,0317,,,REPORTER,one\n',
  479 |       ),
  480 |     })
  481 |     await uploadDialog.getByRole('button', { name: '导入 1 条' }).click()
  482 |     await expect(uploadDialog.getByRole('status')).toContainText('排队中')
  483 |     await expect(uploadDialog.getByText('检测到 1 条记录')).toHaveCount(0)
  484 |     await shot('import-queued')
> 485 |     await expect(uploadDialog.getByRole('status')).toContainText('导入中')
      |                                                    ^ Error: expect(locator).toContainText(expected) failed
  486 |     await shot('import-running')
  487 |     await expect(uploadDialog.getByRole('status')).toContainText('成功 1 · 失败 1')
  488 |     await expect(uploadDialog.getByText('四位组织代码无效或未启用')).toBeVisible()
  489 |     await page.keyboard.press('Escape')
  490 |     await expect(uploadDialog).toBeHidden()
  491 | 
  492 |     const resultButton = page.getByRole('button', { name: '查看结果' })
  493 |     if (width === 390) {
  494 |       const list = page.getByRole('list', { name: '导入记录' })
  495 |       await expect(list.getByRole('button', { name: '查看结果' })).toBeVisible()
  496 |       const position = await resultButton.boundingBox()
  497 |       expect(position!.height).toBeGreaterThanOrEqual(44)
  498 |       expect(position!.x + position!.width).toBeLessThanOrEqual(width)
  499 |     }
  500 |     await resultButton.scrollIntoViewIfNeeded()
  501 |     await shot('import-history')
  502 |     const progress = page.waitForRequest((request) => request.url().endsWith('/imports/a7c3e0b1-job'))
  503 |     const historyScroll = await page.evaluate(() => window.scrollY)
  504 |     await resultButton.focus()
  505 |     await resultButton.press('Enter')
  506 |     await progress
  507 |     const detail = page.getByRole('dialog', { name: '导入结果' })
  508 |     const failure = detail.getByText('四位组织代码无效或未启用')
  509 |     await expect(failure).toBeVisible()
  510 |     await detail.getByText('只看失败行', { exact: true }).click()
  511 |     await expect(detail.getByRole('row').filter({ hasText: user.employeeNo })).toHaveCount(0)
  512 |     await expect(failure).toBeVisible()
  513 |     expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  514 |     if (width === 390) {
  515 |       await page.setViewportSize({ width: 320, height: 844 })
  516 |       await expect
  517 |         .poll(async () =>
  518 |           detail.evaluate((el) => {
  519 |             const drawer = el.getBoundingClientRect()
  520 |             const overlay = el.parentElement!.getBoundingClientRect()
  521 |             return Math.abs(drawer.left - overlay.left) <= 1 && Math.abs(drawer.right - overlay.right) <= 1
  522 |           }),
  523 |         )
  524 |         .toBe(true)
  525 |       expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
  526 |       await page.setViewportSize({ width, height: 844 })
  527 |     }
  528 |     await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-import-' + width + '.png') })
  529 |     await page.keyboard.press('Escape')
  530 |     await expect(detail).toBeHidden()
  531 |     await expect(resultButton).toBeFocused()
  532 |     expect(await page.evaluate(() => window.scrollY)).toBe(historyScroll)
  533 | 
  534 |     await expect(page.getByRole('banner').getByText(actor.displayName, { exact: true })).toHaveCount(0)
  535 |     await expect(page.getByRole('banner').getByRole('button', { name: '退出登录' })).toHaveCount(0)
  536 |     const exit =
  537 |       width >= 1024
  538 |         ? rail.getByRole('button', { name: '退出登录' })
  539 |         : rail.getByRole('button', { name: '管理员账号菜单' })
  540 |     await expect(exit).toBeInViewport({ ratio: 1 })
  541 |     const bounds = await exit.boundingBox()
  542 |     expect(bounds!.height).toBeGreaterThanOrEqual(44)
  543 |     expect(page.viewportSize()!.height - bounds!.y - bounds!.height).toBeLessThan(30)
  544 |     async function openAccountMenu() {
  545 |       await exit.focus()
  546 |       await exit.press('Enter')
  547 |       await expect(page.getByRole('menuitem', { name: actor.displayName })).toBeVisible()
  548 |     }
  549 |     if (width < 1024) await openAccountMenu()
  550 |     await shot('sidebar-account')
  551 |     await (
  552 |       width >= 1024
  553 |         ? rail.getByRole('button', { name: '个人资料' })
  554 |         : page.getByRole('menuitem', { name: actor.displayName })
  555 |     ).click()
  556 |     const profile = page.getByRole('dialog', { name: '个人资料' })
  557 |     await expect(profile).toContainText(actor.displayName)
  558 |     await profile.getByRole('button', { name: '退出登录' }).click()
  559 |     const confirmation = page.getByRole('dialog', { name: '退出登录' })
  560 |     await expect(confirmation.getByRole('button', { name: '取消' })).toBeFocused()
  561 |     await confirmation.getByRole('button', { name: '取消' }).click()
  562 |     await expect(confirmation).toBeHidden()
  563 |     await expect(page).toHaveURL(/\/admin\/users\/import#import-history$/)
  564 |     expect(await page.evaluate(() => localStorage.getItem('bx_token'))).not.toBeNull()
  565 |     if (width < 1024) await openAccountMenu()
  566 |     const logoutRequest = page.waitForRequest(
  567 |       (request) => request.method() === 'POST' && request.url().endsWith('/api/auth/logout'),
  568 |     )
  569 |     await (width >= 1024 ? exit : page.getByRole('menuitem', { name: '退出登录' })).click()
  570 |     await confirmation.getByRole('button', { name: '确认退出' }).click()
  571 |     await logoutRequest
  572 |     await expect(page).toHaveURL(/\/login$/)
  573 |     expect(await page.evaluate(() => localStorage.getItem('bx_token'))).toBeNull()
  574 |   })
  575 | }
  576 | 
  577 | test('目录筛选、批量操作与部分失败反馈', async ({ page }, testInfo) => {
  578 |   await page.setViewportSize({ width: 1275, height: 900 })
  579 |   await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-user-ui-token'))
  580 |   const people = ['林清禾', '周明远', '许知夏', '陈予安', '沈嘉宁', '江文博', '苏雨桐'].map((name, i) => ({
  581 |     ...user,
  582 |     id: String(i + 1),
  583 |     displayName: name,
  584 |     employeeNo: [
  585 |       '2024031700001',
```