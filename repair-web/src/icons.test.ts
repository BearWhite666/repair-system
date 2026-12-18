import { describe, expect, it } from 'vitest'
import { iconExists } from '@iconify/vue'
import './icons'

describe('icons required by rendered pages', () => {
  it('registers every Phosphor icon used in Vue sources without a remote fetch', () => {
    const pages = import.meta.glob('./**/*.vue', { query: '?raw', import: 'default', eager: true })
    const names = new Set(Object.values(pages).flatMap((source) => String(source).match(/ph:[a-z0-9-]+/g) ?? []))
    expect(names.size).toBeGreaterThan(0)
    for (const name of names) expect(iconExists(name), name).toBe(true)
  })
})
