# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: progress.spec.ts >> 报修人验收 1440
- Location: e2e\progress.spec.ts:206:3

# Error details

```
Test timeout of 30000ms exceeded.
```

```
Error: locator.click: Test timeout of 30000ms exceeded.
Call log:
  - waiting for getByRole('dialog', { name: '确认维修完成' }).getByRole('button', { name: '确认完成' })
    - locator resolved to <button type="button" data-v-39a6c78f="" aria-disabled="false" class="el-button el-button--primary">…</button>
  - attempting click action
    2 × waiting for element to be visible, enabled and stable
      - element is not stable
    - retrying click action
    - waiting 20ms
    2 × waiting for element to be visible, enabled and stable
      - element is not stable
    - retrying click action
      - waiting 100ms
    - waiting for element to be visible, enabled and stable
  - element was detached from the DOM, retrying

```

# Page snapshot

```yaml
- generic [ref=e3]:
  - banner [ref=e4]:
    - generic [ref=e5]:
      - link "校园报修" [ref=e6] [cursor=pointer]:
        - /url: /user/home
      - navigation [ref=e7]:
        - link "首页" [ref=e8] [cursor=pointer]:
          - /url: /user/home
        - link "我要报修" [ref=e9] [cursor=pointer]:
          - /url: /user/report
        - link "我的工单" [ref=e10] [cursor=pointer]:
          - /url: /user/orders
        - link "AI 助手" [ref=e11] [cursor=pointer]:
          - /url: /user/ai
        - link "帮助中心" [ref=e12] [cursor=pointer]:
          - /url: /user/help
      - generic [ref=e13]:
        - button "切换到暗色" [ref=e14] [cursor=pointer]
        - button "通知" [ref=e18] [cursor=pointer]
        - button "陈同学" [ref=e22] [cursor=pointer]
  - main [ref=e28]:
    - generic [ref=e29]:
      - heading "我的工单" [level=1] [ref=e30]
      - link "我要报修" [ref=e31] [cursor=pointer]:
        - /url: /user/report
    - generic [ref=e34]:
      - generic [ref=e35]:
        - group "工单状态筛选" [ref=e37]:
          - button "全部" [ref=e38] [cursor=pointer]
          - button "待处理" [ref=e39] [cursor=pointer]
          - button "维修中" [ref=e40] [cursor=pointer]
          - button "待确认" [pressed] [ref=e41] [cursor=pointer]
          - button "已完成" [ref=e42] [cursor=pointer]
        - generic [ref=e43]:
          - generic [ref=e46] [cursor=pointer]:
            - generic:
              - combobox "故障分类" [ref=e48]
              - generic [ref=e49]: 全部分类
          - combobox "报修日期" [ref=e61]
          - generic [ref=e62]: 共 1 条
        - link "无线网络无法连接 松园 3 栋 · 301 室 12月12日 12:00 待确认" [ref=e63] [cursor=pointer]:
          - /url: /user/orders/3?status=PENDING_CONFIRM
          - generic [ref=e66]:
            - paragraph [ref=e67]: 无线网络无法连接
            - paragraph [ref=e68]:
              - generic [ref=e69]: 松园 3 栋 · 301 室
              - time [ref=e70]: 12月12日 12:00
          - generic [ref=e71]: 待确认
        - generic [ref=e73]: 已显示全部工单
      - region "工单详情" [active] [ref=e75]:
        - generic [ref=e76]:
          - heading "无线网络无法连接" [level=2] [ref=e77]
          - generic [ref=e78]: 待确认
        - paragraph [ref=e80]: 工单号 RP20261220-DEMO3
        - generic [ref=e81]:
          - term [ref=e82]: 报修位置
          - definition [ref=e83]: 松园 3 栋 · 301 室
          - term [ref=e84]: 故障分类
          - definition [ref=e85]: 宿舍设施
          - term [ref=e86]: 优先级
          - definition [ref=e87]: 普通
          - term [ref=e88]: 故障描述
          - definition [ref=e89]: 打开开关后，靠窗的吸顶灯持续闪烁。
        - region "维修进度" [ref=e90]:
          - heading "维修进度" [level=3] [ref=e91]
          - generic [ref=e96]:
            - paragraph [ref=e97]: 当前状态
            - paragraph [ref=e98]: 等待确认
            - paragraph [ref=e99]: 维修工 · 王师傅
          - generic [ref=e100]:
            - generic [ref=e101]:
              - term [ref=e102]: 维修完成时间
              - definition [ref=e103]:
                - time [ref=e104]: 2026年12月22日 12:00
            - paragraph [ref=e105]:
              - generic [ref=e108]: 险情尚未解除，自动确认已暂停
            - generic [ref=e109]:
              - button "确认完成" [ref=e110] [cursor=pointer]
              - button "维修未解决" [ref=e112] [cursor=pointer]
          - heading "处理记录" [level=4] [ref=e114]
          - paragraph [ref=e115]: 暂无处理记录
```

