import http from '@/api/http'
import type { ApiResponse } from '@/types/auth'

export type Role = 'REPORTER' | 'WORKER' | 'ADMIN'
export type AccountStatus = 'ACTIVE' | 'DISABLED'
export type PersonType = 'STUDENT' | 'STAFF'

export interface User {
  id: string
  employeeNo: string
  username: string
  displayName: string
  phone: string | null
  department: string | null
  building: string | null
  buildingCode?: string | null
  currentOrgCode?: string | null
  status: AccountStatus
  role: Role
  version: number
  personType: PersonType | null
  lastLoginAt: string | null
  mustChangePassword: boolean
}

export interface Organization {
  orgCode: string
  collegeId: string
  collegeName: string
  departmentName: string
  personType?: PersonType | null
}

export interface BuildingOption {
  buildingCode: string
  campusName: string
  zoneName: string | null
  buildingName: string
}

export interface Page<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface UserInput {
  username: string
  displayName: string
  role: Role
  phone?: string
  buildingCode?: string
  clearBuilding?: boolean
  currentOrgCode?: string
  status?: AccountStatus
  personType?: PersonType
  startYear?: number
  orgCode?: string
  version?: number
}

export interface Job {
  id: string
  status: 'QUEUED' | 'RUNNING' | 'COMPLETE' | 'INTERRUPTED'
  total: number
  processed: number
  success: number
  failed: number
  unprocessed: number
  traceId: string
  createdAt?: string | null
}

export interface ImportRow {
  line: number
  status: 'SUCCESS' | 'FAILED'
  code: string | null
  employeeNo: string | null
}

const root = '/admin/users'

export async function users(params: {
  page: number
  size: number
  personType?: string
  department?: string
  q?: string
  role?: string
  status?: string
}) {
  return (await http.get<ApiResponse<Page<User>>>(root, { params })).data.data
}

export async function getUser(id: string) {
  return (await http.get<ApiResponse<User>>(root + '/' + id)).data.data
}

export async function organizations() {
  return (await http.get<ApiResponse<Organization[]>>(root + '/numbering-options')).data.data
}

export async function buildingOptions() {
  return (await http.get<ApiResponse<BuildingOption[]>>(root + '/building-options')).data.data
}

export async function createUser(input: UserInput) {
  return (await http.post<ApiResponse<User>>(root, input)).data.data
}

export async function updateUser(id: string, input: UserInput) {
  return (await http.put<ApiResponse<User>>(root + '/' + id, input)).data.data
}

export async function setUserStatus(id: string, status: AccountStatus, version: number) {
  await http.patch(root + '/' + id + '/status', { status, version })
}

export async function resetUserPassword(id: string, version: number) {
  await http.post(root + '/' + id + '/reset-password', { version })
}

export async function submitImport(file: File, key: string) {
  const form = new FormData()
  form.append('file', file)
  return (
    await http.post<ApiResponse<Job>>(root + '/import', form, {
      headers: { 'Idempotency-Key': key },
      timeout: 45000,
    })
  ).data.data
}

export async function importJobs(page: number) {
  return (await http.get<ApiResponse<Page<Job>>>(root + '/imports', { params: { page, size: 20 } })).data.data
}

export async function importProgress(id: string) {
  return (await http.get<ApiResponse<Job>>(root + '/imports/' + id)).data.data
}

export async function importRows(id: string, page: number, failedOnly: boolean) {
  const suffix = failedOnly ? '/errors' : '/rows'
  return (
    await http.get<ApiResponse<Page<ImportRow>>>(root + '/imports/' + id + suffix, {
      params: { page, size: 20 },
    })
  ).data.data
}
