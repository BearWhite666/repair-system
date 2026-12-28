import { expect } from '@playwright/test'
import { test } from '../fixtures/system'
import { get, initialPassword, signIn, submitLogin } from '../helpers/system'

test('SYS-01 报修人登录，后台和非本人任务接口拒绝访问', async ({ page }) => {
  await signIn(page, 'reporter')
  await expect(page.locator('main').getByText('我要报修')).toBeVisible()
  await page.goto('/admin/categories')
  await expect(page).toHaveURL(/\/user\/home\?denied=admin$/)
  expect((await get(page, '/admin/categories')).status()).toBe(403)
  expect((await get(page, '/worker/tasks/9211')).status()).toBe(403)
})

test('SYS-02 维修工进入本人任务，无法读取其他角色和他人任务', async ({ page, actor }) => {
  await signIn(page, 'worker')
  await expect(page.getByRole('heading', { name: '我的任务' })).toBeVisible()
  await page.goto('/admin/categories')
  await expect(page).toHaveURL(/\/worker\/tasks\?denied=admin$/)
  expect((await get(page, '/admin/categories')).status()).toBe(403)
  expect((await get(page, '/worker/tasks/9211')).ok()).toBe(true)
  const backup = await actor('backup')
  const response = await get(backup, '/worker/tasks/9211')
  expect([403, 404]).toContain(response.status())
})

test('SYS-03 管理员登录恢复未登录时打开的工单管理深链', async ({ page }) => {
  await page.goto('/admin/dispatch')
  await expect(page).toHaveURL(/\/login\?redirect=/)
  await submitLogin(page, 'admin')
  await expect(page).toHaveURL(/\/admin\/dispatch$/)
  await expect(page.getByRole('tablist', { name: '调度视图' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('tablist', { name: '调度视图' })).toBeVisible()
  expect((await get(page, '/admin/categories')).ok()).toBe(true)
})

test('SYS-04 首登强制改密，旧密码失效且新密码可用', async ({ page }) => {
  const newPassword = 'E2ePass1!'
  await signIn(page, 'first')
  await page.goto('/user/orders')
  await expect(page).toHaveURL(/\/change-password$/)
  await page.getByLabel('当前密码').fill(initialPassword)
  await page.getByLabel('新密码', { exact: true }).fill(newPassword)
  await page.getByLabel('确认新密码').fill(newPassword)
  await page.getByRole('button', { name: '保存并进入' }).click()
  await expect(page).toHaveURL(/\/user\/home$/)

  const logout = async () => {
    await page.getByRole('button', { name: '账号菜单' }).click()
    await page.getByRole('menuitem', { name: '退出登录' }).click()
    await expect(page).toHaveURL(/\/login$/)
  }
  await logout()
  await submitLogin(page, 'first')
  await expect(page.locator('main [role="alert"]')).toContainText('学号、工号或密码错误')
  await submitLogin(page, 'first', newPassword)
  await expect(page).toHaveURL(/\/user\/home$/)
})
