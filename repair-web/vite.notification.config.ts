import { defineConfig, mergeConfig, type UserConfig } from 'vite'
import base from './vite.config'

/**
 * 隔离联调先显式选择后端：未配置不能回落正在运行的 8080。
 * 正式接入须另行授权，然后以 VITE_NOTIFICATION_API_TARGET 明确传入其地址。
 */
export default defineConfig(async (env) => {
  const target = process.env.VITE_NOTIFICATION_API_TARGET
  if (!target || !/^http:\/\/(127\.0\.0\.1|localhost):[1-9]\d{0,4}$/.test(target)) {
    throw new Error('请显式配置 VITE_NOTIFICATION_API_TARGET 为受控本机 HTTP 地址')
  }
  if (new URL(target).port === '8080' && process.env.VITE_NOTIFICATION_ALLOW_ACTIVE !== 'true') {
    throw new Error('隔离联调禁止连接运行中的 8080')
  }
  const defaults = (typeof base === 'function' ? await base(env) : await base) as UserConfig
  return mergeConfig(defaults, {
    server: {
      proxy: {
        '/api': { target, changeOrigin: true },
        '/ws': { target, ws: true, changeOrigin: true },
      },
    },
  })
})
