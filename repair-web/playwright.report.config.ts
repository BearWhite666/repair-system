import { defineConfig } from '@playwright/test'
import base from './playwright.config'

const url = 'http://127.0.0.1:12637'
export default defineConfig({
  ...base,
  testMatch: '**/report.spec.ts',
  timeout: 60000,
  use: { ...base.use, baseURL: url },
  webServer: { command: 'npm run dev -- --host 127.0.0.1 --port 12637 --strictPort', url, reuseExistingServer: false },
})
