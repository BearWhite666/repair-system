import { expect, type Page } from '@playwright/test'
import { test } from '../fixtures/system'
import {
  action,
  backupName,
  confirmRepair,
  finishRepair,
  get,
  openOrder,
  openTask,
  order,
  read,
  report,
  signIn,
  task,
  workerName,
} from '../helpers/system'

interface RequestRow {
  id: string
  type: 'TRANSFER' | 'COLLABORATE'
  status: string
}

async function dispatchHistory(admin: Page, title: string, mode: string) {
  await admin.goto('/admin/dispatch')
  await admin.getByRole('tab', { name: '派单记录' }).click()
  await expect(
    admin.getByRole('table', { name: '最近派单记录' }).getByRole('row').filter({ hasText: title }),
  ).toContainText(mode)
}

async function adjust(worker: Page, id: string, option: string, reason: string) {
  const details = await openTask(worker, id)
  await details.getByRole('button', { name: '调整任务' }).click()
  const modal = worker.getByRole('dialog', { name: '调整维修任务' })
  await modal.getByRole('button', { name: /操作：/ }).click()
  await worker.getByRole('option', { name: option, exact: true }).click()
  await modal.getByRole('textbox', { name: '调整原因' }).fill(reason)
  return modal
}

async function returnTicket(worker: Page, id: string) {
  const modal = await adjust(worker, id, '退回待派单', '合成现场需调度重新安排')
  return action<{ status: string }>(worker, 'POST', '/worker/tasks/' + id + '/return', () =>
    modal.getByRole('button', { name: '确认退回' }).click(),
  )
}

async function requestAndApprove(worker: Page, admin: Page, id: string, type: RequestRow['type']) {
  const transfer = type === 'TRANSFER'
  const modal = await adjust(worker, id, transfer ? '申请转派' : '申请协办', '合成现场需要备岗人员协助')
  await modal.getByRole('button', { name: /选择目标维修工/ }).click()
  await worker.getByRole('option', { name: new RegExp(backupName) }).click()
  const request = await action<RequestRow>(worker, 'POST', '/worker/tasks/' + id + '/requests', () =>
    modal.getByRole('button', { name: '提交申请' }).click(),
  )
  expect(request).toMatchObject({ type, status: 'PENDING_APPROVAL' })
  const path = '/admin/task-requests/' + request.id
  await admin.goto('/admin/dispatch?view=approval&request=' + request.id + '&ticket=' + id)
  await expect(admin.getByRole('heading', { name: new RegExp(transfer ? '转派申请' : '协办申请') })).toBeVisible()
  await expect(admin.getByText(transfer ? '拟接手' : '拟协办', { exact: true })).toBeVisible()
  await admin.getByRole('button', { name: '通过', exact: true }).click()
  const approval = admin.getByRole('dialog', { name: '通过调度申请' })
  await expect(approval).toContainText(transfer ? '通过后更换负责人' : '通过后加入协办')
  await action(admin, 'POST', path + '/decision', () => approval.getByRole('button', { name: '确认' }).click())
  const assignment = await read<{ request: RequestRow }>(admin, path)
  expect(assignment.request.status).toBe('APPROVED')
}

test('SYS-05 普通报修自动派单，维修工完工后报修人确认', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const worker = await actor('worker')
  const admin = await actor('admin')
  const title = '系统自动派单与确认'
  const { id } = await report(page, title, '205 室')
  await expect.poll(() => order(page, id)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  await dispatchHistory(admin, title, '自动派单')
  expect(await finishRepair(worker, id)).toMatchObject({ status: 'PENDING_CONFIRM' })
  await confirmRepair(page, id)
})

test('SYS-06 报修人提交返工，原维修工再次完工后确认', async ({ page, actor }) => {
  await signIn(page, 'reporter')
  const worker = await actor('worker')
  const { id } = await report(page, '系统返工复修', '206 室')
  await expect.poll(() => order(page, id)).toMatchObject({ status: 'ASSIGNED', assigneeName: workerName })
  await finishRepair(worker, id)
  const details = await openOrder(page, id)
  await details.getByRole('button', { name: '维修未解决' }).click()
  const dialog = page.getByRole('dialog', { name: '维修未解决' })
  const reason = '合成现场的灯具复检仍不亮'
  await dialog.getByRole('textbox', { name: '未解决原因' }).fill(reason)
  await action(page, 'POST', '/tickets/' + id + '/rework', () =>
    dialog.getByRole('button', { name: '提交返工' }).click(),
  )
  expect(await task(worker, id)).toMatchObject({ status: 'PROCESSING', assigneeName: workerName })
  const fresh = await openTask(worker, id)
  await expect(fresh.getByText(reason, { exact: false })).toBeVisible()
  await finishRepair(worker, id)
  await confirmRepair(page, id)
})

test('SYS-07 同轮无自动候选，管理员明确选择退回人员完成手动派单', async ({ page, actor }) => {
  await signIn(page, 'worker')
  const admin = await actor('admin')
  const id = '9207'
  await returnTicket(page, id)
  await expect.poll(() => read(admin, '/admin/dispatch/queue/' + id)).toMatchObject({ reason: 'NO_CANDIDATE' })
  await admin.goto('/admin/dispatch?ticket=' + id)
  await expect(admin.getByText('暂无自动推荐人选；可明确手动指定。')).toBeVisible()
  await expect(admin.getByText('本轮已退回，仅可手动指定')).toBeVisible()
  await admin.getByRole('radio', { name: new RegExp(workerName) }).check()
  await action(admin, 'POST', '/admin/tickets/' + id + '/dispatch', () =>
    admin.getByRole('button', { name: '派给' + workerName }).click(),
  )
  expect(await task(page, id)).toMatchObject({ status: 'ASSIGNED' })
  await dispatchHistory(admin, '系统人工调度工单', '手动派单')
})

test('SYS-13 维修工退回待派，原负责人失去任务读取权限', async ({ page, actor }) => {
  await signIn(page, 'worker')
  const admin = await actor('admin')
  const id = '9213'
  expect(await returnTicket(page, id)).toMatchObject({ status: 'PENDING' })
  await expect.poll(() => read(admin, '/admin/dispatch/queue/' + id)).toMatchObject({ reason: 'NO_CANDIDATE' })
  expect([403, 404]).toContain((await get(page, '/worker/tasks/' + id)).status())
})

test('SYS-14 维修工申请转派，管理员通过后新负责人可办理', async ({ page, actor }) => {
  await signIn(page, 'worker')
  const admin = await actor('admin')
  const backup = await actor('backup')
  const id = '9214'
  await requestAndApprove(page, admin, id, 'TRANSFER')
  expect([403, 404]).toContain((await get(page, '/worker/tasks/' + id)).status())
  expect(await task(backup, id)).toMatchObject({ assigneeName: backupName })
  const details = await openTask(backup, id)
  await expect(details.getByRole('button', { name: '完成维修' })).toBeVisible()
})

test('SYS-15 维修工申请协办，管理员通过后保留原负责人且协办职责隔离', async ({ page, actor }) => {
  await signIn(page, 'worker')
  const admin = await actor('admin')
  const backup = await actor('backup')
  const id = '9215'
  await requestAndApprove(page, admin, id, 'COLLABORATE')
  expect(await task(page, id)).toMatchObject({ assigneeName: workerName })
  expect(await task(backup, id)).toMatchObject({ assigneeName: workerName, collaborator: true })
  const details = await openTask(backup, id)
  await expect(details.getByRole('button', { name: '上传协办照片' })).toBeVisible()
  await expect(details.getByRole('button', { name: '完成维修' })).toHaveCount(0)
})
