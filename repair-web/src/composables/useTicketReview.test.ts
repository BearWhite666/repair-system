import { effectScope, ref } from 'vue'
import { expect, it, vi } from 'vitest'
import { getTicketReview, type ReviewAvailability } from '@/api/ticketReviews'
import { useTicketReview } from './useTicketReview'

vi.mock('@/api/ticketReviews', () => ({ getTicketReview: vi.fn() }))

function deferred() {
  let resolve!: (value: ReviewAvailability) => void
  const promise = new Promise<ReviewAvailability>((done) => {
    resolve = done
  })
  return { promise, resolve }
}

it('切换工单后，不显示已发出的旧评价响应', async () => {
  const old = deferred()
  const next = deferred()
  const request = vi.mocked(getTicketReview).mockReturnValueOnce(old.promise).mockReturnValueOnce(next.promise)
  const id = ref('81')
  const scope = effectScope()
  try {
    const state = scope.run(() => useTicketReview(() => id.value))!
    id.value = '82'
    expect(request.mock.calls[0]?.[1]?.aborted).toBe(true)
    next.resolve({ review: null, canReview: true, reason: null })
    await next.promise
    old.resolve({ review: null, canReview: false, reason: '旧工单不可评价' })
    await old.promise
    expect(state.availability.value?.canReview).toBe(true)
    expect(state.loading.value).toBe(false)
  } finally {
    scope.stop()
  }
})
