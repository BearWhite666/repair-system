import { describe, expect, it, vi } from 'vitest'
import { diagnosticRoute, makeClientErrorReporter } from './clientErrors'
import { isSameOriginApi, makeTraceparent, normalizedShortCode, normalizedTraceId } from './trace'

describe('基础错误诊断安全边界', () => {
  it('只上报固定类别而不序列化异常、位置或编号，并跨捕获入口对同一错误去重', async () => {
    const send = vi.fn().mockResolvedValue('D-0123456789ABCDEF')
    const publish = vi.fn()
    const report = makeClientErrorReporter(send, publish)
    const error = new Error('sensitive password and private URL')
    await report('VUE_ERROR', '/admin/tickets/123?token=secret', error)
    await report('WINDOW_ERROR', '/admin/tickets/123?token=secret', error)
    expect(send).toHaveBeenCalledTimes(1)
    expect(send.mock.calls[0]).toEqual(['VUE_ERROR', 'ADMIN', expect.stringMatching(/^[0-9a-f]{32}$/)])
    expect(publish.mock.lastCall?.[0]).toEqual({ id: 'D-0123456789ABCDEF', status: 'recorded' })
    expect(diagnosticRoute('/not/a/recognized/path')).toBe('UNKNOWN')
    expect(diagnosticRoute('/duty/emergencies')).toBe('WORKER')
  })

  it('网络拒绝或达到上报配额时没有伪造已送达回执', async () => {
    let now = 0
    const send = vi.fn().mockRejectedValue(new Error('private remote error'))
    const publish = vi.fn()
    const report = makeClientErrorReporter(send, publish, () => now)
    for (let index = 0; index < 4; index++) {
      now += 2000
      await report('UNHANDLED_REJECTION', '/user/orders', new Error('secret'))
    }
    expect(send).toHaveBeenCalledTimes(3)
    expect(publish.mock.lastCall?.[0]).toEqual({ id: expect.stringMatching(/^[0-9a-f]{32}$/), status: 'local' })
  })

  it('迟到的诊断回执不会覆盖新异常的记录', async () => {
    let resolveOld!: (code: string) => void
    let now = 0
    const send = vi
      .fn()
      .mockImplementationOnce(
        () =>
          new Promise<string>((resolve) => {
            resolveOld = resolve
          }),
      )
      .mockResolvedValueOnce('D-2222222222222222')
    const publish = vi.fn()
    const report = makeClientErrorReporter(send, publish, () => now)
    const pending = report('VUE_ERROR', '/admin/audit-logs', new Error())
    now += 2000
    await report('WINDOW_ERROR', '/admin/audit-logs', new Error())
    resolveOld('D-1111111111111111')
    await pending
    expect(publish.mock.lastCall?.[0]).toEqual({ id: 'D-2222222222222222', status: 'recorded' })
  })

  it('只在同源 API 内发送合法非零 W3C 关联号，拒绝模糊和无效编号', () => {
    const origin = 'http://127.0.0.1:12636'
    expect(isSameOriginApi('/api', '/auth/me', origin)).toBe(true)
    expect(isSameOriginApi('/api', '//different.example/api/auth/me', origin)).toBe(false)
    expect(isSameOriginApi('/api', 'https://different.example/api/auth/me', origin)).toBe(false)
    expect(isSameOriginApi('/api', '\\\\different.example/API/auth/me', origin)).toBe(false)
    expect(isSameOriginApi('/api', 'HTTP://different.example/api/auth/me', origin)).toBe(false)
    expect(makeTraceparent()).toMatch(/^00-[0-9a-f]{32}-[0-9a-f]{16}-01$/)
    expect(normalizedTraceId('00000000000000000000000000000000')).toBeUndefined()
    expect(normalizedTraceId('anything-secret')).toBeUndefined()
    expect(normalizedShortCode('D-1234567890abcdef')).toBe('D-1234567890ABCDEF')
    expect(normalizedShortCode('D-1234567890abcde')).toBeUndefined()
  })
})
