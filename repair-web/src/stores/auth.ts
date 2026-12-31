import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { changePasswordApi, loginApi, logoutApi, meApi } from '@/api/auth'
import { TOKEN_KEY } from '@/api/http'
import type { CurrentUser, LoginResult } from '@/types/auth'
import { revokeFaqReportDraft } from '@/utils/faqReportDraft'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem(TOKEN_KEY) ?? '')
  const user = ref<CurrentUser | null>(null)
  const loading = ref(false)

  const isAuthenticated = computed(() => token.value.length > 0)
  const mustChangePassword = computed(() => user.value?.mustChangePassword === true)

  function setSession(result: LoginResult) {
    if (token.value !== result.token || user.value?.id !== result.user.id) revokeFaqReportDraft()
    token.value = result.token
    user.value = result.user
    localStorage.setItem(TOKEN_KEY, result.token)
  }

  async function login(username: string, password: string) {
    loading.value = true
    try {
      const result = await loginApi(username, password)
      setSession(result)
      return result
    } finally {
      loading.value = false
    }
  }

  async function fetchMe() {
    if (!token.value) {
      return null
    }
    user.value = await meApi()
    return user.value
  }

  async function changePassword(oldPassword: string, newPassword: string) {
    const result = await changePasswordApi(oldPassword, newPassword)
    setSession(result)
    return result
  }

  async function logout() {
    try {
      if (token.value) {
        await logoutApi()
      }
    } finally {
      revokeFaqReportDraft()
      token.value = ''
      user.value = null
      localStorage.removeItem(TOKEN_KEY)
    }
  }

  return {
    token,
    user,
    loading,
    isAuthenticated,
    mustChangePassword,
    login,
    fetchMe,
    changePassword,
    logout,
  }
})
