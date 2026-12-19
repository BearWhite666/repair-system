export type CategoryStatus = 'ENABLED' | 'DISABLED'

export interface CategoryOption {
  id: string
  name: string
  description: string | null
  icon?: string
  sortOrder: number
}

export interface Category extends CategoryOption {
  status: CategoryStatus
  version: number
  createdAt: string
  updatedAt: string
}

export interface CategoryInput {
  name: string
  description: string | null
  icon?: string
  sortOrder: number
  status?: CategoryStatus
}

export interface CategoryPage {
  items: Category[]
  total: number
  page: number
  size: number
}
