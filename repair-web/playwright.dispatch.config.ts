import { defineConfig } from '@playwright/test'
import base from './playwright.config'

const url = 'http://127.0.0.1:12638'
export default defineConfig({
  ...base,
  testMatch: ['**/dispatch.spec.ts', '**/progress.spec.ts', '**/report.spec.ts'],
  use: { ...base.use, baseURL: url },
  webServer: { command: 'npm run dev -- --host 127.0.0.1 --port 12638 --strictPort', url, reuseExistingServer: false },
})
