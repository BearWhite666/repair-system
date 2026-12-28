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

test('SYS-09 主岗超时转备岗，备岗接管并确认，维修工解除现场险情', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const backup = await actor('backup')
  const primary = await actor('worker')
  const { id, ticketId } = await emergencyReport(page, '系统备岗接管险情', '209 室')
  await waitDuty(admin, id, 'BACKUP')
  await claim(backup, id, backupName)
  expect(await review(backup, id, true)).toMatchObject({ phase: 'ALERT', confirmed: true })
  await expect.poll(() => order(page, ticketId)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  expect(await finishRepair(primary, ticketId, true)).toMatchObject({ status: 'PENDING_CONFIRM' })
  const current = await incident(admin, id)
  expect(current.incident).toMatchObject({ phase: 'RESOLVED', dutyState: 'CLOSED' })
  expect(current.history.map(({ action }) => action)).toEqual(
    expect.arrayContaining(['ESCALATE', 'CLAIM', 'CONFIRM', 'REPAIR_RESOLVE']),
  )
})

test('SYS-10 双岗超时无人接管，迟到接管；完工但未解除则继续跟踪', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const admin = await actor('admin')
  const primary = await actor('worker')
  const { id, ticketId } = await emergencyReport(page, '系统双岗超时险情', '210 室')
  await waitDuty(admin, id, 'UNCLAIMED')
  await claim(primary, id, workerName)
  await review(primary, id, true)
  await expect.poll(() => order(page, ticketId)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  expect(await finishRepair(primary, ticketId, false)).toMatchObject({ status: 'PENDING_CONFIRM' })
  const current = await incident(admin, id)
  expect(current.incident).toMatchObject({ phase: 'ALERT', dutyState: 'CLAIMED', confirmed: true })
  expect(current.history.map(({ action }) => action)).toEqual(
    expect.arrayContaining(['ESCALATE', 'UNCLAIMED', 'CLAIM', 'CONFIRM', 'REPAIR_FOLLOWUP']),
  )
  // 尚未解除的险情和工单确认独立：工单继续 360 小时计时，原险情仍可补报。
  const pending = await order(page, ticketId)
  expect(pending).toMatchObject({ status: 'PENDING_CONFIRM', emergencyPhase: 'ALERT', confirmationPaused: false })
  expect(Date.parse(pending.confirmationDueAt!) - Date.parse(pending.repairCompletedAt!)).toBe(360 * 60 * 60 * 1000)
  const details = await openOrder(page, ticketId)
  await expect(details.getByText('自动确认时间', { exact: true })).toBeVisible()
  await expect(details.getByText(/剩余/)).toBeVisible()
  await details.getByRole('button', { name: '补充现场情况' }).click()
  const supplement = page.getByRole('dialog', { name: '报告紧急情况' })
  const text = '合成复查记录，灯具已维修但原位置还有积水。'
  await supplement.getByRole('textbox', { name: '现场描述' }).fill(text)
  const receipt = await action<{ id: string; ticketId: string }>(page, 'POST', '/emergencies', () =>
    supplement.getByRole('button', { name: '确认紧急并登记' }).click(),
  )
  expect(receipt).toMatchObject({ id, ticketId })
  expect(await incident(admin, id)).toMatchObject({ descriptions: expect.arrayContaining([text]) })
})
