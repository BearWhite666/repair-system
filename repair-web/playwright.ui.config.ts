import { defineConfig } from '@playwright/test'
import base from './playwright.config'

/** 原有验收集，包括需要真实登录的混合用例。 */
export default defineConfig({
  ...base,
  testMatch: /[\\/]e2e[\\/][^\\/]+\.spec\.ts$/,
  outputDir: 'test-results/ui-run',
  globalTimeout: 40 * 60_000,
  reporter: [['list'], ['json', { outputFile: 'test-results/ui.json' }]],
})
