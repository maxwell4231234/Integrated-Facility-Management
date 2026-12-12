#!/usr/bin/env node
/**
 * 把 dist-apk 同步进 Capacitor 原生工程的 assets。
 *
 * 为什么不用 `npx cap copy`：
 *   Capacitor CLI 用 java.nio 的 Files.copy(COPY_ATTRIBUTES) 复制 web 资源，
 *   开发机上文件元数据写入被策略拦截（EPERM），cap copy / cap sync 会直接失败。
 *   node 的 fs.cpSync 只做普通读写，没有属性复制，因此在受限机器上仍可用。
 *
 * 注意：cap sync 除了拷资源还要生成 capacitor.build.gradle / capacitor.settings.gradle。
 * 这两个文件已入库，所以只要插件没变，用本脚本代替 cap copy 是安全的；
 * 加/删 Capacitor 插件后请到正常环境跑一次 `npx cap sync android`。
 */
import { existsSync, rmSync, mkdirSync, cpSync, readdirSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const src = resolve(root, 'dist-apk')
const dst = resolve(root, 'android/app/src/main/assets/public')

if (!existsSync(src)) {
  console.error(`[sync-web] 找不到 ${src}，先跑 npm run build:apk`)
  process.exit(1)
}
if (!existsSync(resolve(src, 'index.html'))) {
  console.error('[sync-web] dist-apk/index.html 不存在，构建可能没成功')
  process.exit(1)
}

rmSync(dst, { recursive: true, force: true })
mkdirSync(dst, { recursive: true })
cpSync(src, dst, { recursive: true })

const count = readdirSync(dst, { recursive: true }).length
console.log(`[sync-web] ${src} -> ${dst}（${count} 项）`)
