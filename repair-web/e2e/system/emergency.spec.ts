import { expect, type Page } from '@playwright/test'
import { test } from '../fixtures/system'
import {
  action,
  backupName,
  emergencyReport,
  finishRepair,
  incident,
  openOrder,
  order,
  signIn,
  workerName,
  type Incident,
} from '../helpers/system'

async function waitDuty(admin: Page, id: string, state: string) {
  await expect
    .poll(async () => (await incident(admin, id)).incident, { timeout: 45_000 })
    .toMatchObject({
      phase: 'REVIEW',
      dutyState: state,
    })
}

async function claim(worker: Page, id: string, name: string) {
  await worker.goto('/duty/emergencies?event=' + id)
  const details = worker.getByRole('region', { name: '险情详情' })
  const result = await action<Incident>(worker, 'POST', '/admin/emergencies/' + id + '/claim', () =>
    details.getByRole('button', { name: '接管事件' }).click(),
  )
  expect(result).toMatchObject({ dutyState: 'CLAIMED', claimantName: name })
  await expect(worker.getByText('已接管险情，此操作不代表维修接单。')).toBeVisible()
}

async function review(worker: Page, id: string, hazard: boolean) {
  const details = worker.getByRole('region', { name: '险情详情' })
  const decision = hazard ? '确认险情' : '排除险情'
  await details.getByRole('button', { name: decision, exact: true }).click()
  const dialog = worker.getByRole('dialog', { name: decision })
  await dialog.getByRole('textbox', { name: /核查备注/ }).fill('按合成现场记录完成人工核查')
  return action<Incident>(worker, 'POST', '/admin/emergencies/' + id + '/review', () =>
    dialog.getByRole('button', { name: hazard ? '确认险情' : '确认排除', exact: true }).click(),
  )
}

test('SYS-08 紧急登记进入主岗人工核查，排除后进入普通派单', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const primary = await actor('worker')
  const { id, ticketId } = await emergencyReport(page, '系统主岗险情核查', '208 室')
  await waitDuty(admin, id, 'PRIMARY')
  expect(await order(page, ticketId)).toMatchObject({ status: 'PENDING' })
  await claim(primary, id, workerName)
  expect(await review(primary, id, false)).toMatchObject({ phase: 'NORMAL', dutyState: 'CLOSED' })
  expect((await incident(admin, id)).history.map(({ action }) => action)).toEqual(
    expect.arrayContaining(['REGISTER', 'CLAIM', 'CLEAR']),
  )
  await expect.poll(() => order(page, ticketId)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
})

test('SYS-09 主岗超时转备岗，备岗接管并确认，维修完工自动关闭险情', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const backup = await actor('backup')
  const primary = await actor('worker')
  const { id, ticketId } = await emergencyReport(page, '系统备岗接管险情', '209 室')
  await waitDuty(admin, id, 'BACKUP')
  await claim(backup, id, backupName)
  expect(await review(backup, id, true)).toMatchObject({ phase: 'ALERT', confirmed: true })
  await expect.poll(() => order(page, ticketId)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  expect(await finishRepair(primary, ticketId)).toMatchObject({ status: 'PENDING_CONFIRM' })
  const current = await incident(admin, id)
  expect(current.incident).toMatchObject({ phase: 'CLOSED_BY_REPAIR', dutyState: 'CLOSED' })
  expect(current.history.map(({ action }) => action)).toEqual(
    expect.arrayContaining(['ESCALATE', 'CLAIM', 'CONFIRM', 'CLOSE_WITH_REPAIR']),
  )
  await admin.goto('/admin/emergencies?event=' + id)
  const closed = admin.getByRole('region', { name: '险情详情' })
  await expect(closed.getByText('随工单完工关闭', { exact: true }).first()).toBeVisible()
  await expect(closed.getByRole('button', { name: '接管事件' })).toHaveCount(0)
  await expect(closed.getByRole('button', { name: '确认险情', exact: true })).toHaveCount(0)
})

test('SYS-10 双岗超时无人接管，迟到接管；完工自动关闭，待确认不允许补报', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const primary = await actor('worker')
  const { id, ticketId } = await emergencyReport(page, '系统双岗超时险情', '210 室')
  await waitDuty(admin, id, 'UNCLAIMED')
  await claim(primary, id, workerName)
  await review(primary, id, true)
  await expect.poll(() => order(page, ticketId)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  expect(await finishRepair(primary, ticketId)).toMatchObject({ status: 'PENDING_CONFIRM' })
  const current = await incident(admin, id)
  // 完工关闭不冒充当前仍在确认的险情；原人工核查事实仍在下面的 CONFIRM 历史中。
  expect(current.incident).toMatchObject({ phase: 'CLOSED_BY_REPAIR', dutyState: 'CLOSED', confirmed: false })
  expect(current.history.map(({ action }) => action)).toEqual(
    expect.arrayContaining(['ESCALATE', 'UNCLAIMED', 'CLAIM', 'CONFIRM', 'CLOSE_WITH_REPAIR']),
  )
  // 完工关闭险情，工单正常继续 360 小时确认计时。
  const pending = await order(page, ticketId)
  expect(pending).toMatchObject({ status: 'PENDING_CONFIRM', confirmationPaused: false })
  expect(Date.parse(pending.confirmationDueAt!) - Date.parse(pending.repairCompletedAt!)).toBe(360 * 60 * 60 * 1000)
  const details = await openOrder(page, ticketId)
  await expect(details.getByText('自动确认时间', { exact: true })).toBeVisible()
  await expect(details.getByText(/剩余/)).toBeVisible()
  expect(pending.emergencyPhase).toBeFalsy()
  await expect(details.getByRole('button', { name: '补充现场情况' })).toHaveCount(0)
  await expect(details.getByRole('button', { name: '报告紧急情况' })).toHaveCount(0)
})
