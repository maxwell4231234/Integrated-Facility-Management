#!/usr/bin/env node
/**
 * 构建 Capacitor 壳用的 web 产物（base=/，输出 dist-apk）。
 *
 * 为什么要有这个脚本，而不是直接用 `vite build --base /`：
 *
 * 1) **API 地址必须写绝对**。H5 走 `/m/` 时页面和接口同源，`/api` 相对路径没问题；
 *    但装进壳里页面是 `https://localhost`，相对 `/api` 会打到 `https://localhost/api`，
 *    手机上永远登录不上（2026-12-13 在 Pixel_API34 上实测：登录页能渲染，点登录必失败）。
 *    壳里的接口地址只能来自构建期注入的 `VITE_API_BASE`。
 *
 * 2) **版本号要能看见**。`VITE_APP_VERSION` 只有 `package-release.sh` 给 Web 构建注入过，
 *    APK 这条链一直没注入，导致登录页底部显示「版本 dev」，现场报版本没法对。
 *
 * 用法：
 *   npm run build:apk                                  # 用默认内网地址
 *   PM_API_BASE=http://10.0.0.8:18183/api npm run build:apk   # 换环境
 */
import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const repoRoot = resolve(root, '..')

// 默认指向生产机：18183 单端口同时提供页面与 /api（见 docs/交付说明.md「访问 http://192.168.1.63:18183/」）
const DEFAULT_API_BASE = 'http://192.168.1.63:18183/api'

const apiBase = (process.env.PM_API_BASE || DEFAULT_API_BASE).replace(/\/+$/, '')

let appVersion = process.env.VITE_APP_VERSION || ''
if (!appVersion) {
  const versionFile = resolve(repoRoot, 'VERSION')
  appVersion = existsSync(versionFile) ? readFileSync(versionFile, 'utf8').trim() : ''
}
if (!appVersion) {
  console.warn('[build-apk] 读不到 VERSION，版本号回落 dev')
  appVersion = 'dev'
}
if (!/^https?:\/\//.test(apiBase)) {
  console.error(`[build-apk] PM_API_BASE 必须是绝对地址（含 http:// 或 https://），当前是：${apiBase}`)
  process.exit(1)
}

console.log(`[build-apk] 版本 ${appVersion}`)
console.log(`[build-apk] 接口 ${apiBase}`)

execFileSync(
  process.execPath,
  [resolve(root, 'node_modules/vite/bin/vite.js'), 'build', '--base', '/', '--outDir', 'dist-apk', '--emptyOutDir'],
  {
    cwd: root,
    stdio: 'inherit',
    env: { ...process.env, VITE_API_BASE: apiBase, VITE_APP_VERSION: appVersion },
  }
)

const built = resolve(root, 'dist-apk/assets')
console.log(`[build-apk] 完成，产物在 dist-apk/`)
