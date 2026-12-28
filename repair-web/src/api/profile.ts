import http from './http'
import type { ApiResponse } from '@/types/auth'

export interface OwnProfile {
  displayName: string
  roles: string[]
  employeeNo: string
  personType?: string | null
  department?: string | null
  phone?: string | null
  email?: string | null
  hasAvatar: boolean
}

export interface ContactFields {
  phone: string
  email: string
}

export const getOwnProfile = async (signal?: AbortSignal) =>
  (await http.get<ApiResponse<OwnProfile>>('/profile/me', { signal })).data.data

export const updateOwnContact = async (fields: ContactFields, signal?: AbortSignal) =>
  (await http.put<ApiResponse<OwnProfile>>('/profile/me', fields, { signal })).data.data

export const getOwnAvatar = async (signal?: AbortSignal) =>
  (await http.get<Blob>('/profile/me/avatar', { signal, responseType: 'blob' })).data

export async function updateOwnAvatar(file: File, signal?: AbortSignal) {
  const body = new FormData()
  body.append('file', file)
  await http.put('/profile/me/avatar', body, { signal })
}
