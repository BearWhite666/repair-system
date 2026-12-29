import { ref, watch } from 'vue'
import { getTicketReview, type ReviewAvailability } from '@/api/ticketReviews'

/** 切换工单时取消旧请求，过期响应不刷新当前视图。 */
export function useTicketReview(ticketId: () => string | undefined, revision: () => unknown = () => undefined) {
  const availability = ref<ReviewAvailability>()
  const loading = ref(false)
  const error = ref('')
  const retry = ref(0)
  watch(
    [ticketId, revision, retry],
    async ([key], _, cleanup) => {
      availability.value = undefined
      loading.value = Boolean(key)
      error.value = ''
      if (!key) return
      const request = new AbortController()
      cleanup(() => request.abort())
      try {
        const response = await getTicketReview(key, request.signal)
        if (!request.signal.aborted && key === ticketId()) availability.value = response
      } catch {
        if (!request.signal.aborted && key === ticketId()) error.value = '评价读取失败'
      } finally {
        if (!request.signal.aborted && key === ticketId()) loading.value = false
      }
    },
    { immediate: true, flush: 'sync' },
  )
  return {
    availability,
    loading,
    error,
    reload: () => {
      retry.value++
    },
  }
}
