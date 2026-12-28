import { defineConfig } from '@playwright/test'
import base from './playwright.config'

const url = 'http://127.0.0.1:12639'
export default defineConfig({
  ...base,
  testMatch: ['**/notification.spec.ts'],
  use: { ...base.use, baseURL: url },
  webServer: {
    command: 'npm run dev -- --config vite.notification.config.ts --host 127.0.0.1 --port 12639 --strictPort',
    url,
    reuseExistingServer: false,
    env: { VITE_NOTIFICATION_API_TARGET: 'http://127.0.0.1:12649' },
  },
})
