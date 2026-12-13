#!/usr/bin/env node
/**
 * 用 Chrome DevTools Protocol 在手机尺寸下逐页截图，供人工核对渲染。
 * 只依赖 Node 22 自带的全局 WebSocket，不引第三方包。
 *
 * 用法：node tools/shoot.mjs  （先起 npm run dev，且 Chrome 已带 --remote-debugging-port=9222）
 */
import { writeFileSync, mkdirSync } from 'node:fs'

const PORT = Number(process.env.CDP_PORT || 9222)
const ORIGIN = process.env.SHOOT_ORIGIN || 'http://127.0.0.1:5174'
const OUT = process.env.SHOOT_OUT || '/tmp/shots'
const TOKEN = process.env.PM_TOKEN || ''
const PROFILE = process.env.PM_PROFILE || ''

mkdirSync(OUT, { recursive: true })

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

async function listTargets() {
  const r = await fetch(`http://127.0.0.1:${PORT}/json/list`)
  return r.json()
}

class Cdp {
  constructor(ws) {
    this.ws = ws
    this.id = 0
    this.pending = new Map()
    this.logs = []
    ws.addEventListener('message', (ev) => {
      const msg = JSON.parse(ev.data)
      if (msg.id && this.pending.has(msg.id)) {
        const { resolve, reject } = this.pending.get(msg.id)
        this.pending.delete(msg.id)
        msg.error ? reject(new Error(JSON.stringify(msg.error))) : resolve(msg.result)
        return
      }
      if (msg.method === 'Runtime.consoleAPICalled') {
        const text = (msg.params.args || []).map((a) => a.value ?? a.description ?? a.type).join(' ')
        this.logs.push(`[${msg.params.type}] ${text}`)
      }
      if (msg.method === 'Runtime.exceptionThrown') {
        const d = msg.params.exceptionDetails
        this.logs.push(`[exception] ${d.text} ${d.exception?.description || ''}`)
      }
      if (msg.method === 'Network.responseReceived') {
        const { status, url } = msg.params.response
        if (status >= 400) this.logs.push(`[http ${status}] ${url}`)
      }
    })
  }
  send(method, params = {}) {
    const id = ++this.id
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject })
      this.ws.send(JSON.stringify({ id, method, params }))
      setTimeout(() => {
        if (this.pending.has(id)) {
          this.pending.delete(id)
          reject(new Error(`CDP 超时 ${method}`))
        }
      }, 30000)
    })
  }
  async evaluate(expression) {
    const r = await this.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })
    return r.result?.value
  }
}

const PAGES = [
  { name: '01-login', path: '/m/login', auth: false, wait: 1200 },
  { name: '02-tasks', path: '/m/tasks', auth: true, wait: 1800 },
  { name: '03-scan', path: '/m/scan', auth: true, wait: 2500 },
  { name: '04-records', path: '/m/records', auth: true, wait: 1800 },
  { name: '05-profile', path: '/m/profile', auth: true, wait: 1500 },
  { name: '06-execute-missing', path: '/m/execute/999999', auth: true, wait: 2200 },
  { name: '07-execute-task', path: '/m/execute/2', auth: true, wait: 2800 },
  { name: '08-record-detail', path: '/m/records/1', auth: true, wait: 2500 }
]

