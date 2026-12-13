#!/usr/bin/env node
/**
 * 在无头 Chrome 里把一条点检真正走完：填六类控件 → 上传照片 → 提交 → 落到记录页。
 *
 * 为什么不用接口直接 POST：要验的正是页面这一层——Vant 控件的 v-model 绑没绑对、
 * 判 NG 有没有描红、照片压缩上传、clientRecordId 幂等、提交后跳转。
 * 这些接口测试测不出来。
 *
 * 前置：dev server（VITE_API_TARGET 指本地后端）+ 无头 Chrome（--remote-debugging-port=9222）
 * 用法：PM_TOKEN=... SHOOT_ORIGIN=http://127.0.0.1:5175 PM_TASK=1 node tools/flow.mjs
 */
import { writeFileSync, mkdirSync, existsSync } from 'node:fs'

const PORT = Number(process.env.CDP_PORT || 9222)
const ORIGIN = process.env.SHOOT_ORIGIN || 'http://127.0.0.1:5174'
const OUT = process.env.SHOOT_OUT || '/tmp/shots'
const TOKEN = process.env.PM_TOKEN || ''
const PROFILE = process.env.PM_PROFILE || '{}'
const PHOTO = process.env.PM_PHOTO || '/tmp/shots/03-scan.png'
const TASK = process.env.PM_TASK || '1'
const NG = process.env.PM_NG === '1'  // 判 NG 场景：勾「异常」且不填说明，应被本地拦下

mkdirSync(OUT, { recursive: true })
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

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
        const t = (msg.params.args || []).map((a) => a.value ?? a.description ?? a.type).join(' ')
        this.logs.push(`[${msg.params.type}] ${t}`)
      }
      if (msg.method === 'Runtime.exceptionThrown') {
        this.logs.push(`[exception] ${msg.params.exceptionDetails.text} ${msg.params.exceptionDetails.exception?.description || ''}`)
      }
      if (msg.method === 'Network.responseReceived') {
        const { status, url } = msg.params.response
        if (status >= 400 || /inspection\/photos/.test(url)) this.logs.push(`[http ${status}] ${url}`)
      }
      if (msg.method === 'Network.loadingFailed') {
        this.logs.push(`[failed] ${msg.params.errorText} ${msg.params.type}`)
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
    if (r.exceptionDetails) throw new Error(r.exceptionDetails.text)
    return r.result?.value
  }
  async shot(name) {
    const s = await this.send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
    writeFileSync(`${OUT}/${name}.png`, Buffer.from(s.data, 'base64'))
    return `${OUT}/${name}.png`
  }
}

const FILL = (photoText, ng) => `(() => {
  const setVal = (el, v) => {
    el.value = v
    el.dispatchEvent(new Event('input', { bubbles: true }))
    el.dispatchEvent(new Event('change', { bubbles: true }))
  }
  const cards = [...document.querySelectorAll('[id^="item-"]')]
  const done = []
  for (const c of cards) {
    const txt = c.textContent || ''
    let el
    if (txt.includes('机组外观是否完好')) {
      const want = ${JSON.stringify(ng ? '异常' : '正常')}
      el = [...c.querySelectorAll('.van-radio')].find((x) => x.textContent.trim().startsWith(want))
      if (el) { el.click(); done.push('外观=' + want); continue }
    }
    if (txt.includes('出风温度')) {
      el = c.querySelector('input')
      if (el) { setVal(el, '22'); done.push('出风温度=22'); continue }
    }
    if (txt.includes('机组运行声音描述')) {
      el = c.querySelector('textarea')
      if (el) { setVal(el, '运行平稳，无异常异响'); done.push('声音=已填'); continue }
    }
    if (txt.includes('运行模式')) {
      el = [...c.querySelectorAll('.van-radio')].find((x) => x.textContent.includes('制冷'))
      if (el) { el.click(); done.push('运行模式=制冷'); continue }
    }
    if (txt.includes('发现的问题')) {
      el = [...c.querySelectorAll('.van-checkbox')].find((x) => x.textContent.includes('无异常'))
      if (el) { el.click(); done.push('问题=无异常'); continue }
    }
  }
  // 给照片项的那个 file input 挂一个 id，交给 CDP 设文件
  const photoCard = cards.find((c) => (c.textContent || '').includes(${JSON.stringify(photoText)}))
  const fileInput = photoCard && photoCard.querySelector('input.file')
  if (fileInput) fileInput.id = 'pm-photo-input'
  return JSON.stringify({ cards: cards.length, done, photoInput: !!fileInput })
})()`

