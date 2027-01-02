import { expect, type Page } from '@playwright/test'
import { test } from '../fixtures/system'
import { building, order, read, signIn, type Ticket } from '../helpers/system'

interface TicketPage {
  result: { total: number }
}

async function ticketCount(page: Page) {
  const [active, history] = await Promise.all([
    read<TicketPage>(page, '/tickets?scope=mine&bucket=active'),
    read<TicketPage>(page, '/tickets?scope=mine&bucket=history'),
  ])
  return active.result.total + history.result.total
}

test('SYS-17 诊断降级及风险短路不建立工单，只有本人提交草稿才新增一单', async ({ page }) => {
  await signIn(page, 'reporter')
  const before = await ticketCount(page)
  await page.goto('/user/report')
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(page.getByRole('heading', { name: '维修小助手' })).toBeVisible()
  // CI 启动真实离线 Python Agent，不外发请求；验证模型降级及跨页面的真实业务边界。
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('隔离系统测试普通门锁异常')
  const [offlineResponse] = await Promise.all([
    page.waitForResponse((r) => r.request().method() === 'POST' && new URL(r.url()).pathname === '/api/assistant/turn'),
    page.getByRole('button', { name: '发送消息' }).click(),
  ])
  expect(offlineResponse.status()).toBe(200)
  expect((await offlineResponse.json()).data).toMatchObject({ status: 'NEEDS_DISPATCH', source: 'OFFLINE' })
  await expect(page.getByRole('dialog', { name: '维修小助手' }).getByText('正在输入…')).toHaveCount(0)
  await expect(page.getByRole('button', { name: '提交工单' })).toBeEnabled()
  expect(await ticketCount(page)).toBe(before)
  await page.getByRole('button', { name: '提交工单' }).click()
  await expect(page).toHaveURL(/\/user\/report(?:\?.*)?$/)
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('')
  await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue('隔离系统测试普通门锁异常')
  await expect(page.getByText(/智能体尚未生成草稿/)).toBeVisible()
  await expect(page.getByText('来自 AI 故障诊断', { exact: true })).toHaveCount(0)
  expect(await ticketCount(page)).toBe(before)
  const edited = '隔离系统测试已核对普通门锁报修'
  await page.getByPlaceholder('简要概括故障').fill(edited)
  const form = page.locator('.report-form')
  await form.locator('.el-form-item').filter({ hasText: '故障分类' }).locator('.el-select__wrapper').click()
  await page.getByRole('option', { name: '照明', exact: true }).click()
  await form.locator('.el-select__input:not([readonly])').click()
  await page.getByRole('option', { name: new RegExp(building) }).click()
  await page.getByPlaceholder('例如：301 室、三楼西侧').fill('217 室')
  const [response] = await Promise.all([
    page.waitForResponse((r) => r.request().method() === 'POST' && new URL(r.url()).pathname === '/api/reports'),
    page.getByRole('button', { name: '提交报修', exact: true }).click(),
  ])
  expect(response.status()).toBe(201)
  const receipt = (await response.json()).data as Ticket
  expect((await order(page, receipt.id)).title).toBe(edited)
  expect(await ticketCount(page)).toBe(before + 1)

  await page.goto('/user/report')
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('隔离系统测试：插座冒烟')
  const [riskResponse] = await Promise.all([
    page.waitForResponse((r) => r.request().method() === 'POST' && new URL(r.url()).pathname === '/api/assistant/turn'),
    page.getByRole('button', { name: '发送消息' }).click(),
  ])
  expect(riskResponse.status()).toBe(200)
  expect((await riskResponse.json()).data).toMatchObject({ status: 'EMERGENCY', source: 'SAFETY' })
  await expect(page.getByRole('dialog', { name: '维修小助手' }).getByText('正在输入…')).toHaveCount(0)
  await expect(page.getByRole('dialog', { name: '维修小助手' }).getByText(/风险|危险/)).toBeVisible()
  await expect(page.getByText(/参考常见问题：/)).toHaveCount(0)
  await page.getByRole('button', { name: '提交工单' }).click()
  await expect(page).toHaveURL(/\/user\/report(?:\?.*)?$/)
  await expect(page.locator('.priority .el-radio-group')).toHaveAttribute('data-level', 'HIGH')
  expect(await ticketCount(page)).toBe(before + 1)
})
