import http from './http'
import type { ApiResponse } from '@/types/auth'

export const INVENTORY_MAX_QUANTITY = 1_000_000_000
export const INVENTORY_MAX_MATERIALS = 20

export interface InventoryPage<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface InventoryOption {
  id: string
  name: string
  spec: string
  unit: string
  onHand: number
}

export interface InventoryItem extends InventoryOption {
  skuCode: string
  lowThreshold: number
  lowStock: boolean
  enabled: boolean
  metadataVersion: number
}

export type InventoryItemCreate = Pick<InventoryItem, 'name' | 'spec' | 'unit' | 'lowThreshold'> &
  Partial<Pick<InventoryItem, 'skuCode'>>
export type InventoryItemPatch = Pick<InventoryItem, 'metadataVersion' | 'name' | 'spec' | 'lowThreshold' | 'enabled'>
export type ManualMovementType = 'RECEIPT' | 'MANUAL_OUT' | 'ADJUST_IN' | 'ADJUST_OUT' | 'RETURN'
export type InventoryMovementType = ManualMovementType | 'COMPLETION_USE'

export interface InventoryMovement {
  id: string
  itemId: string
  skuCode: string
  name: string
  spec: string
  unit: string
  type: InventoryMovementType
  direction: 'IN' | 'OUT'
  quantity: number
  beforeQty: number
  afterQty: number
  actorId: string
  actorName: string | null
  happenedAt: string
  reason: string | null
  ticketId: string | null
  ticketNo: string | null
  originalMovementId: string | null
}

export interface InventoryMovementCommand {
  commandId: string
  itemId: string
  type: ManualMovementType
  quantity: number
  reason?: string
  originalMovementId?: string
}

export interface InventoryMaterial {
  itemId: string
  quantity: number
}

export interface InventoryUseDraft {
  option: InventoryOption
  quantity: number | undefined
}

export function inventoryQuantity(value: unknown, minimum = 1): value is number {
  return typeof value === 'number' && Number.isInteger(value) && value >= minimum && value <= INVENTORY_MAX_QUANTITY
}

const adminBase = '/admin/inventory'

export async function inventoryItems(params: {
  q?: string
  enabled?: boolean
  lowOnly?: boolean
  page: number
  size: number
}) {
  return (await http.get<ApiResponse<InventoryPage<InventoryItem>>>(adminBase + '/items', { params })).data.data
}

export async function createInventoryItem(input: InventoryItemCreate) {
  return (await http.post<ApiResponse<InventoryItem>>(adminBase + '/items', input)).data.data
}

export async function updateInventoryItem(id: string, input: InventoryItemPatch) {
  return (await http.patch<ApiResponse<InventoryItem>>(adminBase + '/items/' + encodeURIComponent(id), input)).data.data
}

export async function inventoryMovements(params: { itemId: string; page: number; size: number }) {
  return (await http.get<ApiResponse<InventoryPage<InventoryMovement>>>(adminBase + '/movements', { params })).data.data
}

export async function recordInventoryMovement(input: InventoryMovementCommand) {
  return (await http.post<ApiResponse<InventoryMovement>>(adminBase + '/movements', input)).data.data
}

export async function inventoryOptions(id: string, params: { q: string; page: number; size: number }) {
  return (
    await http.get<ApiResponse<InventoryPage<InventoryOption>>>(
      '/worker/tasks/' + encodeURIComponent(id) + '/inventory-options',
      { params },
    )
  ).data.data
}
