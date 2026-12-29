import http from './http'
import type { ApiResponse } from '@/types/auth'

export interface ReviewInput {
  score: number
  comment?: string
}
export interface TicketReview {
  id: string
  ticketId: string
  score: number
  comment: string | null
  createdAt: string
  repairWorkerId: string
}
export interface ReviewAvailability {
  review: TicketReview | null
  canReview: boolean
  reason: string | null
}
export type FollowupStatus = 'OPEN' | 'CLOSED'
export interface ReviewFollowup {
  id: string
  ticketId: string
  ticketNo: string
  title: string | null
  score: number
  comment: string | null
  repairWorkerId: string
  reviewCreatedAt: string
  createdAt: string
  status: FollowupStatus
  version: number
  handledBy: string | null
  handledAt: string | null
  result: string | null
}
export interface ReviewSummary {
  ratedCount: number
  averageScore: number | null
  distribution: Record<string, number>
}
const ticketReviewPath = (id: string) => '/tickets/' + encodeURIComponent(id) + '/review'
const followupPath = '/tickets/management/review-followups'
export async function getTicketReview(id: string, signal?: AbortSignal) {
  return (await http.get<ApiResponse<ReviewAvailability>>(ticketReviewPath(id), { signal })).data.data
}
export async function submitTicketReview(id: string, input: ReviewInput) {
  return (await http.post<ApiResponse<TicketReview>>(ticketReviewPath(id), input)).data.data
}
export async function listReviewFollowups(status: FollowupStatus, page: number, size: number, signal: AbortSignal) {
  return (
    await http.get<ApiResponse<{ rows: ReviewFollowup[]; total: number }>>(followupPath, {
      params: { status, page, size },
      signal,
    })
  ).data.data
}
export async function closeReviewFollowup(task: ReviewFollowup, result: string) {
  return (
    await http.post<ApiResponse<ReviewFollowup>>(followupPath + '/' + encodeURIComponent(task.id) + '/close', {
      version: task.version,
      result,
    })
  ).data.data
}
export async function getReviewSummary(signal: AbortSignal) {
  return (await http.get<ApiResponse<ReviewSummary>>('/tickets/management/review-summary', { signal })).data.data
}
