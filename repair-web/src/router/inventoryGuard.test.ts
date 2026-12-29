import { describe, expect, it } from 'vitest'
import { routeRoleDenial } from '@/router/guard'

describe('库存管理权限', () => {
  it('库存管理菜单和直达页面同时要求管理员及库存权限', () => {
    const meta = { requiresAdmin: true, requiredPermission: 'INVENTORY_MANAGE' }
    expect(routeRoleDenial(meta, { roles: ['ADMIN'], permissions: ['INVENTORY_MANAGE'] })).toBeUndefined()
    expect(routeRoleDenial(meta, { roles: ['ADMIN'], permissions: [] })).toBe('workspace')
    expect(routeRoleDenial(meta, { roles: ['WORKER'], permissions: ['INVENTORY_MANAGE'] })).toBe('admin')
  })
})
