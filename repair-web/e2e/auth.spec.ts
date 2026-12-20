import { expect, test, type Page } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'

const EVIDENCE_DIR = process.env.E2E_EVIDENCE_DIR ?? 'test-results/evidence'
const INITIAL_PASSWORD = 'Init#12345'
const NEW_PASSWORD = 'E2ePass1!'

/** 保存当前角色落地页与认证流程证据。 */
async function shot(page: Page, name: string) {
  fs.mkdirSync(EVIDENCE_DIR, { recursive: true })
  await page.screenshot({ path: path.join(EVIDENCE_DIR, `${name}.png`), fullPage: true, animations: 'disabled' })
}

/** 提交当前登录页，可保留来源路由。 */
async function submitLogin(page: Page, username: string, password = INITIAL_PASSWORD) {
  await page.getByLabel('学号 / 工号').fill(
    (
      {
        reporter1: '2026031700001',
        worker1: '2026031700002',
        first1: '2026031700003',
        admin1: '2026031700004',
      } as Record<string, string>
    )[username],
  )
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录', exact: true }).click()
}

/** 从登录页登录。 */
async function login(page: Page, username: string, password = INITIAL_PASSWORD) {
  await page.goto('/login')
  await submitLogin(page, username, password)
}

test.describe('TC-auth-E-01 按角色直接进入工作区', () => {
  test('维修工直接进入自己的任务入口', async ({ page }) => {
    await login(page, 'worker1')
    await expect(page).toHaveURL(/\/worker\/tasks$/)
    await expect(page.getByRole('heading', { name: '我的任务' })).toBeVisible()
    await expect(page.getByText('管理后台', { exact: true })).toHaveCount(0)
    await expect(page.getByRole('heading', { name: '登录成功' })).toHaveCount(0)
    await shot(page, 'E2E-E01-worker-landing')
  })

  test('报修人进入服务首页', async ({ page }) => {
    await login(page, 'reporter1')
    await expect(page).toHaveURL(/\/user\/home$/)
    await expect(page.locator('main').getByText('我要报修')).toBeVisible()
    await expect(page.getByText('管理后台', { exact: true })).toHaveCount(0)
    await expect(page.getByRole('heading', { name: '登录成功' })).toHaveCount(0)
    await shot(page, 'E2E-E01-reporter-landing')
  })

  test('管理员登录、刷新、访问根路径及登录页都进入现有后台', async ({ page }) => {
    await login(page, 'admin1')
    await expect(page).toHaveURL(/\/admin\/categories$/)
    await expect(page.getByRole('heading', { name: '故障分类', exact: true })).toBeVisible()
    for (const target of ['/admin/categories', '/', '/login']) {
      await page.goto(target)
      await expect(page).toHaveURL(/\/admin\/categories$/)
      await expect(page.getByRole('heading', { name: '故障分类', exact: true })).toBeVisible()
      await expect(page.getByRole('heading', { name: '登录成功' })).toHaveCount(0)
      await expect(page.getByRole('link', { name: '返回首页' })).toHaveCount(0)
    }
    await page.reload()
    await expect(page).toHaveURL(/\/admin\/categories$/)
    await expect(page.getByRole('region', { name: '分类列表' }).getByText('照明', { exact: true })).toBeVisible()
    await shot(page, 'E2E-E01-admin-landing')
  })

  test('未登录的后台深链在登录后直接恢复', async ({ page }) => {
    await page.goto('/admin/categories')
    await expect(page).toHaveURL(/\/login\?redirect=/)
    await submitLogin(page, 'admin1')
    await expect(page).toHaveURL(/\/admin\/categories$/)
    await expect(page.getByRole('heading', { name: '故障分类', exact: true })).toBeVisible()
  })
})

test.describe('TC-auth-E-02 首登改密旅程', () => {
  test('首登先改密，再直接进入对应工作区，旧密码失效', async ({ page }) => {
    await login(page, 'first1')
    await expect(page).toHaveURL(/\/change-password$/)
    await expect(page.getByRole('heading', { name: '修改初始密码' })).toBeVisible()
    await shot(page, 'E2E-E02-change-password')

    await page.getByLabel('当前密码').fill(INITIAL_PASSWORD)
    await page.getByLabel('新密码', { exact: true }).fill(NEW_PASSWORD)
    await page.getByLabel('确认新密码').fill(NEW_PASSWORD)
    await page.getByRole('button', { name: '保存并进入' }).click()
    await expect(page).toHaveURL(/\/user\/home$/)
    await expect(page.locator('main').getByText('我要报修')).toBeVisible()
    await shot(page, 'E2E-E02-workspace-after-change')

    await page.goto('/user/me')
    await page.getByRole('button', { name: '退出登录' }).click()
    await expect(page).toHaveURL(/\/login$/)
    await login(page, 'first1', NEW_PASSWORD)
    await expect(page).toHaveURL(/\/user\/home$/)
    await page.goto('/user/me')
    await page.getByRole('button', { name: '退出登录' }).click()
    await expect(page).toHaveURL(/\/login$/)
    await login(page, 'first1')
    await expect(page.locator('main [role="alert"]')).toContainText('学号、工号或密码错误')
    await expect(page).toHaveURL(/\/login$/)
    await shot(page, 'E2E-E02-old-password-rejected')
  })
})

test('学工号只接受13位数字并保留前导零', async ({ page }) => {
  const sent: string[] = []
  await page.route('**/auth/login', async (route) => {
    sent.push(route.request().postDataJSON().employeeNo)
    await route.fulfill({ status: 401, json: { code: 40101, message: '登录失败' } })
  })
  await page.goto('/login')
  const number = page.getByLabel('学号 / 工号')
  await page.getByLabel('密码').fill(INITIAL_PASSWORD)
  const submit = page.getByRole('button', { name: '登录', exact: true })
  for (const value of ['123456789012', '12345678901234', '123456789012a', ' 123456789012']) {
    await number.fill(value)
    await submit.click()
    await expect(page.getByText('学号 / 工号必须为13位数字')).toBeVisible()
  }
  expect(sent).toEqual([])
  await number.fill('0123456789012')
  await submit.click()
  await expect.poll(() => sent).toEqual(['0123456789012'])
})
