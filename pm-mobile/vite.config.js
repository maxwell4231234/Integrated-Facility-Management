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
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: '../pm-web/dist/m',
    emptyOutDir: true,
    chunkSizeWarningLimit: 1500
  }
})
