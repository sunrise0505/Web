import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const defaultTarget =
    mode === 'production' ? 'http://202.194.7.29:22222' : 'http://127.0.0.1:22222'
  const target = env.API_PROXY_TARGET || defaultTarget
  return {
    plugins: [vue()],
    server: { port: 3000, strictPort: true, proxy: { '/api': { target }, '/auth': { target } } },
    build: { outDir: 'dist', sourcemap: false },
  }
})
