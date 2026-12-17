import { expect, test, type Page } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'

const EVIDENCE_DIR = process.env.E2E_EVIDENCE_DIR ?? 'test-results/evidence'
const INITIAL_PASSWORD = 'Init#12345'
const NEW_PASSWORD = 'E2ePass1!'

/**
 * 把截图写入证据目录。
 *
 * @param page 页面
 * @param name 文件名（不含扩展名）
 */
async function shot(page: Page, name: string) {
  fs.mkdirSync(EVIDENCE_DIR, { recursive: true })
  // Iconify 图标运行时拉取，等 SVG 出现再截图，避免证据里出现空图标
  await page
    .waitForFunction(() => document.querySelectorAll('.iconify svg, svg.iconify').length > 0, undefined, {
      timeout: 5000,
    })
    .catch(() => undefined)
  await page.screenshot({ path: path.join(EVIDENCE_DIR, `${name}.png`), fullPage: true })
}

/**
 * 在登录页提交用户名与密码。
 *
 * @param page 页面
 * @param username 登录名
 * @param password 密码
 */
async function login(page: Page, username: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('用户名').fill(username)
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录' }).click()
}

test.describe('TC-auth-E-01 角色菜单可见性', () => {
  test('维修工只看到授权菜单，管理员菜单不可见', async ({ page }) => {
    await login(page, 'worker1', INITIAL_PASSWORD)
    await expect(page).toHaveURL(/\/$/)
    await expect(page.getByTestId('menu-my-tasks')).toBeVisible()
    await expect(page.getByTestId('menu-my-reports')).toHaveCount(0)
    await expect(page.getByTestId('menu-admin-users')).toHaveCount(0)
    await expect(page.getByTestId('menu-admin-categories')).toHaveCount(0)
    await expect(page.getByTestId('menu-admin-dashboard')).toHaveCount(0)
    await shot(page, 'E2E-E01-worker-menu')
  })

  test('报修人只看到我的报修，管理员菜单不可见', async ({ page }) => {
    await login(page, 'reporter1', INITIAL_PASSWORD)
    await expect(page).toHaveURL(/\/$/)
    await expect(page.getByTestId('menu-my-reports')).toBeVisible()
    await expect(page.getByTestId('menu-my-tasks')).toHaveCount(0)
    await expect(page.getByTestId('menu-admin-users')).toHaveCount(0)
    await shot(page, 'E2E-E01-reporter-menu')
  })

  test('管理员看到管理菜单', async ({ page }) => {
    await login(page, 'admin1', INITIAL_PASSWORD)
    await expect(page).toHaveURL(/\/$/)
    await expect(page.getByTestId('menu-admin-users')).toBeVisible()
    await expect(page.getByTestId('menu-admin-categories')).toBeVisible()
    await expect(page.getByTestId('menu-admin-dashboard')).toBeVisible()
    await shot(page, 'E2E-E01-admin-menu')
  })
})

test.describe('TC-auth-E-02 首登改密旅程', () => {
  test('首登未改密先跳改密页，改密后进入用户端，旧密码不再可用', async ({ page }) => {
    await login(page, 'first1', INITIAL_PASSWORD)
    await expect(page).toHaveURL(/\/change-password$/)
    await expect(page.getByRole('heading', { name: '修改初始密码' })).toBeVisible()
    await shot(page, 'E2E-E02-change-password')

    await page.getByLabel('当前密码').fill(INITIAL_PASSWORD)
    await page.getByLabel('新密码', { exact: true }).fill(NEW_PASSWORD)
    await page.getByLabel('确认新密码').fill(NEW_PASSWORD)
    await page.getByRole('button', { name: '保存并进入' }).click()

    await expect(page).toHaveURL(/\/$/)
    await expect(page.getByText('first1', { exact: false })).toBeVisible()
    await shot(page, 'E2E-E02-home-after-change')

    await page.getByRole('button', { name: '退出登录' }).click()
    await expect(page).toHaveURL(/\/login$/)

    await login(page, 'first1', NEW_PASSWORD)
    await expect(page).toHaveURL(/\/$/)

    await page.getByRole('button', { name: '退出登录' }).click()
    await expect(page).toHaveURL(/\/login$/)
    await login(page, 'first1', INITIAL_PASSWORD)
    await expect(page.locator('main [role="alert"]')).toContainText('用户名或密码错误')
    await expect(page).toHaveURL(/\/login$/)
    await shot(page, 'E2E-E02-old-password-rejected')
  })
})
