import type { LocationQuery, LocationQueryRaw } from 'vue-router'

const directoryKeys = [
  'from',
  'to',
  'buildingCode',
  'workerId',
  'categoryName',
  'metric',
  'bucket',
  'keyword',
  'categoryId',
  'status',
  'exception',
  'page',
  'size',
] as const

/** 跨页只转交目录筛选键，不接受任意返回地址。 */
export function ticketDirectoryQuery(query: LocationQuery): LocationQueryRaw {
  return Object.fromEntries(
    directoryKeys.flatMap((key) => {
      const value = query[key]
      return typeof value === 'string' && value ? [[key, value]] : []
    }),
  )
}

export function isTicketId(raw: unknown): raw is string {
  return typeof raw === 'string' && /^[1-9][0-9]{0,18}$/.test(raw)
}