const main = async () => {
  const targets = await listTargets()
  const page = targets.find((t) => t.type === 'page')
  if (!page) throw new Error('没有可用的 page target')

  const ws = new WebSocket(page.webSocketDebuggerUrl)
  await new Promise((res, rej) => {
    ws.addEventListener('open', res, { once: true })
    ws.addEventListener('error', rej, { once: true })
  })
  const cdp = new Cdp(ws)

  await cdp.send('Page.enable')
  await cdp.send('Runtime.enable')
  await cdp.send('Network.enable')
  // 手机尺寸：Pixel 类，DPR 2
  await cdp.send('Emulation.setDeviceMetricsOverride', {
    width: 390, height: 844, deviceScaleFactor: 2, mobile: true
  })
  await cdp.send('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 })

  // 先落一个同源页面，才能写 localStorage
  await cdp.send('Page.navigate', { url: `${ORIGIN}/m/login` })
  await sleep(1500)
  if (TOKEN) {
    await cdp.evaluate(
      `localStorage.setItem('pm_m_token', ${JSON.stringify(TOKEN)});` +
      `localStorage.setItem('pm_m_profile', ${JSON.stringify(PROFILE || '{}')}); 'ok'`
    )
    const back = await cdp.evaluate(`JSON.stringify({
      origin: location.origin,
      token: (localStorage.getItem('pm_m_token') || '').slice(0, 16),
      tokenLen: (localStorage.getItem('pm_m_token') || '').length,
      profileLen: (localStorage.getItem('pm_m_profile') || '').length
    })`)
    console.log(`[shoot] 注入结果 ${back}`)
    // 在页面上下文里直接打一次接口：能区分「前端没带 token」和「后端不认这个 token」
    const apiBase = await cdp.evaluate(`(window.__PM_API__ || '')`)
    const probe = await cdp.evaluate(`fetch('${process.env.PM_API_PROBE || 'http://127.0.0.1:8087/api'}/inspection/mobile/tasks', {
      headers: { Authorization: 'Bearer ' + localStorage.getItem('pm_m_token') }
    }).then(r => r.text()).then(t => t.slice(0, 160)).catch(e => 'ERR ' + e.message)`)
    console.log(`[shoot] 接口探测 ${probe}`)
    // 前端真正用的 baseURL（决定有没有走 vite 代理）
    const baseUrl = await cdp.evaluate(
      `import('/m/src/utils/http.js').then(m => m.default.defaults.baseURL).catch(e => 'ERR ' + e.message)`
    )
    console.log(`[shoot] 前端 baseURL = ${baseUrl}`)
  } else {
    console.log('[shoot] 没给 PM_TOKEN，只能截登录页')
  }

  const report = []
  // SHOOT_PATH=/m/execute/3 时只截这一页，便于单点复查
  const pages = process.env.SHOOT_PATH
    ? [{ name: process.env.SHOOT_NAME || 'one', path: process.env.SHOOT_PATH, auth: true, wait: 2600 }]
    : PAGES
  for (const p of pages) {
    cdp.logs.length = 0
    await cdp.send('Page.navigate', { url: `${ORIGIN}${p.path}` })
    await sleep(p.wait)
    const info = await cdp.evaluate(`(() => {
      const app = document.querySelector('#app')
      const txt = (document.body.innerText || '').replace(/\\s+/g, ' ').slice(0, 300)
      return {
        url: location.href,
        title: document.title,
        appHTML: app ? app.innerHTML.length : -1,
        text: txt,
        bodyBg: getComputedStyle(document.body).backgroundColor,
        hasVan: !!document.querySelector('.van-page, .van-nav-bar, [class*=van-]')
      }
    })()`)
    const shot = await cdp.send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    const file = `${OUT}/${p.name}.png`
    writeFileSync(file, Buffer.from(shot.data, 'base64'))
    report.push({ name: p.name, path: p.path, ...info, logs: [...cdp.logs], file })
  }

  writeFileSync(`${OUT}/report.json`, JSON.stringify(report, null, 2))
  for (const r of report) {
    console.log(`\n=== ${r.name} ${r.path} → ${r.url}`)
    console.log(`  跳过登录=${r.url.includes('/login') ? '是' : '否'} appHTML=${r.appHTML} bg=${r.bodyBg} van=${r.hasVan}`)
    console.log(`  文本: ${r.text.slice(0, 160)}`)
    if (r.logs.length) console.log(`  日志:\n    ${r.logs.slice(0, 8).join('\n    ')}`)
  }
  ws.close()
}

main().catch((e) => {
  console.error('[shoot] 失败:', e.message)
  process.exit(1)
})