# Test source

```ts
  261 |           const body = route.request().postDataJSON()
  262 |           expect(body).toEqual(confirming ? { version: 5 } : { version: 5, reason: '水龙头仍然持续滴水' })
  263 |           if (row.id === '3') {
  264 |             row.status = 'PROCESSING'
  265 |             row.version++
  266 |             return route.fulfill({
  267 |               status: 409,
  268 |               json: { code: 40901, message: 'TICKET_ACCEPTANCE_CONFLICT: 工单状态已更新' },
  269 |             })
  270 |           }
  271 |           if (!confirming && failRework) {
  272 |             failRework = false
  273 |             return route.fulfill({ status: 503, json: { code: 50301, message: '暂时无法提交，请重试' } })
  274 |           }
  275 |           row.status = confirming ? 'COMPLETED' : 'PROCESSING'
  276 |           row.confirmationMethod = confirming ? 'MANUAL' : undefined
  277 |           row.confirmedAt = confirming ? start.toISOString() : undefined
  278 |           row.version++
  279 |           history.set(row.id, [
  280 |             {
  281 |               action: confirming ? 'TICKET_CONFIRMED' : 'TICKET_REWORK_REQUESTED',
  282 |               toStatus: row.status,
  283 |               createdAt: start.toISOString(),
  284 |               remark: body.reason,
  285 |             },
  286 |           ])
  287 |           return ok({ status: row.status, version: row.version })
  288 |         }
  289 |         return ok({ ...row, canConfirm: row.status === 'PENDING_CONFIRM' })
  290 |       },
  291 |     )
  292 | 
  293 |     async function shot(name: string) {
  294 |       expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  295 |       if (process.env.ACCEPTANCE_SHOTS) {
  296 |         await page.screenshot({
  297 |           path: resolve(process.env.ACCEPTANCE_SHOTS, name + '-' + width + '.png'),
  298 |           fullPage: true,
  299 |           animations: 'disabled',
  300 |         })
  301 |       }
  302 |     }
  303 |     const detail = page.getByRole('region', { name: '工单详情' })
  304 |     const pendingRows = page.locator('main a[href^="/user/orders/"]')
  305 |     await page.goto(width === 1440 ? '/user/orders?status=PENDING_CONFIRM' : '/user/orders/1?status=PENDING_CONFIRM')
  306 |     await expect(detail.getByText('维修完成时间')).toBeVisible()
  307 |     await expect(detail.getByText('自动确认时间')).toBeVisible()
  308 |     const countdown = detail.getByText(/^剩余 /)
  309 |     await expect(countdown).toHaveText(width === 1440 ? '剩余 10 天' : '剩余 2 天 30 分钟')
  310 |     if (width === 1440) await expect(countdown.locator('..')).not.toHaveClass(/text-warning-fg/)
  311 |     else await expect(countdown.locator('..')).toHaveClass(/text-warning-fg/)
  312 |     await shot('待确认')
  313 | 
  314 |     await detail.getByRole('button', { name: '确认完成' }).click()
  315 |     const confirmDialog = page.getByRole('dialog', { name: '确认维修完成' })
  316 |     await expect(confirmDialog).toBeVisible()
  317 |     await shot('二次确认')
  318 |     await page.keyboard.press('Escape')
  319 |     await expect(confirmDialog).toBeHidden()
  320 |     expect(writes).toBe(0)
  321 |     await detail.getByRole('button', { name: '确认完成' }).click()
  322 |     await confirmDialog.getByRole('button', { name: '确认完成' }).click()
  323 |     await expect(detail.getByText('报修人已确认')).toBeVisible()
  324 |     await expect(detail.getByRole('list', { name: '处理记录' })).toContainText('确认完成')
  325 |     await expect(detail.getByRole('button', { name: '确认完成' })).toHaveCount(0)
  326 |     await expect(page.getByText('已确认维修完成')).toBeVisible()
  327 |     await shot('手动完成')
  328 |     await expect(page.getByText('已确认维修完成')).toBeHidden()
  329 |     if (width <= 900) await page.getByText('返回我的工单').click()
  330 |     await expect(pendingRows).toHaveCount(2)
  331 |     await pendingRows.first().click()
  332 | 
  333 |     await detail.getByRole('button', { name: '维修未解决' }).click()
  334 |     const reworkDialog = page.getByRole('dialog', { name: '维修未解决' })
  335 |     const reason = reworkDialog.getByRole('textbox', { name: '未解决原因' })
  336 |     const reworkSubmit = reworkDialog.getByRole('button', { name: '提交返工' })
  337 |     await expect(reworkSubmit).toBeDisabled()
  338 |     await reason.fill('   ')
  339 |     await expect(reworkSubmit).toBeDisabled()
  340 |     await reason.fill('水龙头仍然持续滴水')
  341 |     await shot('填写返工原因')
  342 |     await reworkSubmit.click()
  343 |     await expect(reworkDialog.getByRole('alert')).toHaveText('暂时无法提交，请重试')
  344 |     await expect(reason).toHaveValue('水龙头仍然持续滴水')
  345 |     await reworkSubmit.click()
  346 |     await expect(detail.getByRole('list', { name: '处理记录' })).toContainText('水龙头仍然持续滴水')
  347 |     await expect(detail.getByText('维修工 · 王师傅')).toBeVisible()
  348 |     await expect(detail.getByText('维修中', { exact: true })).toHaveCount(2)
  349 |     await expect(page.getByText('已退回原维修工')).toBeVisible()
  350 |     await shot('已退回维修')
  351 |     await expect(page.getByText('已退回原维修工')).toBeHidden()
  352 |     if (width <= 900) await page.getByText('返回我的工单').click()
  353 |     await expect(pendingRows).toHaveCount(1)
  354 |     await pendingRows.first().click()
  355 |     await expect(detail.getByText('险情尚未解除，自动确认已暂停')).toBeVisible()
  356 |     await expect(detail.getByText('自动确认时间')).toHaveCount(0)
  357 |     await expect(detail.getByRole('button', { name: '确认完成' })).toBeVisible()
  358 |     if (width === 390) await page.emulateMedia({ colorScheme: 'dark' })
  359 |     await shot('暂停自动确认')
  360 |     await detail.getByRole('button', { name: '确认完成' }).click()
> 361 |     await confirmDialog.getByRole('button', { name: '确认完成' }).click()
      |                                                               ^ Error: locator.click: Test timeout of 30000ms exceeded.
  362 |     await expect(page.getByText('工单状态已更新')).toBeVisible()
  363 |     await expect(confirmDialog).toBeHidden()
  364 |     await expect(detail.getByText('维修中', { exact: true })).toHaveCount(2)
  365 | 
  366 |     await page.goto('/user/orders/4')
  367 |     await expect(detail.getByText('系统自动确认', { exact: true })).toHaveCount(2)
  368 |     await expect(detail.locator('p.text-success-fg time')).toHaveAttribute('datetime', start.toISOString())
  369 |     await expect(detail.getByRole('button', { name: '确认完成' })).toHaveCount(0)
  370 |     await shot('自动完成')
  371 |     expect(writes).toBe(4)
  372 |   })
  373 | }
  374 | 
```