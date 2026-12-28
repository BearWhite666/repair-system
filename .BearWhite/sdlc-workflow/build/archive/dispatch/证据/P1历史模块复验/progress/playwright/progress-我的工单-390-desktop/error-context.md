# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: progress.spec.ts >> 我的工单 390
- Location: e2e\progress.spec.ts:4:3

# Error details

```
Error: expect(received).toBe(expected) // Object.is equality

Expected: "mine"
Received: null
```

```
Error: expect(locator).toHaveCount(expected) failed

Locator:  locator('main a[href^="/user/orders/"]')
Expected: 5
Received: 3

Call log:
  - Expect "toHaveCount" locator('main a[href^="/user/orders/"]') with timeout 5000ms
  - waiting for locator('main a[href^="/user/orders/"]')
    2 × locator resolved to 3 elements
      - unexpected value "3"
  - Test ended.

```

# Page snapshot

```yaml
- generic [ref=e3]:
  - banner [ref=e4]:
    - generic [ref=e5]:
      - link "校园报修" [ref=e6] [cursor=pointer]:
        - /url: /user/home
      - generic [ref=e7]:
        - button "切换到暗色" [ref=e8] [cursor=pointer]
        - button "通知" [ref=e12] [cursor=pointer]
  - main [ref=e15]:
    - generic [ref=e16]:
      - heading "晚上好，陈同学" [level=1] [ref=e17]
      - paragraph [ref=e18]: 校园里的小问题，我们一起解决。
      - link "我要报修" [ref=e19] [cursor=pointer]:
        - /url: /user/report
    - generic [ref=e22]:
      - link [ref=e23] [cursor=pointer]:
        - /url: /user/orders
        - heading "我的工单" [level=2] [ref=e27]
      - link [ref=e28] [cursor=pointer]:
        - /url: /user/ai
        - heading "AI 故障诊断" [level=2] [ref=e32]
      - link [ref=e33] [cursor=pointer]:
        - /url: /user/help
        - heading "自助排查" [level=2] [ref=e37]
      - link [ref=e38] [cursor=pointer]:
        - /url: /user/messages
        - heading "消息中心" [level=2] [ref=e42]
    - generic [ref=e43]:
      - generic [ref=e44]:
        - generic [ref=e45]:
          - heading "最近报修" [level=2] [ref=e46]
          - link "查看全部" [active] [ref=e47] [cursor=pointer]:
            - /url: /user/orders
        - generic [ref=e50]:
          - link "宿舍吸顶灯一直闪烁 松园 3 栋 · 301 室 今天 18:07 维修中" [ref=e51] [cursor=pointer]:
            - /url: /user/orders/1
            - generic [ref=e54]:
              - paragraph [ref=e55]: 宿舍吸顶灯一直闪烁
              - paragraph [ref=e56]:
                - generic [ref=e57]: 松园 3 栋 · 301 室
                - time [ref=e58]: 今天 18:07
            - generic [ref=e59]: 维修中
          - link "洗手池水龙头漏水 教学楼 A 座 · 二楼 昨天 18:07 待处理" [ref=e61] [cursor=pointer]:
            - /url: /user/orders/2
            - generic [ref=e64]:
              - paragraph [ref=e65]: 洗手池水龙头漏水
              - paragraph [ref=e66]:
                - generic [ref=e67]: 教学楼 A 座 · 二楼
                - time [ref=e68]: 昨天 18:07
            - generic [ref=e69]: 待处理
          - link "无线网络无法连接 图书馆 · 三楼 12月25日 18:07 待确认" [ref=e71] [cursor=pointer]:
            - /url: /user/orders/3
            - generic [ref=e74]:
              - paragraph [ref=e75]: 无线网络无法连接
              - paragraph [ref=e76]:
                - generic [ref=e77]: 图书馆 · 三楼
                - time [ref=e78]: 12月25日 18:07
            - generic [ref=e79]: 待确认
      - generic [ref=e81]:
        - generic [ref=e82]:
          - heading "常见问题" [level=2] [ref=e83]
          - link "更多" [ref=e84] [cursor=pointer]:
            - /url: /user/help
        - generic [ref=e87]:
          - button "宿舍突然断电怎么办？" [ref=e89] [cursor=pointer]
          - button "如何保留报修凭证？" [ref=e98] [cursor=pointer]
          - button "空调不制冷怎么描述？" [ref=e107] [cursor=pointer]
          - button "现场照片或视频有哪些限制？" [ref=e116] [cursor=pointer]
  - navigation [ref=e124]:
    - link "首页" [ref=e125] [cursor=pointer]:
      - /url: /user/home
    - link "工单" [ref=e128] [cursor=pointer]:
      - /url: /user/orders
    - link "报修" [ref=e131] [cursor=pointer]:
      - /url: /user/report
    - link "AI 助手" [ref=e134] [cursor=pointer]:
      - /url: /user/ai
    - link "我的" [ref=e137] [cursor=pointer]:
      - /url: /user/me
```

