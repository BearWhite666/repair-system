import { defineConfig, mergeConfig } from 'vite'
import base from './vite.notification.config'

/** 只向本轮回环测试实例代理 HTTP 和 WebSocket。 */
export default defineConfig(async (env) => {
  const id = process.env.TEST_PIPELINE_ID
  if (!id || !/^[a-f0-9]{32}$/.test(id) || process.env.VITE_NOTIFICATION_API_TARGET !== 'http://127.0.0.1:18180')
    throw new Error('缺少隔离环境标记或后端地址错误')
  const config = typeof base === 'function' ? await base(env) : await base
  return mergeConfig(config, {
    plugins: [
      {
        name: 'pipeline-isolation',
        configureServer(server: import('vite').ViteDevServer) {
          server.middlewares.use('/__test_pipeline', (_req, res) => res.end(id))
        },
      },
    ],
  })
})
