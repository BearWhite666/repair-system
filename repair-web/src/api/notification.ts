import http from './http'
import type { ApiResponse } from '@/types/auth'

export type NoticeTarget =
  | 'WORKER_TASK'
  | 'ADMIN_DISPATCH'
  | 'ADMIN_TICKET'
  | 'EMERGENCY_CASE'
  | 'USER_ORDER'
  | 'WORKER_CHAT'
  | 'USER_CHAT'
  | 'NONE'

/** 新接口的长整型标识和游标始终按十进制字符串传输。 */
export interface FeedNotice {
  id: string
  eventKey: string
  type: string
  createdAt: string
  readAt: string | null
  ticketId: string
  caseId: string | null
  title?: string | null
  decisionReason?: string
  ticketNo?: string | null
  targetKind: NoticeTarget
  createdSeq: string
}

export interface NoticeFeed {
  items: FeedNotice[]
  unread: number
  cursor: string
  snapshotToken: string
  nextPageToken: string | null
  dismissalEnabled?: boolean
  readGenerationEnabled?: boolean
  chatEnabled?: boolean
  readCount?: number
}

export interface NoticeChange {
  revision: string
  kind: 'CREATED' | 'READ' | 'READ_THROUGH' | 'HIDDEN'
  noticeId: string | null
  readThroughSeq: string | null
  hiddenCreatedSeq?: string | null
  notice: FeedNotice | null
}

export interface NoticeChanges {
  items: NoticeChange[]
  unread: number
  nextCursor: string
  hasMore: boolean
  resetRequired: boolean
  snapshotToken?: string
  readCount?: number
}

/** 同一快照的后续页使用服务端签发的分页令牌。 */
export async function fetchNoticeFeed(pageToken?: string) {
  return (await http.get<ApiResponse<NoticeFeed>>('/notifications/feed', { params: { limit: 20, pageToken } })).data
    .data
}

/** 只补当前登录用户在已应用版本之后的变化。 */
export async function fetchNoticeChanges(after: string, supportsHidden = false) {
  return (
    await http.get<ApiResponse<NoticeChanges>>('/notifications/changes', {
      params: { after, limit: 100, ...(supportsHidden ? { supportsHidden: true } : {}) },
    })
  ).data.data
}

/** 已读范围由当前展示的服务端快照限定。 */
export async function readNoticeSnapshot(snapshotToken: string) {
  return (
    await http.put<ApiResponse<{ affected: number; unread: number; cursor: string }>>('/notifications/read-all', {
      snapshotToken,
    })
  ).data.data
}

/** 短期 WebSocket 票据只发送于认证首帧，不写入 URL。 */
export async function issueNoticeSocketTicket() {
  return (await http.post<ApiResponse<{ ticket: string; expiresIn: number }>>('/notifications/ws-ticket')).data.data
}

/** 隐藏响应只针对当前收件账号，不改变未读通知或工单。 */
export interface NoticeDismissalResult {
  affected: number
  unread: number
  readCount: number
  cursor: string
}

/** 单条删除必须携带当前显示的通知代次，过期代次不能隐藏合法补报。 */
export async function dismissNotice(id: string, createdSeq: string) {
  return (
    await http.delete<ApiResponse<NoticeDismissalResult>>('/notifications/' + encodeURIComponent(id), {
      params: { createdSeq },
    })
  ).data.data
}

/** 批量范围绑定用户开启二次确认时的服务端签名快照。 */
export async function clearReadNotices(snapshotToken: string) {
  return (await http.put<ApiResponse<NoticeDismissalResult>>('/notifications/clear-read', { snapshotToken })).data.data
}