# Test source

```ts
  1   | import { test, expect } from '@playwright/test'
  2   | import { resolve } from 'node:path'
  3   | for (const width of [1440, 768, 390, 320]) {
  4   |   test('我的工单 ' + width, async ({ page }) => {
  5   |     await page.setViewportSize({ width, height: width < 768 ? 844 : 930 })
  6   |     await page.addInitScript(() => localStorage.setItem('bx_token', 'test'))
  7   |     const items = ['宿舍吸顶灯一直闪烁', '洗手池水龙头漏水', '无线网络无法连接', '走廊感应灯不亮', '淋浴间排水慢'].map(
  8   |       (title, i) => ({
  9   |         title,
  10  |         id: String(i + 1),
  11  |         categoryName: ['照明电路', '给排水', '网络', '照明电路', '给排水'][i],
  12  |         categoryId: String([1, 2, 3, 1, 2][i]),
  13  |         ticketNo: 'RP20261220-ABC00' + i,
  14  |         priority: 'NORMAL',
  15  |         building: ['松园 3 栋', '教学楼 A 座', '图书馆', '松园 3 栋', '松园 3 栋'][i],
  16  |         room: ['301 室', '二楼', '三楼', '南侧', '301 室'][i],
  17  |         status: ['PROCESSING', 'PENDING', 'PENDING_CONFIRM', 'COMPLETED', 'COMPLETED'][i],
  18  |         createdAt: new Date(Date.now() - i * 86400000 - 3600000).toISOString(),
  19  |       }),
  20  |     )
  21  |     let fail = false
  22  |     let emptyForProcessing = false
  23  |     await page.route(
  24  |       (url) => url.pathname.startsWith('/api/'),
  25  |       async (route) => {
  26  |         const { pathname, searchParams: q } = new URL(route.request().url())
  27  |         const ok = (data: unknown) => route.fulfill({ json: { data, code: 0, message: 'ok' } })
  28  |         if (pathname === '/api/auth/me')
  29  |           return ok({ id: 100, displayName: '陈同学', roles: ['REPORTER'], permissions: [], mustChangePassword: false })
  30  |         if (pathname === '/api/emergencies/capability') return ok(null)
  31  |         expect(q.get('scope')).toBe('mine')
  32  |         if (pathname === '/api/tickets') {
  33  |           if (fail) return route.abort()
  34  |           const rows = (emptyForProcessing && q.get('status') === 'PROCESSING' ? [] : items)
  35  |             .filter((x) => !q.get('status') || x.status === q.get('status'))
  36  |             .slice(0, Number(q.get('size') || 10))
  37  |           return ok({ result: { items: rows, total: rows.length }, categories: [{ name: '照明电路', id: '1' }] })
  38  |         }
  39  |         const row = items[Number(pathname.split('/')[3]) - 1]
  40  |         if (!row) return route.fulfill({ status: 403, json: { code: 40301, message: '无权查看此工单' } })
  41  |         if (pathname.endsWith('timeline') && row.id === '3') return ok([])
  42  |         if (pathname.endsWith('timeline'))
  43  |           return ok(
  44  |             ['CREATE', 'ASSIGN', 'START'].slice(0, row.id === '2' ? 1 : 3).map((action, i) => ({
  45  |               action,
  46  |               toStatus: ['PENDING', 'ASSIGNED', 'PROCESSING'][i],
  47  |               actorName: ['陈同学', '调度员', '王师傅'][i],
  48  |               remark:
  49  |                 ['', '已安排王师傅上门检查', '需要更换灯具，正在领取配件'][i] +
  50  |                 (row.id === '1' && i === 2
  51  |                   ? '\n' + '已检查开关与接线，确认灯具本体有故障。楼层照明仍可使用，待领取同规格配件后再更换。'
  52  |                   : ''),
  53  |               createdAt: new Date(Date.now() - (3 - i) * 1200000).toISOString(),
  54  |             })),
  55  |           )
  56  |         return ok({
  57  |           ...row,
  58  |           assigneeName: row.id === '2' ? null : '王师傅',
  59  |           description:
  60  |             row.id === '2'
  61  |               ? '二楼洗手池的水龙头关紧后仍持续滴水，台面已经积水。漏水点在靠窗的第二个洗手池，其他水龙头可以正常使用。'
  62  |               : '打开开关后，靠窗的吸顶灯持续闪烁。',
  63  |         })
  64  |       },
  65  |     )
  66  |     async function shot(state: string) {
  67  |       expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  68  |       if (process.env.PROGRESS_SHOTS)
  69  |         await page.screenshot({
  70  |           path: resolve(process.env.PROGRESS_SHOTS, state + '-' + width + '.png'),
  71  |           animations: 'disabled',
  72  |           fullPage: true,
  73  |         })
  74  |     }
  75  |     await page.goto('/user/home')
  76  |     await expect(page.locator('main a[href^="/user/orders/"]')).toHaveCount(3)
  77  |     await shot('home')
  78  |     await page.getByText('查看全部', { exact: true }).first().click()
  79  |     const rows = page.locator('main a[href^="/user/orders/"]')
> 80  |     await expect(rows).toHaveCount(5)
      |                        ^ Error: expect(locator).toHaveCount(expected) failed
  81  |     const statusFilter = page.getByRole('group', { name: '工单状态筛选' })
  82  |     await expect(statusFilter.getByRole('button')).toHaveCount(5)
  83  |     await expect(statusFilter.getByRole('button', { name: '全部' })).toHaveAttribute('aria-pressed', 'true')
  84  |     expect(await statusFilter.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true)
  85  |     if (width > 900) {
  86  |       const alignment = await statusFilter.evaluate((el) => {
  87  |         const bar = el.getBoundingClientRect()
  88  |         const wrapper = el.parentElement!
  89  |         const parent = wrapper.getBoundingClientRect()
  90  |         const css = getComputedStyle(wrapper)
  91  |         return (
  92  |           Math.abs(bar.left - (parent.left + parseFloat(css.paddingLeft))) <= 1 &&
  93  |           Math.abs(bar.right - (parent.right - parseFloat(css.paddingRight))) <= 1
  94  |         )
  95  |       })
  96  |       expect(alignment).toBe(true)
  97  |     }
  98  |     if (width < 768) {
  99  |       expect(
  100 |         await statusFilter
  101 |           .getByRole('button')
  102 |           .first()
  103 |           .evaluate((el) => el.getBoundingClientRect().height),
  104 |       ).toBeGreaterThanOrEqual(44)
  105 |     }
  106 |     if (width > 900) await expect(page.getByText('维修进度')).toBeVisible()
  107 |     await expect(rows.first()).toContainText('维修中')
  108 |     await shot('default')
  109 |     await rows.first().click()
  110 |     const progress = page.getByRole('region', { name: '维修进度' })
  111 |     const history = progress.getByRole('list', { name: '处理记录' })
  112 |     await expect(progress.getByText('当前状态')).toBeVisible()
  113 |     await expect(progress.getByText('维修中', { exact: true })).toBeVisible()
  114 |     await expect(page.getByText(/维修工 · 王师傅/)).toHaveCount(1)
  115 |     await expect(history.getByRole('listitem').first()).toContainText('开始维修')
  116 |     await expect(history.getByRole('listitem').last()).toContainText('提交报修')
  117 |     await expect(history.locator('time[datetime]')).toHaveCount(3)
  118 |     await shot('detail')
  119 |     await page.emulateMedia({ colorScheme: 'dark' })
  120 |     await shot('dark')
  121 |     await page.emulateMedia({ colorScheme: 'light' })
  122 |     if (width <= 900) await page.getByText('返回我的工单').click()
  123 |     await page.getByRole('button', { name: '待处理' }).click()
  124 |     await expect(rows).toHaveCount(1)
  125 |     await expect(statusFilter.getByRole('button', { name: '待处理' })).toHaveAttribute('aria-pressed', 'true')
  126 |     await rows.first().click()
  127 |     await expect(page.getByText('等待分配维修工')).toHaveCount(1)
  128 |     await expect(history.getByRole('listitem')).toHaveCount(1)
  129 |     await expect(history).not.toContainText('开始维修')
  130 |     await shot('pending')
  131 |     if (width <= 900) await page.getByText('返回我的工单').click()
  132 |     await expect(page).toHaveURL(/status=PENDING/)
  133 |     await page.goto('/user/orders?status=PENDING&categoryId=1&date=2026-12-20')
  134 |     await expect(page.getByPlaceholder('不限时间')).toHaveValue('2026-12-20')
  135 |     await page.getByPlaceholder('不限时间').click()
  136 |     const calendar = page.locator('.el-picker-panel.el-date-picker')
  137 |     await expect(calendar).toBeVisible()
  138 |     await expect(calendar.getByText(/2026\s*年/)).toBeVisible()
  139 |     await expect(calendar.getByText(/^12\s*月$/)).toBeVisible()
  140 |     await expect(calendar.getByText('日', { exact: true })).toBeVisible()
  141 |     await expect(calendar.getByText('六', { exact: true })).toBeVisible()
  142 |     await expect(calendar.getByRole('button', { name: '上个月' })).toBeVisible()
  143 |     await expect(calendar).not.toContainText(/December|Sun|Sat/)
  144 |     await shot('calendar-zh-cn')
  145 |     await calendar.locator('.el-date-table td.available').getByText('21', { exact: true }).click()
  146 |     await expect(page.getByPlaceholder('不限时间')).toHaveValue('2026-12-21')
  147 |     await expect(page).toHaveURL(/date=2026-12-21/)
  148 | 
  149 |     await expect(rows).toHaveCount(1)
  150 |     await page.goto('/user/orders/3')
  151 |     await expect(progress.getByText('等待确认', { exact: true })).toBeVisible()
  152 |     await expect(progress.getByText('暂无处理记录')).toBeVisible()
  153 |     await expect(history).toHaveCount(0)
  154 |     await shot('history-empty')
  155 |     await page.goto('/user/orders/88')
  156 |     await expect(page.getByText(/无权查看/)).toBeVisible()
  157 |     await shot('error')
  158 |     await page.goto('/user/orders?status=REJECTED')
  159 |     await expect(page.getByText('清空筛选')).toBeVisible()
  160 |     await shot('empty')
  161 |     fail = true
  162 |     await page.getByText('清空筛选').click()
  163 |     await expect(page.getByText('重试')).toBeVisible()
  164 |     fail = false
  165 |     await page.getByText('重试').click()
  166 |     await expect(rows).toHaveCount(5)
  167 |     if (width > 900) {
  168 |       const geometry = () =>
  169 |         statusFilter.evaluate((el) => {
  170 |           const track = el.getBoundingClientRect()
  171 |           return [
  172 |             track.x,
  173 |             track.y,
  174 |             track.width,
  175 |             track.height,
  176 |             ...Array.from(el.querySelectorAll('button')).flatMap((button) => {
  177 |               const rect = button.getBoundingClientRect()
  178 |               return [rect.x, rect.width]
  179 |             }),
  180 |           ]
```