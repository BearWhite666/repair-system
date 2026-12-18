import { defineConfig } from '@playwright/test'
import base from './playwright.config'

const origin = 'http://127.0.0.1:5187'
export default defineConfig({
  ...base,
  testMatch: '**/users.spec.ts',
  use: { ...base.use, baseURL: origin },
  webServer: {
    command: 'npm run dev -- --host 127.0.0.1 --port 5187 --strictPort',
    url: origin,
    reuseExistingServer: false,
  },
})
