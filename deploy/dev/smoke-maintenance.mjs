// 维保模块冒烟验收脚本（17 条验收断言，一条一个 ok()）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-maintenance.mjs
// 可用环境变量覆盖：
//   PM_API            默认 http://127.0.0.1:18183/api（脚本会建项目/作业/报告/模板/临时账号，别指向正式库）
//   PM_USER / PM_PWD  默认 admin / Admin@123
//   PM_MANAGE_PWD     默认 Manage@123（清格、清年导入、删项目、删报告、重置模板、建角色用户要管理态；
//                     也兼容 PM_MANAGE_PWD / PM_MANAGE_PASSWORD）
//
// 自建自清（全部带 `[SMK]-<stamp>` 标记，可重复跑互不干扰）：
//   · 隔离空年份（dashboard total=0）里建项目并排程：改周期、清格、导入清年、删项目、放行导入重名、日志/权限、完成率/维保人；
//   · 当年（当前系统年）建 1 个停用清空验证项目；
//   · 报告（定稿锁定、旧 version 迁移、复制、并发照片、bundle/json）；
//   · 临时模板（删后同码重建）与 reset（恢复内置 10 条）；
//   · 临时角色/用户（仅 works:write / works:view，测 1006 与 undo；系统无删用户接口，结束时解绑角色并停用账号、删除临时角色）。
//   结束按 [SMK]-<stamp> 反查清理：项目先撤销 DONE/DELAY/CANCEL 再物理删（连带作业与附件），报告、模板、角色逐个删，临时账号停用并解绑。
//
// 注意：接口开启 default-property-inclusion: non_null，null 字段不会出现在 JSON 里，
// 断言统一用 `== null`（同时覆盖 null 与 undefined），不要用 `=== null`。
//
// 覆盖断言（对应 docs/维保模块-优化清单.md 文末映射表 1~17）：
//   1 改周期重算保留 DONE/完成日期/附件     10 复制报告清照片页与审核归档
//   2 清格含 DONE 保留/空白删（需管理态）    11 同槽位并发 1 成功 1 个 1009
//   3 导入 clearYear 开关与保留口径          12 DONE delay/undo 与日志
//   4 删带附件项目无孤儿附件                13 作业日志字段与无权限 1006
//   5 停用清空白 PENDING，启用不生成         14 works:write 可 undo，无 schedule:write 1006
//   6 导入同名两行 conflicts 与 strict 跳过  15 完成率 33.3% 与 CANCEL 不进分母 50.0%
//   7 删模板可重建；reset 管理态 1002/10 条  16 inspectorId 回显与姓名快照
//   8 定稿锁定 1001/撤回可改/审计动作        17 bundle/json 只收合法 JSON 对象
//   9 旧 version 改年月 1009 不搬，正确版本搬迁
// 脚本作为验收证据时只输出 17 行 PASS/FAIL，造数/清理动作不占用 ok()。

import zlib from 'node:zlib'

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || process.env.PM_MANAGE_PWD
  || process.env.PM_MANAGE_PASSWORD || 'Manage@123'

let TOKEN = ''
let FRESH_TOKEN = '' // 同一 admin 的另一登录会话，不进管理态，用来验证 1002
let ADMIN_ID = 0
let ADMIN_NAME = ''
const results = []

const ok = (name, cond, extra = '') => {
  results.push({ name, pass: !!cond })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

const pad = (n) => String(n).padStart(2, '0')
const now = new Date()
const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}-${String(now.getMilliseconds()).padStart(3, '0')}`
const TAG = `[SMK]-${stamp}`
const NAME = (x) => `${TAG}-${x}`
const CY = now.getFullYear()

// ---------------------------------------------------------------- HTTP 基础

async function request(method, path, body, opts = {}) {
  const headers = {}
  if (opts.auth !== false) headers.Authorization = `Bearer ${opts.token || TOKEN}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined && body !== null) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (opts.raw) return { status: r.status, headers: r.headers, buf: Buffer.from(await r.arrayBuffer()) }
  const text = await r.text()
  try {
    return JSON.parse(text)
  } catch (e) {
    return { raw: text }
  }
}

/** 取 data；业务失败返回 null 并把 code/message 记在 lastError（断言里要查 code 的场景用 request） */
let lastError = null
async function api(method, path, body, opts) {
  const r = await request(method, path, body, opts)
  if (r.code === 0) {
    lastError = null
    return r.data === undefined ? true : r.data
  }
  lastError = { code: r.code, message: r.message }
  return null
}

/** 造数/前置步骤用：失败直接抛出，避免把「前置没搭起来」误算成断言 FAIL */
async function call(method, path, body, opts) {
  const r = await request(method, path, body, opts)
  if (r.code !== 0) {
    throw new Error(`${method} ${path} 失败：code=${r.code} ${r.message || ''}`)
  }
  return r.data === undefined ? true : r.data
}

/** multipart 上传（boundary 由 fetch 生成） */
async function uploadPost(path, form, token = TOKEN) {
  const r = await fetch(BASE + path, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    body: form
  })
  const text = await r.text()
  try {
    return JSON.parse(text)
  } catch (e) {
    return { raw: text }
  }
}

async function downloadRaw(path, token = TOKEN) {
  const r = await fetch(BASE + path, { headers: { Authorization: `Bearer ${token}` } })
  return { status: r.status, buf: Buffer.from(await r.arrayBuffer()) }
}

async function login(u, p) {
  const r = await request('POST', '/system/auth/login', { username: u, password: p }, { auth: false })
  if (r.code !== 0) throw new Error(`登录失败 ${u}: ${r.code} ${r.message || ''}`)
  return r.data.token
}

/** H2 的 DATABASE_TO_LOWER=TRUE 会把列名变小写，按忽略大小写取键 */
const val = (row, key) => {
  const k = Object.keys(row).find((x) => x.toLowerCase() === key.toLowerCase())
  return k === undefined ? undefined : row[k]
}
const blank = (v) => v == null || v === ''

// ---------------------------------------------------------------- 测试素材

const CRC_TABLE = (() => {
  const t = new Int32Array(256)
  for (let n = 0; n < 256; n++) {
    let c = n
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    t[n] = c
  }
  return t
})()

const crc32 = (buf) => {
  let c = -1
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8)
  return (c ^ -1) >>> 0
}

