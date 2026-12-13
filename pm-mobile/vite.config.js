import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// 移动端产物直接落到 pm-web/dist/m：打包脚本与 Nginx 只认这一个 web 根，
// 升级时整目录替换，不用为移动端再改一次部署脚本（S5-02）。
export default defineConfig({
  base: '/m/',
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    host: '0.0.0.0',
    port: 5174,
    proxy: {
      '/api': {
        // 默认后端 8080；换端口时用 VITE_API_TARGET=http://127.0.0.1:8087 npm run dev
        target: process.env.VITE_API_TARGET || 'http://127.0.0.1:8080',
        changeOrigin: true,
        /**
         * 实测（2026-12-13，vite dev + 本地 8087 后端）：默认转发会把
         * `Authorization` 头丢掉，于是页面里每个请求都被后端判 1005「未登录」，
         * 表现为「刚登录就弹回登录页」，而直连后端同一条请求是 200。
         * 这里显式补一次，别让本地联调再被这个假象带偏。
         */
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq, req) => {
            const auth = req.headers && req.headers.authorization
            if (auth) proxyReq.setHeader('authorization', auth)
          })
        }
      }
    }
  },
  build: {
    outDir: '../pm-web/dist/m',
    emptyOutDir: true,
    chunkSizeWarningLimit: 1500
  }
})
