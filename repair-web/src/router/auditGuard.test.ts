import { describe, expect, it } from 'vitest'
import { routeRoleDenial } from './guard'

describe('audit-logs permission', () => {
  it('requires both ADMIN and AUDIT_VIEW for menu and route', () => {
    const meta = { requiresAdmin: true, requiredPermission: 'AUDIT_VIEW' }
    expect(routeRoleDenial(meta, { roles: ['WORKER'], permissions: ['AUDIT_VIEW'] })).toBe('admin')
    expect(routeRoleDenial(meta, { roles: ['ADMIN'], permissions: [] })).toBe('workspace')
    expect(routeRoleDenial(meta, { roles: ['ADMIN'], permissions: ['AUDIT_VIEW'] })).toBeUndefined()
  })
})
