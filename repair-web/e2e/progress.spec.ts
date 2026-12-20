import { test, expect } from '@playwright/test'
import { resolve } from 'node:path'
for (const width of [1440, 768, 390, 320]) {
  test('我的工单 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 930 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'test'))
    const items = ['宿舍吸顶灯一直闪烁', '洗手池水龙头漏水', '无线网络无法连接', '走廊感应灯不亮', '淋浴间排水慢'].map(
      (title, i) => ({
        title,
        id: String(i + 1),
        categoryName: ['照明电路', '给排水', '网络', '照明电路', '给排水'][i],
        categoryId: String([1, 2, 3, 1, 2][i]),
        ticketNo: 'RP20261220-ABC00' + i,
        priority: 'NORMAL',
        building: ['松园 3 栋', '教学楼 A 座', '图书馆', '松园 3 栋', '松园 3 栋'][i],
        room: ['301 室', '二楼', '三楼', '南侧', '301 室'][i],
        status: ['PROCESSING', 'PENDING', 'PENDING_CONFIRM', 'COMPLETED', 'COMPLETED'][i],
        createdAt: new Date(Date.now() - i * 86400000 - 3600000).toISOString(),
      }),
    )
    let fail = false
    let emptyForProcessing = false
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const { pathname, searchParams: q } = new URL(route.request().url())
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0, message: 'ok' } })
        if (pathname === '/api/auth/me')
          return ok({ id: 100, displayName: '陈同学', roles: ['REPORTER'], permissions: [], mustChangePassword: false })
        expect(q.get('scope')).toBe('mine')
        if (pathname === '/api/tickets') {
          if (fail) return route.abort()
          const rows = (emptyForProcessing && q.get('status') === 'PROCESSING' ? [] : items)
            .filter((x) => !q.get('status') || x.status === q.get('status'))
            .slice(0, Number(q.get('size') || 10))
          return ok({ result: { items: rows, total: rows.length }, categories: [{ name: '照明电路', id: '1' }] })
        }
        const row = items[Number(pathname.split('/')[3]) - 1]
        if (!row) return route.fulfill({ status: 403, json: { code: 40301, message: '无权查看此工单' } })
        if (pathname.endsWith('timeline') && row.id === '3') return ok([])
        if (pathname.endsWith('timeline'))
          return ok(
            ['CREATE', 'ASSIGN', 'START'].slice(0, row.id === '2' ? 1 : 3).map((action, i) => ({
              action,
              toStatus: ['PENDING', 'ASSIGNED', 'PROCESSING'][i],
              actorName: ['陈同学', '调度员', '王师傅'][i],
              remark:
                ['', '已安排王师傅上门检查', '需要更换灯具，正在领取配件'][i] +
                (row.id === '1' && i === 2
                  ? '\n' + '已检查开关与接线，确认灯具本体有故障。楼层照明仍可使用，待领取同规格配件后再更换。'
                  : ''),
              createdAt: new Date(Date.now() - (3 - i) * 1200000).toISOString(),
            })),
          )
        return ok({
          ...row,
          assigneeName: row.id === '2' ? null : '王师傅',
          description:
            row.id === '2'
              ? '二楼洗手池的水龙头关紧后仍持续滴水，台面已经积水。漏水点在靠窗的第二个洗手池，其他水龙头可以正常使用。'
              : '打开开关后，靠窗的吸顶灯持续闪烁。',
        })
      },
    )
    async function shot(state: string) {
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
      if (process.env.PROGRESS_SHOTS)
        await page.screenshot({
          path: resolve(process.env.PROGRESS_SHOTS, state + '-' + width + '.png'),
          animations: 'disabled',
          fullPage: true,
        })
    }
    await page.goto('/user/home')
    await expect(page.locator('main a[href^="/user/orders/"]')).toHaveCount(3)
    await shot('home')
    await page.getByText('查看全部', { exact: true }).first().click()
    const rows = page.locator('main a[href^="/user/orders/"]')
    await expect(rows).toHaveCount(5)
    const statusFilter = page.getByRole('group', { name: '工单状态筛选' })
    await expect(statusFilter.getByRole('button')).toHaveCount(5)
    await expect(statusFilter.getByRole('button', { name: '全部' })).toHaveAttribute('aria-pressed', 'true')
    expect(await statusFilter.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true)
    if (width > 900) {
      const alignment = await statusFilter.evaluate((el) => {
        const bar = el.getBoundingClientRect()
        const wrapper = el.parentElement!
        const parent = wrapper.getBoundingClientRect()
        const css = getComputedStyle(wrapper)
        return (
          Math.abs(bar.left - (parent.left + parseFloat(css.paddingLeft))) <= 1 &&
          Math.abs(bar.right - (parent.right - parseFloat(css.paddingRight))) <= 1
        )
      })
      expect(alignment).toBe(true)
    }
    if (width < 768) {
      expect(
        await statusFilter
          .getByRole('button')
          .first()
          .evaluate((el) => el.getBoundingClientRect().height),
      ).toBeGreaterThanOrEqual(44)
    }
    if (width > 900) await expect(page.getByText('维修进度')).toBeVisible()
    await expect(rows.first()).toContainText('维修中')
    await shot('default')
    await rows.first().click()
    const progress = page.getByRole('region', { name: '维修进度' })
    const history = progress.getByRole('list', { name: '处理记录' })
    await expect(progress.getByText('当前状态')).toBeVisible()
    await expect(progress.getByText('维修中', { exact: true })).toBeVisible()
    await expect(page.getByText(/维修工 · 王师傅/)).toHaveCount(1)
    await expect(history.getByRole('listitem').first()).toContainText('开始维修')
    await expect(history.getByRole('listitem').last()).toContainText('提交报修')
    await expect(history.locator('time[datetime]')).toHaveCount(3)
    await shot('detail')
    await page.emulateMedia({ colorScheme: 'dark' })
    await shot('dark')
    await page.emulateMedia({ colorScheme: 'light' })
    if (width <= 900) await page.getByText('返回我的工单').click()
    await page.getByRole('button', { name: '待处理' }).click()
    await expect(rows).toHaveCount(1)
    await expect(statusFilter.getByRole('button', { name: '待处理' })).toHaveAttribute('aria-pressed', 'true')
    await rows.first().click()
    await expect(page.getByText('等待分配维修工')).toHaveCount(1)
    await expect(history.getByRole('listitem')).toHaveCount(1)
    await expect(history).not.toContainText('开始维修')
    await shot('pending')
    if (width <= 900) await page.getByText('返回我的工单').click()
    await expect(page).toHaveURL(/status=PENDING/)
    await page.goto('/user/orders?status=PENDING&categoryId=1&date=2026-12-20')
    await expect(page.getByPlaceholder('不限时间')).toHaveValue('2026-12-20')
    await page.getByPlaceholder('不限时间').click()
    const calendar = page.locator('.el-picker-panel.el-date-picker')
    await expect(calendar).toBeVisible()
    await expect(calendar.getByText(/2026\s*年/)).toBeVisible()
    await expect(calendar.getByText(/^12\s*月$/)).toBeVisible()
    await expect(calendar.getByText('日', { exact: true })).toBeVisible()
    await expect(calendar.getByText('六', { exact: true })).toBeVisible()
    await expect(calendar.getByRole('button', { name: '上个月' })).toBeVisible()
    await expect(calendar).not.toContainText(/December|Sun|Sat/)
    await shot('calendar-zh-cn')
    await calendar.locator('.el-date-table td.available').getByText('21', { exact: true }).click()
    await expect(page.getByPlaceholder('不限时间')).toHaveValue('2026-12-21')
    await expect(page).toHaveURL(/date=2026-12-21/)

    await expect(rows).toHaveCount(1)
    await page.goto('/user/orders/3')
    await expect(progress.getByText('等待确认', { exact: true })).toBeVisible()
    await expect(progress.getByText('暂无处理记录')).toBeVisible()
    await expect(history).toHaveCount(0)
    await shot('history-empty')
    await page.goto('/user/orders/88')
    await expect(page.getByText(/无权查看/)).toBeVisible()
    await shot('error')
    await page.goto('/user/orders?status=REJECTED')
    await expect(page.getByText('清空筛选')).toBeVisible()
    await shot('empty')
    fail = true
    await page.getByText('清空筛选').click()
    await expect(page.getByText('重试')).toBeVisible()
    fail = false
    await page.getByText('重试').click()
    await expect(rows).toHaveCount(5)
    if (width > 900) {
      const geometry = () =>
        statusFilter.evaluate((el) => {
          const track = el.getBoundingClientRect()
          return [
            track.x,
            track.y,
            track.width,
            track.height,
            ...Array.from(el.querySelectorAll('button')).flatMap((button) => {
              const rect = button.getBoundingClientRect()
              return [rect.x, rect.width]
            }),
          ]
        })
      const detail = page.getByRole('region', { name: '工单详情' })
      await expect(detail.getByText('维修进度')).toBeVisible()
      const withDetail = await geometry()
      emptyForProcessing = true
      await statusFilter.getByRole('button', { name: '维修中' }).click()
      await expect(page.getByText('没有符合条件的工单')).toBeVisible()
      await expect(detail).toBeHidden()
      await expect(statusFilter.getByRole('button', { name: '维修中' })).toHaveAttribute('aria-pressed', 'true')
      const withoutDetail = await geometry()
      expect(withoutDetail.every((value, index) => Math.abs(value - withDetail[index]) <= 1)).toBe(true)
      await shot('status-empty-stable')
      await statusFilter.getByRole('button', { name: '全部' }).click()
      await expect(detail.getByText('维修进度')).toBeVisible()
      const restored = await geometry()
      expect(restored.every((value, index) => Math.abs(value - withDetail[index]) <= 1)).toBe(true)
    }
  })
}
