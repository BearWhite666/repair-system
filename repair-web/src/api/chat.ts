import http from './http'
import type { ApiResponse } from '@/types/auth'

export interface TicketPhoto {
  id: string
  name: string
  mime: string
}
export interface ChatMessage {
  id: string
  senderId: string
  senderName: string
  senderRole: 'REPORTER' | 'WORKER'
  text: string | null
  image: TicketPhoto | null
  createdAt: string
}
export interface ChatPage {
  items: ChatMessage[]
  readThrough: string
  latestId: string
  unread: number
  hasOlder: boolean
  hasNewer: boolean
  readToken?: string
  canSend: boolean
}
const base = (id: string) => '/tickets/' + encodeURIComponent(id) + '/chat'
export async function chatUnread() {
  return (
    await http.get<ApiResponse<{ enabled: boolean; items: { ticketId: string; unread: number }[] }>>('/chat/unread')
  ).data.data
}
export async function chatMessages(id: string, params: { before?: string; after?: string } = {}) {
  return (await http.get<ApiResponse<ChatPage>>(base(id) + '/messages', { params: { ...params, limit: 30 } })).data.data
}
export async function chatSend(id: string, command: { clientMessageId: string; text?: string; imageId?: string }) {
  return (await http.post<ApiResponse<ChatMessage>>(base(id) + '/messages', command)).data.data
}
export async function chatRead(id: string, throughId: string, readToken: string) {
  return (
    await http.put<ApiResponse<{ readThrough: string; unread: number }>>(base(id) + '/read', { throughId, readToken })
  ).data.data
}
export async function chatUpload(id: string, file: File) {
  const body = new FormData()
  body.append('file', file)
  return (await http.post<ApiResponse<{ id: string; url: string }>>(base(id) + '/uploads', body)).data.data
}
export async function privateImage(id: string) {
  return (await http.get<Blob>('/files/' + encodeURIComponent(id), { responseType: 'blob' })).data
}
