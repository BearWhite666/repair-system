import http from '@/api/http'
import type { ApiResponse } from '@/types/auth'
import type { Category, CategoryInput, CategoryOption, CategoryPage, CategoryStatus } from '@/types/category'

/** 分类请求均不自动重试写入。 */
export const categoryApi = {
  async options() {
    return (await http.get<ApiResponse<CategoryOption[]>>('/categories')).data.data
  },
  async page(page: number, size: number, q = '', status: CategoryStatus | '' = '') {
    return (await http.get<ApiResponse<CategoryPage>>('/admin/categories', { params: { page, size, q, status } })).data
      .data
  },
  async create(input: CategoryInput) {
    return (await http.post<ApiResponse<Category>>('/admin/categories', input)).data.data
  },
  async update(row: Category, input: CategoryInput) {
    const { name, description, icon, sortOrder } = input
    return (
      await http.put<ApiResponse<Category>>(`/admin/categories/${row.id}`, {
        name,
        description,
        icon,
        sortOrder,
        version: row.version,
      })
    ).data.data
  },
  async status(row: Category, status: CategoryStatus) {
    await http.patch(`/admin/categories/${row.id}/status`, { status, version: row.version })
  },
  async delete(row: Category) {
    await http.delete(`/admin/categories/${row.id}`, { params: { version: row.version } })
  },
}
