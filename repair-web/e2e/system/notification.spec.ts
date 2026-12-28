import { expect, type Page } from '@playwright/test'
import { test } from '../fixtures/system'
import { action, finishRepair, openOrder, openTask, order, read, signIn, socketFrames } from '../helpers/system'

interface ChatMessage {
  text: string
  senderRole: string
}
interface Notice {
  id: string
  ticketId: string
  type: string
  readAt: string | null
  createdSeq: string
}

async function send(page: Page, id: string, text: string, senderRole: string) {
  const chat = page.getByRole('region', { name: '工单会话' })
  await chat.getByRole('textbox', { name: '输入消息' }).fill(text)
  const message = await action<ChatMessage>(page, 'POST', '/tickets/' + id + '/chat/messages', () =>
    chat.getByRole('button', { name: '发送', exact: true }).click(),
  )
  expect(message).toMatchObject({ text, senderRole })
}

test('SYS-11 同一工单双端实时对话并从服务端读回双方消息', async ({ page, actor }) => {
  const frames = socketFrames(page)
  await signIn(page, 'reporter')
  const worker = await actor('worker')
  const id = '9211'
  const reporterDetail = await openOrder(page, id)
  await reporterDetail.getByRole('button', { name: /联系维修工/ }).click()
  await expect.poll(() => frames.map(({ type }) => type)).toContain('auth.ok')
  const workerDetail = await openTask(worker, id)
  await workerDetail.getByRole('button', { name: /联系报修人/ }).click()
  const question = '系统会话：请问何时可以检查照明？'
  const reply = '系统会话：今天下午会检查灯具。'
  await send(page, id, question, 'REPORTER')
  await expect(worker.getByRole('region', { name: '工单会话' }).getByText(question)).toBeVisible()
  const before = frames.length
  await send(worker, id, reply, 'WORKER')
  await expect.poll(() => frames.slice(before).map(({ type }) => type)).toContain('chat.changed')
  await expect(page.getByRole('region', { name: '工单会话' }).getByText(reply)).toBeVisible()
  const persisted = await read<{ items: ChatMessage[] }>(page, '/tickets/' + id + '/chat/messages?after=0')
  expect(persisted.items).toEqual([
    expect.objectContaining({ text: question, senderRole: 'REPORTER' }),
    expect.objectContaining({ text: reply, senderRole: 'WORKER' }),
  ])
})

test('SYS-12 维修完成经 RabbitMQ 推送 WebSocket，查看通知后持久标读', async ({ page, actor }) => {
  const frames = socketFrames(page)
  await signIn(page, 'reporter')
  const worker = await actor('worker')
  const id = '9212'
  await expect.poll(() => frames.map(({ type }) => type)).toContain('auth.ok')
  const before = frames.length
  await finishRepair(worker, id)
  const findNotice = async () => {
    const feed = await read<{ items: Notice[] }>(page, '/notifications/feed')
    return feed.items.find((item) => item.ticketId === id && item.type === 'REPAIR_COMPLETED')
  }
  await expect.poll(findNotice).toMatchObject({ readAt: null })
  const notice = await findNotice()
  await expect
    .poll(() => frames.slice(before), { timeout: 15_000 })
    .toContainEqual({
      type: 'notification.changed',
      revision: notice?.createdSeq,
    })
  await page.getByRole('button', { name: /通知，\d+ 条未读/ }).click()
  const inbox = page.getByRole('dialog', { name: '通知' })
  const row = inbox.getByRole('listitem').filter({ hasText: '系统实时通知工单' })
  const link = row.getByRole('link', { name: '查看工单' })
  await expect(link).toBeVisible()
  await link.click()
  await expect(page).toHaveURL(/\/user\/orders\/9212$/)
  await expect(page.getByRole('region', { name: '工单详情' })).toContainText('系统实时通知工单')
  await expect.poll(findNotice).toMatchObject({ readAt: expect.any(String) })
  expect(await order(page, id)).toMatchObject({ status: 'PENDING_CONFIRM' })
})
