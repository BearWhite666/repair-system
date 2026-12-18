import { defineConfig } from '@playwright/test'
import base from './playwright.config'

/** Directed regression against the explicitly started local visual verification server. */
export default defineConfig({
  ...base,
  testMatch: '**/users.spec.ts',
  use: { ...base.use, baseURL: 'http://127.0.0.1:5187' },
})