/** 极简 zip（store 不压缩），xlsx 用 */
function zipStore(entries) {
  const locals = []
  const centrals = []
  let offset = 0
  for (const [name, content] of entries) {
    const nameBuf = Buffer.from(name, 'utf8')
    const data = Buffer.from(content, 'utf8')
    const crc = crc32(data)
    const local = Buffer.alloc(30)
    local.writeUInt32LE(0x04034b50, 0)
    local.writeUInt16LE(20, 4)
    local.writeUInt16LE(0x0800, 6)
    local.writeUInt32LE(crc, 14)
    local.writeUInt32LE(data.length, 18)
    local.writeUInt32LE(data.length, 22)
    local.writeUInt16LE(nameBuf.length, 26)
    locals.push(local, nameBuf, data)
    const central = Buffer.alloc(46)
    central.writeUInt32LE(0x02014b50, 0)
    central.writeUInt16LE(20, 4)
    central.writeUInt16LE(20, 6)
    central.writeUInt16LE(0x0800, 8)
    central.writeUInt32LE(crc, 16)
    central.writeUInt32LE(data.length, 20)
    central.writeUInt32LE(data.length, 24)
    central.writeUInt16LE(nameBuf.length, 28)
    central.writeUInt32LE(offset, 42)
    centrals.push(central, nameBuf)
    offset += local.length + nameBuf.length + data.length
  }
  const centralBuf = Buffer.concat(centrals)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(entries.length, 8)
  end.writeUInt16LE(entries.length, 10)
  end.writeUInt32LE(centralBuf.length, 12)
  end.writeUInt32LE(offset, 16)
  return Buffer.concat([...locals, centralBuf, end])
}

const xmlEsc = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;')
  .replace(/>/g, '&gt;').replace(/"/g, '&quot;')

const colRef = (i) => {
  let s = ''
  let n = i + 1
  while (n > 0) {
    const r = (n - 1) % 26
    s = String.fromCharCode(65 + r) + s
    n = Math.floor((n - 1) / 26)
  }
  return s
}

/** 极简 xlsx（inlineStr 单元格），供项目库导入预览/提交识别 */
function makeXlsx(rows, sheetName = '年度维保计划') {
  const sheetRows = rows.map((row, r) => {
    const cells = row.map((v, c) => {
      if (v === null || v === undefined || v === '') return ''
      return `<c r="${colRef(c)}${r + 1}" t="inlineStr"><is><t xml:space="preserve">${xmlEsc(v)}</t></is></c>`
    }).join('')
    return `<row r="${r + 1}">${cells}</row>`
  }).join('')
  return zipStore([
    ['[Content_Types].xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
      + '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
      + '<Default Extension="xml" ContentType="application/xml"/>'
      + '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
      + '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
      + '</Types>'],
    ['_rels/.rels', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
      + '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>'
      + '</Relationships>'],
    ['xl/workbook.xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
      + `<sheets><sheet name="${xmlEsc(sheetName)}" sheetId="1" r:id="rId1"/></sheets></workbook>`],
    ['xl/_rels/workbook.xml.rels', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
      + '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>'
      + '</Relationships>'],
    ['xl/worksheets/sheet1.xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
      + `<sheetData>${sheetRows}</sheetData></worksheet>`]
  ])
}

const PNG_SIG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8AAAwAB/gGiAgAAAABJRU5ErkJggg==',
  'base64'
)

const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

// ---------------------------------------------------------------- 清理台账

const createdReports = []
const createdTemplates = []
const createdUsers = []
const createdRoles = []
/** itemId → { name, years:Set<number> } */
const trackedItems = new Map()

function trackItem(id, name) {
  if (id != null && name) trackedItems.set(Number(id), { name, years: new Set() })
}
function trackYear(id, year) {
  const meta = trackedItems.get(Number(id))
  if (meta) meta.years.add(year)
}

