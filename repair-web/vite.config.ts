import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => ({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 12636,
    proxy: {
      '/api': {
        target:
          mode === 'emergency-simulation'
            ? 'http://127.0.0.1:18763'
            : (process.env.VITE_API_TARGET ?? 'http://localhost:8080'),
        changeOrigin: true,
      },
    },
  },
}))
