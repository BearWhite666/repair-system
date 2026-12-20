import http from './http'
import type { ApiResponse } from '@/types/auth'

export const priorities = { LOW: '低', NORMAL: '普通', HIGH: '紧急' }
export type Priority = keyof typeof priorities
export interface Options {
  categories: { id: string; name: string }[]
  buildings: { code: string; name: string; campus: string; zone?: string }[]
  priorities: Record<Priority, number>
  maxBytes: number
  maxFiles: number
}
export interface Fields {
  categoryId: string
  buildingCode: string
  room: string
  priority: Priority
  description: string
  title: string
}
export type Suggestion = Partial<Fields> & {
  building?: string
  source: 'AI' | 'RULE' | 'NONE'
  degraded: boolean
  reason?: string
}
export interface Receipt {
  id: string
  ticketNo: string
  status: string
  slaDeadline: string
  createdAt: string
  fileIds: string[]
}
export const options = async () => (await http.get<ApiResponse<Options>>('/reports/form-options')).data.data
export const suggest = async (description: string) =>
  (await http.post<ApiResponse<Suggestion>>('/reports/prefill', { description })).data
export const upload = async (file: File) => {
  const body = new FormData()
  body.append('file', file)
  return (await http.post<ApiResponse<{ id: string }>>('/files', body)).data.data.id
}
export const discard = (id: string) => http.delete('/files/' + id)
export const submit = async (
  form: Fields & { building: string; fileIds: string[]; source: string; accepted: boolean },
  key: string,
) => (await http.post<ApiResponse<Receipt>>('/reports', form, { headers: { 'Idempotency-Key': key } })).data.data

export function validateAttachment(file: File, maxBytes: number) {
  if (!file.size) return '文件为空'
  if (file.size > maxBytes) return '单个文件不能超过 5 MiB'
  if (!/\.(jpe?g|png|webp|mp4)$/i.test(file.name)) return '请选择 JPG、PNG、WebP 或 MP4 文件'
  return ''
}
