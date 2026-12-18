import http from './http'
import type { ApiResponse, CurrentUser, LoginResult } from '@/types/auth'

export async function loginApi(employeeNo: string, password: string): Promise<LoginResult> {
  const response = await http.post<ApiResponse<LoginResult>>('/auth/login', { employeeNo, password })
  return response.data.data
}

export async function meApi(): Promise<CurrentUser> {
  const response = await http.get<ApiResponse<CurrentUser>>('/auth/me')
  return response.data.data
}

export async function changePasswordApi(oldPassword: string, newPassword: string): Promise<LoginResult> {
  const response = await http.post<ApiResponse<LoginResult>>('/auth/change-password', {
    oldPassword,
    newPassword,
  })
  return response.data.data
}

export async function logoutApi(): Promise<void> {
  await http.post('/auth/logout')
}
