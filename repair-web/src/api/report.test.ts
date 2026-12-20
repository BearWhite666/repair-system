import { describe, it, expect } from 'vitest'
import { validateAttachment } from './report'

describe('附件边界', () => {
  it.each([
    [0, 'a.jpg', false],
    [1, 'a.exe', false],
    [5242880, 'a.JPG', true],
    [5242881, 'a.mp4', false],
  ])('%s %s', (size, name, ok) => {
    expect(!validateAttachment({ size, name } as File, 5242880)).toBe(ok)
  })
})