async function ensureManage() {
  const st = await request('GET', '/system/manage-auth/status')
  if (st.code !== 0 || !st.data || st.data.verified !== true) {
    const v = await request('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
    if (v.code !== 0) throw new Error(`管理密码验证失败：${v.code} ${v.message || ''}`)
  }
}

async function mkItem(label, fields = {}) {
  const name = NAME(label)
  const id = Number(await call('POST', '/maintenance/items', {
    name, system: 'OTHER', mode: 'SELF', cycle: 'MONTH', content: `${TAG} 验收脚本临时项目`,
    owner: '验收脚本', startMonth: 1, anchorDay: 10, active: 1, reschedule: false, ...fields
  }))
  trackItem(id, name)
  return { id, name }
}

async function scheduleItem(id, year, extra = {}) {
  await ensureManage()
  const res = await call('POST', '/maintenance/schedule/auto', { year, itemIds: [id], ...extra })
  trackYear(id, year)
  return res
}

/** 某项目某年某月的作业行（按项目名 keyword 缩小后按 itemId 精确过滤） */
async function monthWorks(year, month, item) {
  const r = await api('GET', `/maintenance/works/month?year=${year}&month=${month}&keyword=${encodeURIComponent(item.name)}`)
  return ((r && r.rows) || []).filter((w) => Number(w.itemId) === Number(item.id)).map((w) => ({ ...w, month }))
}

async function allWorksOfYear(year, item) {
  const out = []
  for (let m = 1; m <= 12; m++) out.push(...(await monthWorks(year, m, item)))
  return out
}

async function findItemByName(name) {
  const page = await call('GET', `/maintenance/items?keyword=${encodeURIComponent(name)}&page=1&size=20`)
  const row = (page.list || []).find((it) => it.name === name)
  return row || null
}

async function createReport(month, over = {}) {
  const devNo = `SMK-${stamp.replace(/[^0-9]/g, '').slice(-12)}-${createdReports.length + 1}`
  const id = Number(await call('POST', '/maintenance/reports', {
    sysCode: 'elevator', tplCode: 'halfMonth', titlePrefix: `${TAG}-报告`,
    reportYear: 2026, reportMonth: month, devNo, devName: `${TAG}-验收电梯`,
    worker: '张三', remark: '初始', ...over
  }))
  createdReports.push(id)
  return id
}

/** 以报告当前详情构造 PUT 请求体（补齐所有会被 fill 覆盖的字段，避免局部保存把旧值清掉） */
function reportBody(r, over = {}) {
  const b = {
    sysCode: r.sysCode, tplCode: r.tplCode, titlePrefix: r.titlePrefix,
    reportYear: r.reportYear, reportMonth: r.reportMonth,
    devNo: r.devNo, devName: r.devName, devModel: r.devModel, devLoc: r.devLoc,
    careTime: r.careTime, owner: r.owner, vendor: r.vendor, worker: r.worker,
    materials: r.materials, testRun: r.testRun, remark: r.remark, seq: r.seq,
    photoPages: r.photoPages,
    archiveDept: r.archiveDept, archiveDate: r.archiveDate, archiver: r.archiver,
    reviewer: r.reviewer, oppo: r.oppo, oppoReviewer: r.oppoReviewer, reviewDate: r.reviewDate,
    workId: r.workId, itemId: r.itemId, eqpId: r.eqpId,
    version: r.version
  }
  for (const k of Object.keys(b)) {
    if (b[k] === undefined) delete b[k]
  }
  return { ...b, ...over }
}

async function uploadPhoto(rid, pageNo, slotNo, bytes, name) {
  const fd = new FormData()
  fd.append('file', new Blob([bytes], { type: name.endsWith('.png') ? 'image/png' : 'image/jpeg' }), name)
  return uploadPost(`/maintenance/reports/${rid}/bundle/photos?pageNo=${pageNo}&slotNo=${slotNo}`, fd)
}

async function uploadJson(rid, bytes, name = 'report.json') {
  const fd = new FormData()
  fd.append('file', new Blob([bytes], { type: 'application/json' }), name)
  return uploadPost(`/maintenance/reports/${rid}/bundle/json`, fd)
}

async function uploadWorkAttach(workId, files) {
  const fd = new FormData()
  for (const [fileName, buf, mime] of files) fd.append('files', new Blob([buf], { type: mime }), fileName)
  return uploadPost(`/maintenance/works/${workId}/attachments`, fd)
}

async function importPreview(year, rows, fileName) {
  await ensureManage()
  const fd = new FormData()
  fd.append('file', new Blob([makeXlsx(rows)], { type: XLSX_MIME }), fileName)
  return uploadPost(`/maintenance/items/import/preview?year=${year}`, fd)
}

const ITEM_HEADER = ['维保名称', '所属系统', '执行方式', '维保周期', '维保内容', '执行责任方',
  '1月', '2月', '3月', '4月']

// ---------------------------------------------------------------- 清理

async function cleanup() {
  try {
    await ensureManage()
  } catch (e) {
    // 管理态拿不到也继续尝试，后面每条都独立 try
  }
  for (const rid of [...createdReports].reverse()) {
    try { await request('DELETE', `/maintenance/reports/${rid}`) } catch (e) { /* ignore */ }
  }
  // 系统没有删除用户的接口：先解绑角色并停用（保留一个停用账号），角色解绑后可正常删除
  for (const u of [...createdUsers].reverse()) {
    try {
      await request('PUT', `/system/users/${u.id}`, {
        username: u.username, realName: u.realName, post: u.post || '', status: 0, roleIds: []
      })
    } catch (e) { /* ignore */ }
  }
  for (const roleId of [...createdRoles].reverse()) {
    try {
      await request('DELETE', `/system/roles/${roleId}`)
    } catch (e) { /* ignore */ }
  }
  // 合并台账与按标记反查到的项目（导入创建的项目只在反查里）
  const targets = new Map()
  for (const [id, meta] of trackedItems) targets.set(id, { name: meta.name, years: new Set(meta.years) })
  try {
    const page = await request('GET', `/maintenance/items?keyword=${encodeURIComponent(TAG)}&page=1&size=200`)
    if (page.code === 0 && page.data && Array.isArray(page.data.list)) {
      for (const it of page.data.list) {
        if (String(it.name || '').startsWith(TAG) && !targets.has(Number(it.id))) {
          targets.set(Number(it.id), { name: it.name, years: new Set([CY]) })
        }
      }
    }
  } catch (e) { /* ignore */ }
  for (const [id, meta] of targets) {
    try {
      const years = new Set(meta.years)
      years.add(CY)
      for (const y of years) {
        for (const m of [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12]) {
          const r = await request('GET', `/maintenance/works/month?year=${y}&month=${m}&keyword=${encodeURIComponent(meta.name)}`)
          const rows = (r.code === 0 && r.data && r.data.rows) || []
          for (const w of rows) {
            if (Number(w.itemId) === id && ['DONE', 'DELAY', 'CANCEL'].includes(w.status)) {
              await request('POST', `/maintenance/works/${w.id}/undo`, undefined)
            }
          }
        }
      }
      await request('DELETE', `/maintenance/items/${id}`)
    } catch (e) { /* ignore */ }
  }
  for (const tid of createdTemplates) {
    try { await request('DELETE', `/maintenance/report-templates/${tid}`) } catch (e) { /* ignore */ }
  }
}

// ---------------------------------------------------------------- 主流程

async function main() {
  console.log(`== 维保模块冒烟验收 · ${BASE} · ${stamp} ==`)
  TOKEN = await login(USER, PWD)
  const me = await call('GET', '/system/auth/me')
  ADMIN_ID = Number(val(me, 'userId'))
  ADMIN_NAME = val(me, 'realName') || val(me, 'username')
  await ensureManage()
  FRESH_TOKEN = await login(USER, PWD)

  // 选 7 个空年份（dashboard total=0）做隔离造数，避免影响库里原有数据
  const pickEmptyYears = async (count) => {
    const out = []
    let y = 5000 + (Number(stamp.replace(/\D/g, '').slice(-4)) % 2000)
    let guard = 0
    while (out.length < count && guard < 120 && y < 9999) {
      guard++
      const d = await request('GET', `/maintenance/dashboard?year=${y}`)
      if (d.code === 0 && d.data && Number(d.data.total || 0) === 0) out.push(y)
      y++
    }
    if (out.length < count) throw new Error('找不到足够的空年份')
    return out
  }
  const [Y1, Y2, Y3, Y4, Y5, Y6, Y7] = await pickEmptyYears(7)

  try {
    // ======================================================== 断言 1：改周期重算保留 DONE/完成日期/附件
    const item1 = await mkItem('cycle', { cycle: 'MONTH', system: 'ELEVATOR', mode: 'SELF', startMonth: 1, anchorDay: 5 })
    await scheduleItem(item1.id, Y1)
    const jan1 = await monthWorks(Y1, 1, item1)
    if (jan1.length !== 1) throw new Error(`断言1 前置：MONTH 项目 1 月应 1 条作业，实际 ${jan1.length}`)
    const wCycleId = jan1[0].id
    await call('POST', `/maintenance/works/${wCycleId}/complete`, { doneDate: `${Y1}-01-06`, note: `${TAG} 改周期前完成` })
    const beforeCycle = await call('GET', `/maintenance/works/${wCycleId}`)
    const att1 = await uploadWorkAttach(wCycleId, [['accept.png', PNG, 'image/png']])
    if (att1.code !== 0 || !Array.isArray(att1.data) || att1.data.length !== 1) {
      throw new Error(`断言1 前置：上传作业附件失败 code=${att1.code} ${att1.message || ''}`)
    }
    const attachId1 = att1.data[0].id
    const autoQuarter = await scheduleItem(item1.id, Y1, { cycle: 'QUARTER' })
    const worksAfterCycle = await allWorksOfYear(Y1, item1)
    const doneAfter = worksAfterCycle.find((w) => w.id === wCycleId)
    const otherAfter = worksAfterCycle.filter((w) => w.month !== 1).sort((a, b) => a.month - b.month)
    const dlAtt = await downloadRaw(`/maintenance/work-attachments/${attachId1}/download`)
    const cond1 = autoQuarter.works === 4 && worksAfterCycle.length === 4
      && !!doneAfter && doneAfter.status === 'DONE'
      && doneAfter.doneDate === beforeCycle.doneDate
      && doneAfter.cycleCode === beforeCycle.cycleCode && doneAfter.planDate === beforeCycle.planDate
      && otherAfter.map((w) => w.month).join(',') === '4,7,10'
      && otherAfter.every((w) => w.status === 'PENDING' && w.cycleCode === 'QUARTER')
      && dlAtt.status === 200 && dlAtt.buf.equals(PNG)
    ok('断言1 MONTH 作业完成(DONE)后改 QUARTER 重算：DONE/完成日期/附件保留，其余槽位按季度生成', cond1,
      `works=${worksAfterCycle.length} months=${worksAfterCycle.map((w) => w.month).join(',')} done=${doneAfter && doneAfter.status} doneDate=${doneAfter && doneAfter.doneDate} attach=${dlAtt.status}/${dlAtt.buf.length}B`)

    // ======================================================== 断言 2：清格含 DONE（未进管理态 1002）
    const item2 = await mkItem('clear', { cycle: 'HALF', system: 'FIRE', mode: 'OUT', startMonth: 1, anchorDay: 1 })
    await scheduleItem(item2.id, Y2)
    const jan2 = (await monthWorks(Y2, 1, item2)).sort((a, b) => Number(a.seq) - Number(b.seq))
    if (jan2.length !== 3) throw new Error(`断言2 前置：半月项目 1 月应 3 条作业，实际 ${jan2.length}`)
    await call('POST', `/maintenance/works/${jan2[0].id}/complete`, { doneDate: `${Y2}-01-01`, note: `${TAG} 清格保留 DONE` })
    await call('PUT', `/maintenance/works/${jan2[1].id}`, { note: `${TAG} 已登记保留` })
    const clearBody2 = { year: Y2, itemId: item2.id, month: 1 }
    const clearNoManage = await request('POST', '/maintenance/schedule/cell/clear', clearBody2, { token: FRESH_TOKEN })
    await ensureManage()
    const clearRes2 = await call('POST', '/maintenance/schedule/cell/clear', clearBody2)
    const jan2After = await monthWorks(Y2, 1, item2)
    const keptTrace = jan2After.find((w) => Number(w.seq) === 2)
    const cond2 = clearNoManage.code === 1002 && clearRes2.kept === 2 && clearRes2.dropped === 1
      && jan2After.length === 2
      && jan2After.some((w) => w.id === jan2[0].id && w.status === 'DONE')
      && !!keptTrace && keptTrace.status === 'PENDING' && keptTrace.note === `${TAG} 已登记保留`
      && !jan2After.some((w) => Number(w.seq) === 3)
    ok('断言2 清含 DONE 月份：未进管理态 1002；进管理态后 DONE 与有登记 PENDING 保留、空白 PENDING 删除', cond2,
      `noManage=${clearNoManage.code} kept=${clearRes2.kept} dropped=${clearRes2.dropped} left=${jan2After.length}/${jan2After.map((w) => `${w.seq}:${w.status}`).join(',')}`)

    // ======================================================== 断言 3：导入 clearYear 开关与保留口径
    const itemImpA = await mkItem('impA', { cycle: 'MONTH', system: 'ELEVATOR', mode: 'SELF', startMonth: 1, anchorDay: 5 })
    await scheduleItem(itemImpA.id, Y4)
    const impA1 = await monthWorks(Y4, 1, itemImpA)
    const impA2 = await monthWorks(Y4, 2, itemImpA)
    if (impA1.length !== 1 || impA2.length !== 1) throw new Error('断言3 前置：导入保留测试项目作业缺失')
    await call('POST', `/maintenance/works/${impA1[0].id}/complete`, { doneDate: `${Y4}-01-05`, note: `${TAG} 导入保留 DONE` })
    await call('PUT', `/maintenance/works/${impA2[0].id}`, { note: `${TAG} 导入保留已登记` })

    const nameB = NAME('impB')
    const prev3a = await importPreview(Y4, [
      ITEM_HEADER,
      [nameB, '电梯系统', '自行', '月度', `${TAG} 导入B内容`, '甲班', '', '', '月○', '']
    ], `smk-${stamp}-b.xlsx`)
    if (prev3a.code !== 0) throw new Error(`断言3 前置：首次导入预览失败 ${prev3a.code} ${prev3a.message || ''}`)
    const commit3a = await call('POST', '/maintenance/items/import/commit', { token: prev3a.data.token, year: Y4, strict: true })
    const dash3a = await call('GET', `/maintenance/dashboard?year=${Y4}`)
    const itB = await findItemByName(nameB)
    if (itB) trackItem(itB.id, itB.name)
    const worksImpAAfterFirst = await allWorksOfYear(Y4, itemImpA)

    const nameC = NAME('impC')
    const prev3b = await importPreview(Y4, [
      ITEM_HEADER,
      [nameC, '电梯系统', '自行', '月度', `${TAG} 导入C内容`, '乙班', '', '月○', '', '']
    ], `smk-${stamp}-c.xlsx`)
    if (prev3b.code !== 0) throw new Error(`断言3 前置：二次导入预览失败 ${prev3b.code} ${prev3b.message || ''}`)
    const commit3b = await call('POST', '/maintenance/items/import/commit', { token: prev3b.data.token, year: Y4, strict: true, clearYear: true })
    const itC = await findItemByName(nameC)
    if (itC) trackItem(itC.id, itC.name)
    const worksImpAAfterSecond = await allWorksOfYear(Y4, itemImpA)
    const worksC = itC ? await allWorksOfYear(Y4, { id: itC.id, name: itC.name }) : []
    const cond3 = commit3a.cleared === 0 && commit3a.kept === 0 && commit3a.works === 1 && commit3a.newItems === 1
      && dash3a.total === 13 && worksImpAAfterFirst.length === 12
      && worksImpAAfterFirst.some((w) => w.id === impA1[0].id && w.status === 'DONE')
      && commit3b.cleared >= 10 && commit3b.kept >= 2 && commit3b.works === 1
      && worksImpAAfterSecond.length === 2
      && worksImpAAfterSecond.some((w) => w.id === impA1[0].id && w.status === 'DONE')
      && worksImpAAfterSecond.some((w) => w.id === impA2[0].id && w.status === 'PENDING' && w.note === `${TAG} 导入保留已登记`)
      && !!itC && worksC.length === 1 && worksC[0].month === 2
    ok('断言3 导入不传 clearYear 不清任何作业；传 true 保留 DONE/有备注 PENDING、清空白 PENDING，返回 kept ≥ 2', cond3,
      `first cleared=${commit3a.cleared} kept=${commit3a.kept} dash=${dash3a.total} worksA=${worksImpAAfterFirst.length} | second cleared=${commit3b.cleared} kept=${commit3b.kept} worksA=${worksImpAAfterSecond.length} C=${worksC.length}`)

    // ======================================================== 断言 4：删带附件项目后无孤儿附件
    const item4 = await mkItem('del', { cycle: 'MONTH', system: 'ELEVATOR', mode: 'SELF', startMonth: 2, anchorDay: 5 })
    await scheduleItem(item4.id, Y3)
    const feb4 = await monthWorks(Y3, 2, item4)
    if (feb4.length !== 1) throw new Error(`断言4 前置：DEL 项目 2 月应 1 条作业，实际 ${feb4.length}`)
    const wDel = feb4[0]
    const att4 = await uploadWorkAttach(wDel.id, [['del-attach.png', PNG, 'image/png']])
    if (att4.code !== 0 || !Array.isArray(att4.data) || att4.data.length !== 1) {
      throw new Error(`断言4 前置：上传附件失败 code=${att4.code} ${att4.message || ''}`)
    }
    await ensureManage()
    await call('DELETE', `/maintenance/items/${item4.id}`)
    const attAfterDel = await request('GET', `/maintenance/works/${wDel.id}/attachments`)
    const workAfterDel = await request('GET', `/maintenance/works/${wDel.id}`)
    const emptyOrGone = (attAfterDel.code === 0 && Array.isArray(attAfterDel.data) && attAfterDel.data.length === 0)
      || attAfterDel.code === 1008
    const cond4 = emptyOrGone && (workAfterDel.code === 1008 || workAfterDel.code === 404)
    ok('断言4 删除带附件项目后旧作业附件为空/1008，附件与作业已物理清理', cond4,
      `attachments code=${attAfterDel.code} len=${attAfterDel.data ? attAfterDel.data.length : '-'} work code=${workAfterDel.code}`)

    // ======================================================== 断言 5：停用清空白 PENDING，启用不自动生成
    const item5 = await mkItem('toggle', { cycle: 'MONTH', system: 'OTHER', mode: 'SELF', startMonth: 1, anchorDay: 10 })
    await scheduleItem(item5.id, CY)
    const works5 = await allWorksOfYear(CY, item5)
    if (works5.length !== 12) throw new Error(`断言5 前置：停用测试项目当年应 12 条作业，实际 ${works5.length}`)
    const w5Done = works5.find((w) => w.month === 1)
    const w5Trace = works5.find((w) => w.month === 2)
    await call('POST', `/maintenance/works/${w5Done.id}/complete`, { doneDate: `${CY}-01-10`, note: `${TAG} 停用保留 DONE` })
    await call('PUT', `/maintenance/works/${w5Trace.id}`, { note: `${TAG} 停用保留已登记` })
    const toggleOff = await call('POST', `/maintenance/items/${item5.id}/toggle`)
    const works5AfterOff = await allWorksOfYear(CY, item5)
    const toggleOn = await call('POST', `/maintenance/items/${item5.id}/toggle`)
    const works5AfterOn = await allWorksOfYear(CY, item5)
    const cond5 = toggleOff.active === 0 && toggleOff.clearedWorks === 10 && toggleOff.keptWorks === 2
      && works5AfterOff.length === 2
      && works5AfterOff.some((w) => w.id === w5Done.id && w.status === 'DONE')
      && works5AfterOff.some((w) => w.id === w5Trace.id && w.status === 'PENDING' && w.note === `${TAG} 停用保留已登记`)
      && toggleOn.active === 1 && works5AfterOn.length === 2
    ok('断言5 停用项目清当年空白 PENDING，保留 DONE/有登记 PENDING；重新启用不自动生成作业', cond5,
      `off active=${toggleOff.active} cleared=${toggleOff.clearedWorks} kept=${toggleOff.keptWorks} left=${works5AfterOff.length} | on active=${toggleOn.active} left=${works5AfterOn.length}`)

    // ======================================================== 断言 6：导入同名两行 conflicts 与 strict 跳过
    const dupName = NAME('dup')
    const prev6 = await importPreview(Y5, [
      ITEM_HEADER,
      [dupName, '电梯系统', '自行', '月度', `${TAG} 第一行内容`, '甲班', '', '', '月○', ''],
      [dupName, '电梯系统', '委外', '季度', `${TAG} 第二行内容`, '乙班', '月○', '', '', '']
    ], `smk-${stamp}-dup.xlsx`)
    if (prev6.code !== 0) throw new Error(`断言6 前置：重名导入预览失败 ${prev6.code} ${prev6.message || ''}`)
    const pv6 = prev6.data
    const conflict6 = (pv6.conflicts || []).find((c) => c.row === 3 && c.name === dupName
      && c.reason === 'DUPLICATE_IN_FILE' && c.month === 1)
    const commit6 = await call('POST', '/maintenance/items/import/commit', { token: pv6.token, year: Y5, strict: true })
    const itDup = await findItemByName(dupName)
    if (itDup) trackItem(itDup.id, itDup.name)
    const dupM1 = itDup ? await monthWorks(Y5, 1, itDup) : []
    const dupM3 = itDup ? await monthWorks(Y5, 3, itDup) : []
    const cond6 = !!conflict6 && pv6.conflictCount === 1
      && commit6.skipped === 1 && commit6.works === 1 && commit6.newItems === 1
      && !!itDup && itDup.cycle === 'MONTH' && itDup.content === `${TAG} 第一行内容`
      && dupM1.length === 0 && dupM3.length === 1
    ok('断言6 导入模板同名两行：preview conflicts 标重名；strict commit 第二行不覆盖第一行且 skipped 正确', cond6,
      `conflicts=${pv6.conflictCount} row=${conflict6 && conflict6.row} skipped=${commit6.skipped} works=${commit6.works} cycle=${itDup && itDup.cycle} m1=${dupM1.length} m3=${dupM3.length}`)

    // ======================================================== 断言 7：删模板可重建；reset 管理态 1002/10 条
    const roleDigits = stamp.replace(/\D/g, '')
    const tplKey = `smk${roleDigits}`
    const tplBody = {
      sysCode: tplKey, sysName: NAME('测试模板'), shortName: 'SMK', mntSystem: 'OTHER', active: 1,
      cats: [{ catCode: 'smkCat', catName: `${TAG} 类别`, items: '检查项一\n检查项二', materials: '', sortNo: 0 }]
    }
    const tplId1 = Number(await call('POST', '/maintenance/report-templates', tplBody))
    createdTemplates.push(tplId1)
    await call('DELETE', `/maintenance/report-templates/${tplId1}`)
    const tplId2 = Number(await call('POST', '/maintenance/report-templates', tplBody))
    createdTemplates.push(tplId2)
    const tplGot = await call('GET', `/maintenance/report-templates/${tplId2}`)
    const resetNoManage = await request('POST', '/maintenance/report-templates/reset', undefined, { token: FRESH_TOKEN })
    await ensureManage()
    const reset1 = await call('POST', '/maintenance/report-templates/reset')
    const reset2 = await call('POST', '/maintenance/report-templates/reset')
    const tplList = await call('GET', '/maintenance/report-templates')
    const sysCodes = (tplList || []).map((t) => t.sysCode)
    const cond7 = tplId2 > 0 && tplId2 !== tplId1 && tplGot.sysCode === tplKey
      && resetNoManage.code === 1002 && reset1 === 10 && reset2 === 10
      && (tplList || []).length === 10 && new Set(sysCodes).size === 10
    ok('断言7 删除模板后同 sys_code 可重建；reset 未进管理态 1002，进管理态连跑两次均 10 条', cond7,
      `tpl=${tplId1}→${tplId2} resetNoManage=${resetNoManage.code} reset=${reset1}/${reset2} list=${(tplList || []).length}/${new Set(sysCodes).size}`)

    // ======================================================== 断言 8：定稿锁定、撤回可改、审计动作
    const rid8 = await createReport(5, { remark: `${TAG} 原备注` })
    await call('POST', `/maintenance/reports/${rid8}/finalize`)
    const r8Done = await call('GET', `/maintenance/reports/${rid8}`)
    const putLocked = await request('PUT', `/maintenance/reports/${rid8}`, reportBody(r8Done, { remark: `${TAG} 定稿后篡改` }))
    const r8Locked = await call('GET', `/maintenance/reports/${rid8}`)
    await call('POST', `/maintenance/reports/${rid8}/reopen`)
    const r8Reopened = await call('GET', `/maintenance/reports/${rid8}`)
    const putReopened = await request('PUT', `/maintenance/reports/${rid8}`, reportBody(r8Reopened, { remark: `${TAG} 撤回后修改` }))
    const r8Edited = await call('GET', `/maintenance/reports/${rid8}`)
    const auditFin = await api('GET', '/system/audit-logs?module=maintenance&action=finalize&page=1&size=50')
    const auditReo = await api('GET', '/system/audit-logs?module=maintenance&action=reopen&page=1&size=50')
    const finRow = ((auditFin && auditFin.list) || []).find((a) => Number(a.targetId) === rid8
      && String(a.afterJson || '').includes('DONE'))
    const reoRow = ((auditReo && auditReo.list) || []).find((a) => Number(a.targetId) === rid8
      && String(a.afterJson || '').includes('DRAFT'))
    const cond8 = r8Done.status === 'DONE' && putLocked.code === 1001
      && r8Locked.status === 'DONE' && r8Locked.remark === `${TAG} 原备注`
      && r8Reopened.status === 'DRAFT' && putReopened.code === 0
      && r8Edited.remark === `${TAG} 撤回后修改`
      && !!finRow && !!reoRow
    ok('断言8 定稿后 PUT 返回 1001 且内容未变；撤回后可改；审计 action 为 finalize/reopen', cond8,
      `putLocked=${putLocked.code} remark=${r8Locked.remark} reopen=${r8Reopened.status} putAfter=${putReopened.code} audit=${!!finRow}/${!!reoRow}`)

    // ======================================================== 断言 9：旧 version 改年月 1009 不搬；正确版本搬迁
    const rid9 = await createReport(3)
    const up9 = await uploadPhoto(rid9, 0, 0, PNG, 'p9.png')
    if (up9.code !== 0) throw new Error(`断言9 前置：上传照片失败 ${up9.code} ${up9.message || ''}`)
    const r9a = await call('GET', `/maintenance/reports/${rid9}`)
    const v9Old = r9a.version
    const put9b = await request('PUT', `/maintenance/reports/${rid9}`, reportBody(r9a, { remark: `${TAG} 提升版本` }))
    if (put9b.code !== 0) throw new Error(`断言9 前置：提升版本保存失败 ${put9b.code} ${put9b.message || ''}`)
    const r9b = await call('GET', `/maintenance/reports/${rid9}`)
    const stale9 = await request('PUT', `/maintenance/reports/${rid9}`, reportBody(r9b, { reportMonth: 8, version: v9Old }))
    const r9c = await call('GET', `/maintenance/reports/${rid9}`)
    const ph9c = await call('GET', `/maintenance/reports/${rid9}/bundle/photos`)
    const move9 = await request('PUT', `/maintenance/reports/${rid9}`, reportBody(r9c, { reportMonth: 8 }))
    const r9d = await call('GET', `/maintenance/reports/${rid9}`)
    const ph9d = await call('GET', `/maintenance/reports/${rid9}/bundle/photos`)
    const cond9 = up9.data.filePath.startsWith('maintenance/report/2026/03/')
      && r9b.version !== v9Old && stale9.code === 1009
      && r9c.reportMonth === 3 && r9c.bundlePath === r9b.bundlePath
      && r9b.bundlePath.startsWith('maintenance/report/2026/03/')
      && ph9c.length === 1 && ph9c[0].filePath.startsWith('maintenance/report/2026/03/')
      && move9.code === 0 && r9d.reportMonth === 8
      && r9d.bundlePath.startsWith('maintenance/report/2026/08/')
      && ph9d.length === 1 && ph9d[0].filePath.startsWith('maintenance/report/2026/08/')
    ok('断言9 旧 version 改年月返回 1009 且目录仍旧年月；正确 version 保存后文件迁到新目录', cond9,
      `stale=${stale9.code} month=${r9c.reportMonth} ${r9c.bundlePath} → moved=${move9.code} month=${r9d.reportMonth} ${r9d.bundlePath}`)

    // ======================================================== 断言 10：复制报告清照片页与审核归档
    const rid10 = await createReport(6, { remark: `${TAG} 复制源` })
    const up10 = await uploadPhoto(rid10, 0, 0, PNG, 'p10.png')
    if (up10.code !== 0) throw new Error(`断言10 前置：上传照片失败 ${up10.code} ${up10.message || ''}`)
    const r10a = await call('GET', `/maintenance/reports/${rid10}`)
    await call('PUT', `/maintenance/reports/${rid10}`, reportBody(r10a, {
      photoPages: '旧照片说明：第1页', reviewer: '审核人甲', archiveDept: '档案室',
      archiveDate: '2026-07-01', archiver: '归档员乙', oppo: 1,
      oppoReviewer: '复核人丙', reviewDate: '2026-07-02'
    }))
    const rid10d = Number(await call('POST', `/maintenance/reports/${rid10}/duplicate`))
    createdReports.push(rid10d)
    const r10new = await call('GET', `/maintenance/reports/${rid10d}`)
    const ph10new = await call('GET', `/maintenance/reports/${rid10d}/bundle/photos`)
    const ph10src = await call('GET', `/maintenance/reports/${rid10}/bundle/photos`)
    const cond10 = r10new.status === 'DRAFT' && ph10new.length === 0 && ph10src.length === 1
      && blank(r10new.photoPages) && blank(r10new.archiveDept) && blank(r10new.archiveDate)
      && blank(r10new.archiver) && blank(r10new.reviewer) && blank(r10new.oppoReviewer)
      && blank(r10new.reviewDate) && (blank(r10new.oppo) || r10new.oppo === 0)
      && blank(r10new.bundlePath)
    ok('断言10 duplicate 新报告：photos 为空、photoPages 无旧说明、审核/归档字段为空、DRAFT', cond10,
      `status=${r10new.status} photos=${ph10new.length} photoPages=${r10new.photoPages === undefined ? 'empty' : r10new.photoPages} reviewer=${r10new.reviewer === undefined ? 'empty' : r10new.reviewer} archive=${r10new.archiveDept === undefined ? 'empty' : r10new.archiveDept} bundlePath=${r10new.bundlePath === undefined ? 'empty' : r10new.bundlePath}`)

    // ======================================================== 断言 11：同槽位并发照片 1 成功 1 个 1009
    const bigPng = Buffer.alloc(2 * 1024 * 1024, 0)
    PNG.copy(bigPng, 0)
    const bigJpg = Buffer.alloc(2 * 1024 * 1024, 0x41)
    Buffer.from([0xff, 0xd8, 0xff, 0xe0]).copy(bigJpg, 0)
    let race11 = null
    let raceAttempts = 0
    for (let attempt = 1; attempt <= 20 && !race11; attempt++) {
      raceAttempts = attempt
      const rid = await createReport(7)
      const init = await uploadPhoto(rid, 0, 0, PNG, 'init.png')
      if (init.code !== 0) throw new Error(`断言11 前置：初始化照片失败 ${init.code} ${init.message || ''}`)
      const [ra, rb] = await Promise.all([
        uploadPhoto(rid, 0, 1, bigPng, 'race.png'),
        uploadPhoto(rid, 0, 1, bigJpg, 'race.jpg')
      ])
      const codes = [ra.code, rb.code].sort((x, y) => x - y)
      if (codes[0] === 0 && codes[1] === 1009) {
        race11 = { rid, ra, rb }
      } else if (!codes.every((c) => c === 0 || c === 1009)) {
        race11 = { rid, ra, rb, bad: true }
        break
      }
    }
    let cond11 = false
    let ex11 = `${raceAttempts} 次尝试未同时冲突`
    if (race11 && race11.bad) {
      ex11 = `出现非 0/1009：${race11.ra.code}/${race11.ra.message || ''} | ${race11.rb.code}/${race11.rb.message || ''}`
    } else if (race11) {
      const winIsA = race11.ra.code === 0
      const winner = winIsA ? race11.ra : race11.rb
      const loser = winIsA ? race11.rb : race11.ra
      const winBytes = winIsA ? bigPng : bigJpg
      const ph = await call('GET', `/maintenance/reports/${race11.rid}/bundle/photos`)
      const slot1 = (ph || []).filter((p) => Number(p.pageNo) === 0 && Number(p.slotNo) === 1)
      const winName = winner.data.bundleName || String(winner.data.filePath || '').split('/').pop()
      const dl = await downloadRaw(`/maintenance/reports/${race11.rid}/bundle/files/${encodeURIComponent(winName)}`)
      cond11 = loser.code === 1009 && slot1.length === 1
        && slot1[0].filePath === winner.data.filePath
        && dl.status === 200 && dl.buf.equals(winBytes)
      ex11 = `第 ${raceAttempts} 次 codes=${race11.ra.code}/${race11.rb.code} slot1=${slot1.length}/${slot1.length ? slot1[0].filePath : '-'} dl=${dl.status}/${dl.buf.length}B 期望${winBytes.length}B`
    }
    ok('断言11 同槽位并发两张照片：1 成功 1 个 1009（非 500），成功那张可下载', cond11, ex11)

    // ======================================================== 断言 12：DONE delay/undo 与日志
    const itemLogs = await mkItem('logs', { cycle: 'MONTH', system: 'ELEVATOR', mode: 'SELF', startMonth: 3, anchorDay: 5 })
    await scheduleItem(itemLogs.id, Y6)
    const wLogM1 = (await monthWorks(Y6, 1, itemLogs))[0]
    const wLogM2 = (await monthWorks(Y6, 2, itemLogs))[0]
    if (!wLogM1 || !wLogM2) throw new Error('断言12 前置：日志测试项目 1/2 月作业缺失')
    await call('POST', `/maintenance/works/${wLogM1.id}/complete`, { doneDate: `${Y6}-01-05`, note: `${TAG} 完成待撤销` })
    const logsBefore12 = await call('GET', `/maintenance/works/${wLogM1.id}/logs`)
    const delayDone = await request('POST', `/maintenance/works/${wLogM1.id}/delay`, { note: `${TAG} 对 DONE 延期` })
    const logsAfterDelay = await call('GET', `/maintenance/works/${wLogM1.id}/logs`)
    const undoDone = await request('POST', `/maintenance/works/${wLogM1.id}/undo`)
    const wLogAfterUndo = await call('GET', `/maintenance/works/${wLogM1.id}`)
    const logsAfterUndo = await call('GET', `/maintenance/works/${wLogM1.id}/logs`)
    const undoAgain = await request('POST', `/maintenance/works/${wLogM1.id}/undo`)
    const logsAfterAgain = await call('GET', `/maintenance/works/${wLogM1.id}/logs`)
    const latest12 = logsAfterUndo[0] || {}
    const cond12 = logsBefore12.length >= 1 && delayDone.code === 1001
      && logsAfterDelay.length === logsBefore12.length
      && undoDone.code === 0 && wLogAfterUndo.status === 'PENDING' && wLogAfterUndo.doneDate == null
      && logsAfterUndo.length === logsBefore12.length + 1
      && latest12.action === 'UNDO' && latest12.fromStatus === 'DONE' && latest12.toStatus === 'PENDING'
      && Number(latest12.operatorId) === ADMIN_ID && latest12.operatorName === ADMIN_NAME
      && undoAgain.code === 1001 && logsAfterAgain.length === logsAfterUndo.length
    ok('断言12 DONE 调 delay 1001；undo → PENDING 且日志 +1（from DONE/to PENDING/操作人）；PENDING undo 1001 不写日志', cond12,
      `delay=${delayDone.code} undo=${undoDone.code} status=${wLogAfterUndo.status} logs=${logsBefore12.length}→${logsAfterDelay.length}→${logsAfterUndo.length}→${logsAfterAgain.length} latest=${latest12.action}/${latest12.fromStatus}→${latest12.toStatus}/${latest12.operatorName}`)

    // ======================================================== 临时角色/用户（断言 13/14 用）
    const roleCode = `SMKR${roleDigits}`
    const roleId = Number(await call('POST', '/system/roles', { code: roleCode, name: `维保冒烟临时角色-${stamp}`, remark: `维保冒烟脚本临时角色 ${TAG}` }))
    createdRoles.push(roleId)
    await ensureManage()
    await call('PUT', `/system/roles/${roleId}/perms`, { perms: ['maintenance.works:view', 'maintenance.works:write'], dataScope: 'ALL' })
    const tempUsername = `smku_${roleDigits}`
    const tempRealName = `维保冒烟临时用户-${stamp}`
    const tempUserId = Number(await call('POST', '/system/users', {
      username: tempUsername, realName: tempRealName, post: '验收', password: 'Test@123', status: 1, roleIds: [roleId]
    }))
    createdUsers.push({ id: tempUserId, username: tempUsername, realName: tempRealName, post: '验收' })
    const uTokenView = await login(tempUsername, 'Test@123')
    const logsUView = await request('GET', `/maintenance/works/${wLogM1.id}/logs`, undefined, { token: uTokenView })
    // 收回 works:view 后重新登录，JWT 权限才生效
    await ensureManage()
    await call('PUT', `/system/roles/${roleId}/perms`, { perms: ['maintenance.works:write'], dataScope: 'ALL' })
    const uTokenWrite = await login(tempUsername, 'Test@123')
    const logsUNoView = await request('GET', `/maintenance/works/${wLogM1.id}/logs`, undefined, { token: uTokenWrite })

    // ======================================================== 断言 13：作业日志字段与无权限 1006
    const logActions = logsAfterUndo.map((l) => l.action)
    const logsTyped = logsAfterUndo.length >= 2 && logsAfterUndo.every((l) =>
      !!l.action && !!l.fromStatus && !!l.toStatus && !!l.operatorName && !!l.createdAt)
    const cond13 = logsTyped && logActions.includes('COMPLETE') && logActions.includes('UNDO')
      && logsUView.code === 0 && Array.isArray(logsUView.data) && logsUView.data.length === logsAfterUndo.length
      && logsUNoView.code === 1006
    ok('断言13 作业日志返回动作/前后状态/操作人/时间；无 works.view 权限返回 1006', cond13,
      `logs=${logsAfterUndo.length} actions=${logActions.join(',')} view=${logsUView.code} noView=${logsUNoView.code}`)

    // ======================================================== 断言 14：works:write 可 undo；无 schedule:write 1006；清格需管理密码
    await call('POST', `/maintenance/works/${wLogM2.id}/complete`, { doneDate: `${Y6}-02-05`, note: `${TAG} U 撤销测试` })
    const uUndo = await request('POST', `/maintenance/works/${wLogM2.id}/undo`, undefined, { token: uTokenWrite })
    const wLogM2After = await call('GET', `/maintenance/works/${wLogM2.id}`)
    const uAuto = await request('POST', '/maintenance/schedule/auto', { year: Y6, itemIds: [itemLogs.id] }, { token: uTokenWrite })
    const freshClear = await request('POST', '/maintenance/schedule/cell/clear',
      { year: Y6, itemId: itemLogs.id, month: 1 }, { token: FRESH_TOKEN })
    const cond14 = uUndo.code === 0 && wLogM2After.status === 'PENDING'
      && uAuto.code === 1006 && freshClear.code === 1002
    ok('断言14 有 works.write 无 delete 可 undo；无 schedule.write 调 auto 1006；清格未进管理态 1002', cond14,
      `undo=${uUndo.code} status=${wLogM2After.status} auto=${uAuto.code} clearNoManage=${freshClear.code}`)

    // ======================================================== 断言 15/16：完成率口径 + 维保人回显
    const itemRate = await mkItem('rate', { cycle: 'HALF', system: 'FIRE', mode: 'OUT', startMonth: 1, anchorDay: 1 })
    await scheduleItem(itemRate.id, Y7)
    const jan7 = (await monthWorks(Y7, 1, itemRate)).sort((a, b) => Number(a.seq) - Number(b.seq))
    if (jan7.length !== 3) throw new Error(`断言15 前置：半月项目 1 月应 3 条作业，实际 ${jan7.length}`)
    const [r1w, r2w, r3w] = jan7
    await call('POST', `/maintenance/works/${r1w.id}/complete`, {
      doneDate: `${Y7}-01-02`, inspector: ADMIN_NAME, inspectorId: ADMIN_ID, note: `${TAG} 带维保人完成`
    })
    const dispBefore = await call('GET', `/maintenance/works/month?year=${Y7}&month=1&keyword=${encodeURIComponent(itemRate.name)}`)
    const putCancel15 = await request('PUT', `/maintenance/works/${r2w.id}`, { status: 'CANCEL', note: `${TAG} 取消不进分母` })
    const dispAfter = await call('GET', `/maintenance/works/month?year=${Y7}&month=1&keyword=${encodeURIComponent(itemRate.name)}`)
    const cond15 = dispBefore.total === 3 && dispBefore.done === 1 && dispBefore.pending === 2
      && dispBefore.rateLabel === '33.3%' && (dispBefore.cancel || 0) === 0
      && putCancel15.code === 0
      && dispAfter.total === 2 && dispAfter.done === 1 && dispAfter.pending === 1
      && dispAfter.cancel === 1 && dispAfter.rateLabel === '50.0%'
    ok('断言15 3 条 1 DONE → rateLabel=33.3%；1 CANCEL 不进分母 → total=2 done=1 pending=1 rate=50.0%', cond15,
      `before=${dispBefore.total}/${dispBefore.done}/${dispBefore.pending} ${dispBefore.rateLabel} | after=${dispAfter.total}/${dispAfter.done}/${dispAfter.pending}/${dispAfter.cancel} ${dispAfter.rateLabel}`)

    const g16Done = await call('GET', `/maintenance/works/${r1w.id}`)
    const put16 = await request('PUT', `/maintenance/works/${r3w.id}`, { inspectorId: ADMIN_ID, inspector: ADMIN_NAME })
    const g16Saved = await call('GET', `/maintenance/works/${r3w.id}`)
    const row16 = (dispAfter.rows || []).find((w) => w.id === r1w.id)
    const cond16 = Number(g16Done.inspectorId) === ADMIN_ID && g16Done.inspector === ADMIN_NAME
      && put16.code === 0 && g16Saved.status === 'PENDING'
      && Number(g16Saved.inspectorId) === ADMIN_ID && g16Saved.inspector === ADMIN_NAME
      && !!row16 && Number(row16.inspectorId) === ADMIN_ID
    ok('断言16 作业带 inspectorId 保存/完成均回显，inspector 文本仍存姓名快照', cond16,
      `done=${g16Done.inspectorId}/${g16Done.inspector} saved=${g16Saved.inspectorId}/${g16Saved.inspector} savedStatus=${g16Saved.status} put=${put16.code} row=${row16 && row16.inspectorId} adminId=${ADMIN_ID} adminName=${ADMIN_NAME}`)

    // ======================================================== 断言 17：bundle/json 只收合法 JSON 对象
    const rid17 = await createReport(9)
    const bad17a = await uploadJson(rid17, Buffer.from('{bad'), 'bad.json')
    const bad17b = await uploadJson(rid17, Buffer.from('[1]'), 'arr.json')
    const bad17c = await uploadJson(rid17, Buffer.alloc(0), 'empty.json')
    const good17Text = JSON.stringify({ tag: TAG, data: [1, 2, 3] })
    const good17 = await uploadJson(rid17, Buffer.from(good17Text), 'report.json')
    const files17 = await call('GET', `/maintenance/reports/${rid17}/bundle/files`)
    const hasJson17 = (files17 || []).some((f) => f.fileName === 'report.json')
    const dl17 = await downloadRaw(`/maintenance/reports/${rid17}/bundle/files/report.json`)
    const cond17 = bad17a.code === 1001 && bad17b.code === 1001 && bad17c.code === 1001
      && good17.code === 0 && good17.data === 'report.json' && hasJson17
      && dl17.status === 200 && dl17.buf.toString('utf8') === good17Text
    ok('断言17 POST /bundle/json 传 {bad / [1] / 空字节 均 1001；合法 JSON 对象成功', cond17,
      `bad=${bad17a.code}/${bad17b.code}/${bad17c.code} good=${good17.code} ${good17.data} files=${hasJson17} dl=${dl17.status}/${dl17.buf.length}B`)
  } finally {
    await cleanup()
  }

  const pass = results.filter((r) => r.pass).length
  const fail = results.length - pass
  console.log(`\n== ${pass} PASS / ${fail} FAIL ==`)
  if (fail > 0 || results.length !== 17) process.exitCode = 1
}

main().catch((e) => {
  console.error('脚本异常：', e.message)
  process.exitCode = 1
})