const main = async () => {
  if (!existsSync(PHOTO)) throw new Error(`找不到用于上传的图片：${PHOTO}`)
  const targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()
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
  await cdp.send('DOM.enable')
  await cdp.send('Emulation.setDeviceMetricsOverride', {
    width: 390, height: 844, deviceScaleFactor: 2, mobile: true
  })

  await cdp.send('Page.navigate', { url: `${ORIGIN}/m/login` })
  await sleep(1500)
  await cdp.evaluate(
    `localStorage.setItem('pm_m_token', ${JSON.stringify(TOKEN)});` +
    `localStorage.setItem('pm_m_profile', ${JSON.stringify(PROFILE)});` +
    // 上次失败的草稿会干扰本轮：照片只存 id，恢复出来永远是「待重拍」
    `Object.keys(localStorage).filter(k => k.startsWith('pm_m_draft_')).forEach(k => localStorage.removeItem(k)); 'ok'`
  )

  await cdp.send('Page.navigate', { url: `${ORIGIN}/m/execute/${TASK}` })
  await sleep(3000)

  const marked = await cdp.evaluate(FILL('现场运行照片', NG))
  console.log('[flow] 定位结果', marked)

  // 上传照片：走真实的 <input type=file>，让页面自己压缩 + 上传
  const doc = await cdp.send('DOM.getDocument', { depth: -1 })
  const q = await cdp.send('DOM.querySelector', { nodeId: doc.root.nodeId, selector: '#pm-photo-input' })
  if (!q.nodeId) throw new Error('没找到照片输入框（PHOTO 条目可能已带图）')
  await cdp.send('DOM.setFileInputFiles', { files: [PHOTO], nodeId: q.nodeId })
  await sleep(9000)

  const state1 = await cdp.evaluate(`(() => {
    const bad = [...document.querySelectorAll('.card.ng')].length
    const txt = (document.body.innerText || '').replace(/\\s+/g, ' ')
    const m = txt.match(/提交点检（(\\d+)\\/(\\d+)）/);
    return JSON.stringify({ ng: bad, progress: m ? m[0] : '?', text: txt.slice(0, 220) })
  })()`)
  console.log('[flow] 填完后', state1)
  console.log('[flow] 截图', await cdp.shot('08-execute-filled'))

  const clicked = await cdp.evaluate(`(() => {
    const b = [...document.querySelectorAll('button')].find((x) => (x.textContent || '').includes('提交点检'))
    if (!b) return 'not-found'
    b.click()
    return 'clicked'
  })()`)
  console.log('[flow] 提交按钮', clicked)

  await sleep(900)
  const toast = await cdp.evaluate(
    `(() => { const t = document.querySelector('.van-toast'); return t ? (t.textContent || '').trim() : '(无提示)' })()`
  )
  console.log('[flow] 点击后提示', toast)

  await sleep(4000)
  const after = await cdp.evaluate(`JSON.stringify({
    url: location.href,
    text: (document.body.innerText || '').replace(/\\s+/g, ' ').slice(0, 400)
  })`)
  console.log('[flow] 提交后', after)
  console.log('[flow] 截图', await cdp.shot('09-after-submit'))

  if (cdp.logs.length) console.log('[flow] 页面日志\n  ' + cdp.logs.slice(-8).join('\n  '))
  ws.close()
}

main().catch((e) => {
  console.error('[flow] 失败:', e.message)
  process.exit(1)
})
