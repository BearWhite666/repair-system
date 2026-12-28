export interface CurrentUser {
  id: number
  username: string
  displayName: string
  roles: string[]
  permissions: string[]
  mustChangePassword: boolean
  profileEnabled?: boolean
}

export interface LoginResult {
  token: string
  tokenType: string
  expiresIn: number
  user: CurrentUser
}

export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  traceId: string
}
