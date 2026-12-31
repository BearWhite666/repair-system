import { expect, type Page } from '@playwright/test'
import { test } from '../fixtures/system'
import { building, get, order, read, signIn, type Ticket } from '../helpers/system'
interface KbDetail {
  entry: { id: string; revision: number; activeVersion: number | null }
}
interface TicketPage {
  result: { total: number }
}
interface AuditPage {
  rows: { action: string; resourceId: string | null; result: string }[]
}

async function post<T>(page: Page, path: string, data: object, status = 200): Promise<T> {
  const token = await page.evaluate(() => localStorage.getItem('bx_token'))
  const response = await page.request.post(new URL('/api' + path, page.url()).href, {
    headers: { Authorization: 'Bearer ' + token },
    data,
  })
  expect(response.status(), path).toBe(status)
  const payload = await response.json()
  expect(payload.code).toBe(0)
  return payload.data as T
}

async function ticketCount(page: Page) {
  const [active, history] = await Promise.all([
    read<TicketPage>(page, '/tickets?scope=mine&bucket=active'),
    read<TicketPage>(page, '/tickets?scope=mine&bucket=history'),
  ])
  return active.result.total + history.result.total
}

test('SYS-16 知识发布可见、停用拒读，帮助中心只交接可编辑草稿', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const categories = await read<{ id: string; name: string }[]>(admin, '/categories')
  const category = categories.find((item) => item.name === '照明')
  expect(category).toBeTruthy()
  const categoryId = category!.id
  const root = '/admin/kb/'
  const question = '系统测试照明观察问题'
  const base = {
    title: question,
    primaryCategoryId: categoryId,
    categoryIds: [],
    sortOrder: 0,
    keywords: ['照明'],
    actions: [],
    sourceReference: '隔离系统测试合成知识内容',
    verificationNote: '隔离测试仅核验可见位置，不执行设备操作',
    tools: [],
    userDoable: false,
    approved: true,
  }
  const createdAction = await post<KbDetail>(
    admin,
    root + 'actions',
    {
      ...base,
      title: '系统测试记录位置',
      actionTemplate: 'OBSERVE_LOCATION',
      actionRisk: 'LOW',
      userDoable: true,
    },
    201,
  )
  const publishedAction = await post<KbDetail>(admin, root + 'actions/' + createdAction.entry.id + '/publish', {
    expectedRevision: createdAction.entry.revision,
  })
  const draft = await post<KbDetail>(
    admin,
    root + 'faqs',
    {
      ...base,
      actions: [{ actionId: publishedAction.entry.id, version: publishedAction.entry.activeVersion }],
    },
    201,
  )
  expect((await get(page, '/faqs/' + draft.entry.id)).status()).toBe(404)
  expect((await get(page, root + 'faqs')).status()).toBe(403)
  const published = await post<KbDetail>(admin, root + 'faqs/' + draft.entry.id + '/publish', {
    expectedRevision: draft.entry.revision,
  })
  const audit = await read<AuditPage>(
    admin,
    `/admin/audit-logs?action=KB_PUBLISH&resourceType=KB_FAQ&resourceId=${published.entry.id}&result=SUCCESS`,
  )
  expect(audit.rows).toEqual(
    expect.arrayContaining([
      expect.objectContaining({ action: 'KB_PUBLISH', resourceId: published.entry.id, result: 'SUCCESS' }),
    ]),
  )
  const before = await ticketCount(page)
  const reportWrites: string[] = []
  page.on('request', (request) => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === '/api/reports')
      reportWrites.push(request.url())
  })
  await page.goto('/user/help/' + published.entry.id)
  await expect(page.getByText(question, { exact: true }).first()).toBeVisible()
  await expect(page.getByText('从安全位置记录问题所在楼栋、楼层和房间号。')).toBeVisible()
  expect(await ticketCount(page)).toBe(before)
  await page.getByRole('button', { name: '未解决，去报修' }).click()
  await expect(page).toHaveURL(/\/user\/report(?:\?.*)?$/)
  await expect(page.getByText('来自帮助中心', { exact: true })).toBeVisible()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue(question)
  expect(reportWrites).toHaveLength(0)
  expect(await ticketCount(page)).toBe(before)
  const edited = '系统测试已核对照明报修'
  await page.getByPlaceholder('简要概括故障').fill(edited)
  await page.locator('.report-form .el-select__input:not([readonly])').click()
  await page.getByRole('option', { name: new RegExp(building) }).click()
  await page.getByPlaceholder('例如：301 室、三楼西侧').fill('216 室')
  const [response] = await Promise.all([
    page.waitForResponse(
      (result) => result.request().method() === 'POST' && new URL(result.url()).pathname === '/api/reports',
    ),
    page.getByRole('button', { name: '提交报修', exact: true }).click(),
  ])
  expect(response.status()).toBe(201)
  const receipt = (await response.json()).data as Ticket
  expect((await order(page, receipt.id)).title).toBe(edited)
  expect(reportWrites).toHaveLength(1)
  expect(await ticketCount(page)).toBe(before + 1)
  await post<KbDetail>(admin, root + 'faqs/' + published.entry.id + '/disable', {
    expectedRevision: published.entry.revision,
  })
  expect((await get(page, '/faqs/' + published.entry.id)).status()).toBe(404)
})
