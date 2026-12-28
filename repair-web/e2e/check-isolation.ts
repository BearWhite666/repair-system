import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import type { FullConfig } from '@playwright/test'

/** 站点必须通过本轮专用 Vite 启动时提供的随机标记验证。 */
export default async function verify(config: FullConfig) {
  const origin = 'http://127.0.0.1:5174'
  if (config.projects.some((p) => p.use.baseURL !== origin) || process.env.E2E_BASE_URL !== origin)
    throw new Error('请先启动本轮隔离测试环境，禁止连接开发站点')
  const token = readFileSync(resolve('node_modules/.cache/.pipeline-id'), 'utf8').trim()
  if (!/^[a-f0-9]{32}$/.test(token)) throw new Error('隔离标记无效')
  const response = await fetch(origin + '/__test_pipeline', { redirect: 'error', signal: AbortSignal.timeout(3000) })
  if (!response.ok || (await response.text()) !== token) throw new Error('测试环境不属于本轮')
}
