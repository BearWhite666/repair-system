import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import {
  getOwnAvatar,
  getOwnProfile,
  updateOwnAvatar,
  updateOwnContact,
  type ContactFields,
  type OwnProfile,
} from '@/api/profile'
import { useAuthStore } from './auth'
import type { ApiError } from '@/api/http'

function isOwnProfile(profile: OwnProfile | undefined): profile is OwnProfile {
  return (
    !!profile &&
    typeof profile.displayName === 'string' &&
    typeof profile.employeeNo === 'string' &&
    Array.isArray(profile.roles) &&
    typeof profile.hasAvatar === 'boolean'
  )
}

/** 不跨会话保留联系方式或头像；接口存在时才启用新版入口和服务端分桶。 */
export const useProfileStore = defineStore('profile', () => {
  const auth = useAuthStore()
  const data = ref<OwnProfile>()
  const avatarUrl = ref('')
  const loading = ref(false)
  const error = ref('')
  const supported = computed(() => auth.user?.profileEnabled === true)
  const available = computed(() => !!data.value)
  let controller = new AbortController()
  let requested = false
  let inflight: Promise<void> | undefined
  let avatarRequest = 0

  function replaceAvatar(next = '') {
    if (avatarUrl.value) URL.revokeObjectURL(avatarUrl.value)
    avatarUrl.value = next
  }

  async function readAvatar(signal: AbortSignal) {
    const request = ++avatarRequest
    try {
      const blob = await getOwnAvatar(signal)
      if (signal.aborted || request !== avatarRequest) return false
      replaceAvatar(URL.createObjectURL(blob))
      return true
    } catch {
      // 读取失败保留旧图；首次加载无旧图时仍使用系统字头像。
      return false
    }
  }

  function ensure(retry = false): Promise<void> {
    if (!auth.user || !auth.token || auth.mustChangePassword || !supported.value) return Promise.resolve()
    if (inflight) return inflight
    if (requested && !retry) return Promise.resolve()
    requested = true
    loading.value = true
    error.value = ''
    const signal = controller.signal
    inflight = (async () => {
      try {
        const profile = await getOwnProfile(signal)
        if (signal.aborted) return
        if (!isOwnProfile(profile)) throw new Error('个人资料响应无效')
        data.value = profile
        if (profile.hasAvatar) void readAvatar(signal)
      } catch (failure) {
        if (signal.aborted) return
        const code = (failure as ApiError).status
        error.value = code === 404 || code === 405 ? '当前版本暂未开放个人中心。' : '暂时无法读取个人资料，请重试。'
      } finally {
        if (!signal.aborted) {
          loading.value = false
          inflight = undefined
        }
      }
    })()
    return inflight
  }

  async function saveContact(fields: ContactFields) {
    const signal = controller.signal
    const profile = await updateOwnContact(fields, signal)
    if (signal.aborted) return
    if (!isOwnProfile(profile)) throw new Error('个人资料响应无效')
    data.value = profile
  }

  async function saveAvatar(file: File) {
    const signal = controller.signal
    ++avatarRequest
    await updateOwnAvatar(file, signal)
    if (signal.aborted) return false
    if (data.value) data.value = { ...data.value, hasAvatar: true }
    return readAvatar(signal)
  }

  watch(
    [() => auth.user?.id, () => auth.token, () => auth.mustChangePassword, supported],
    () => {
      controller.abort()
      controller = new AbortController()
      requested = false
      inflight = undefined
      loading.value = false
      error.value = ''
      data.value = undefined
      replaceAvatar()
      void ensure()
    },
    { immediate: true, flush: 'sync' },
  )

  return { data, supported, available, avatarUrl, loading, error, ensure, saveContact, saveAvatar }
})
