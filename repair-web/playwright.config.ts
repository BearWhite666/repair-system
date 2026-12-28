import { defineConfig, devices } from '@playwright/test'

// 默认仅发现真实旅程。无隔离环境时仅允许列举，禁止回落至开发站点。
export default defineConfig({
  testDir: './e2e',
  testMatch: '**/system/**/*.spec.ts',
  outputDir: 'test-results/system-run',
  timeout: 60_000,
  globalTimeout: 10 * 60_000,
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: true,
  reporter: [['list'], ['json', { outputFile: 'test-results/system.json' }]],
  use: {
    ...(process.platform === 'win32' ? { channel: 'msedge' } : {}),
    baseURL: 'http://127.0.0.1:5174',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  globalSetup: './e2e/check-isolation.ts',
  projects: [{ name: 'desktop', use: { ...devices['Desktop Chrome'] } }],
})
