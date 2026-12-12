import type { CapacitorConfig } from '@capacitor/cli'

/**
 * Capacitor 壳配置（S5-10 用 `npx cap add android` 生成 android/ 工程后生效）。
 *
 * 选 Capacitor 而不是微信小程序的原因见 docs/点检模块-任务清单.md「S5 决策」一节：
 * 现场是内网 HTTP + 无公网域名，小程序强制 HTTPS 合法域名，用不了；
 * 壳内 WebView 走 https://localhost，getUserMedia / 原生相机都不受 HTTP 限制。
 */
const config: CapacitorConfig = {
  appId: 'com.company.pm.mobile',
  appName: 'IFM 点检',
  // 与 vite build.outDir 一致：产物只有一个来源
  webDir: '../pm-web/dist/m',
  server: {
    // 壳里不做本地代理，接口走部署机地址；现场换机器改这里重新打包即可
    androidScheme: 'https',
    cleartext: true
  },
  android: {
    allowMixedContent: true
  }
}

export default config
