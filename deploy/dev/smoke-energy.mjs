// 能源管理模块接口回归脚本（S1~S4：月度能耗 / 费用预算 / 分析看板 / 导入导出 / 权限 / 审计）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-energy.mjs
// 可用环境变量覆盖：
//   PM_API          默认 http://127.0.0.1:18183/api —— 脚本会写能耗/预算测试数据，别指向正式库
//   PM_USER / PM_PWD          默认 admin / Admin@123
//   PM_MANAGE_PWD             默认 Manage@123
//
// 自建自清：测试只用 2002~2006（2006 用于 upsert/校验）与 2099（未来年）几个年度，
// 开跑先清空这些年度、结束时再清空并校验归零；临时角色/用户收尾解绑删除。
//
// 注意：全局 default-property-inclusion: non_null，null 字段不会出现在 JSON 里，
// 断言统一用 `== null`（同时覆盖 null 与 undefined）。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const num = (v) => Number(v)
const eq = (a, b) => a != null && b != null && Math.abs(Number(a) - Number(b)) < 1e-6
const short = (o) => {
  try {
    const s = typeof o === 'string' ? o : JSON.stringify(o)
    return s && s.length > 220 ? s.slice(0, 220) + '…' : s
  } catch (e) {
    return String(o)
  }
}
function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

let TOKEN_OVERRIDE = null
async function request(method, path, body, opts = {}) {
  const headers = {}
  if (opts.auth !== false) headers.Authorization = `Bearer ${opts.token || TOKEN}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (opts.raw) return { status: r.status, headers: r.headers, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
const api = (m, p, b) => request(m, p, b)
const raw = (m, p, b) => request(m, p, b, { raw: true })
const apiAs = (m, p, body, token) => request(m, p, body, { token })
async function rawTextAs(path, token) {
  const r = await fetch(BASE + path, { headers: { Authorization: `Bearer ${token}` } })
  return { status: r.status, text: await r.text() }
}
async function textCode(path, token) {
  const t = await rawTextAs(path, token)
  try { return JSON.parse(t.text).code } catch (e) { return 'non-json' }
}
async function loginAs(username, password) {
  const r = await fetch(BASE + '/system/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password })
  })
  const j = await r.json().catch(() => ({}))
  if (j.code !== 0) throw new Error(`临时用户登录失败 ${username}: ${j.code} ${j.message || ''}`)
  return j.data.token
}

// ---------------------------------------------------------------- 最小 xlsx 构造（sharedStrings 单 sheet）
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
function zipStore(entries) {
  const locals = []
  const centrals = []
  let offset = 0
  for (const [name, content] of entries) {
    const nameBuf = Buffer.from(name, 'utf8')
    const data = Buffer.isBuffer(content) ? content : Buffer.from(content, 'utf8')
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
function escXml(s) {
  return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;').replace(/'/g, '&apos;')
}
function colName(i) {
  let s = ''
  let n = i
  while (n >= 0) {
    s = String.fromCharCode(65 + (n % 26)) + s
    n = Math.floor(n / 26) - 1
  }
  return s
}
function buildXlsx(rows) {
  const strings = []
  const strIdx = new Map()
  const intern = (v) => {
    const s = String(v)
    if (!strIdx.has(s)) { strIdx.set(s, strings.length); strings.push(s) }
    return strIdx.get(s)
  }
  const sheetRows = rows.map((row, r) => {
    const cells = row.map((v, c) => {
      if (v === null || v === undefined || v === '') return ''
      const ref = `${colName(c)}${r + 1}`
      if (typeof v === 'number') return `<c r="${ref}"><v>${v}</v></c>`
      return `<c r="${ref}" t="s"><v>${intern(v)}</v></c>`
    }).join('')
    return `<row r="${r + 1}">${cells}</row>`
  }).join('')
  const sheetXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${sheetRows}</sheetData></worksheet>`
  const sharedXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.length}" uniqueCount="${strings.length}">`
    + strings.map((s) => `<si><t>${escXml(s)}</t></si>`).join('') + `</sst>`
  const wbXml = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">`
    + `<sheets><sheet name="月度能耗" sheetId="1" r:id="rId1"/></sheets></workbook>`
  const wbRels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">`
    + `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>`
    + `<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>`
    + `</Relationships>`
  const rels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">`
    + `<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>`
    + `</Relationships>`
  const ct = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>`
    + `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">`
    + `<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>`
    + `<Default Extension="xml" ContentType="application/xml"/>`
    + `<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>`
    + `<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`
    + `<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>`
    + `</Types>`
  return zipStore([
    ['[Content_Types].xml', ct],
    ['_rels/.rels', rels],
    ['xl/workbook.xml', wbXml],
    ['xl/_rels/workbook.xml.rels', wbRels],
    ['xl/sharedStrings.xml', sharedXml],
    ['xl/worksheets/sheet1.xml', sheetXml]
  ])
}
async function importXlsx(buf, overwrite) {
  const fd = new FormData()
  fd.append('file', new Blob([buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'energy.xlsx')
  return api('POST', `/energy/records/import?overwrite=${overwrite ? 'true' : 'false'}`, fd)
}
async function importXlsxAs(token, buf, overwrite) {
  const fd = new FormData()
  fd.append('file', new Blob([buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'energy.xlsx')
  return apiAs('POST', `/energy/records/import?overwrite=${overwrite ? 'true' : 'false'}`, fd, token)
}

// ---------------------------------------------------------------- 测试常量 / 夹具
const STAMP = String(Date.now()).slice(-6)
const TAG = `SMK${STAMP}`
const PREV = 2002
const YEAR = 2003
const ZERO = 2004 // 有能耗无预算的年度
const IMP = 2005 // 导入年度
const UPER = 2006 // upsert / 校验年度
const FUTURE = 2099
const TEST_YEARS = [PREV, YEAR, ZERO, IMP, UPER, FUTURE]
const TYPE_BUDGET = { WATER: 1000, ELECTRIC: 7000, GAS: 1500, FUEL: 1500 }
const MONTH_BUDGET = 11000
const ANNUAL_BUDGET = 132000

const createdRoles = []
const createdUsers = []
async function createTempRole(code, name, perms, dataScope) {
  const r = await api('POST', '/system/roles', { code, name, remark: TAG })
  if (r.code !== 0) throw new Error(`创建临时角色失败 ${code}: ${r.code} ${r.message || ''}`)
  const id = num(r.data)
  createdRoles.push(id)
  const p = await api('PUT', `/system/roles/${id}/perms`, { perms, dataScope })
  if (p.code !== 0) throw new Error(`临时角色授权失败 ${code}: ${p.code} ${p.message || ''}`)
  return id
}
async function createTempUser(username, realName, roleIds) {
  const r = await api('POST', '/system/users', { username, realName, post: '验收', password: 'Test@123', status: 1, roleIds })
  if (r.code !== 0) throw new Error(`创建临时用户失败 ${username}: ${r.code} ${r.message || ''}`)
  const id = num(r.data)
  createdUsers.push({ id, username, realName })
  return { id, token: await loginAs(username, 'Test@123') }
}

const IT = (d, t) => (d?.items || []).find((i) => i.energyType === t)
const MONTH = (d, m) => (d?.months || []).find((x) => x.month === m)
const TYPE = (d, t) => (d?.types || []).find((x) => x.energyType === t)
function mkItems(list) {
  return list.map((x) => {
    const it = { energyType: x.t }
    if (x.q !== undefined) it.consumption = x.q
    if (x.p !== undefined) it.unitPrice = x.p
    if (x.remark !== undefined) it.remark = x.remark
    return it
  })
}
const saveMonth = (year, month, list) => api('POST', '/energy/records/month', { year, month, items: mkItems(list) })
const allBudgetItems = (base) => {
  const items = []
  for (const [t, amt] of Object.entries(base)) {
    for (let m = 1; m <= 12; m++) items.push({ energyType: t, month: m, amount: amt })
  }
  return items
}
async function resetYear(year) {
  const issues = []
  try {
    const rec = await api('GET', `/energy/records?year=${year}`)
    if (rec.code === 0 && Array.isArray(rec.data?.months)) {
      for (const m of rec.data.months) {
        if (m.saved) {
          const r = await api('DELETE', `/energy/records/month?year=${year}&month=${m.month}`)
          if (r.code !== 0 && r.code !== 1008) issues.push(`records ${year}-${m.month}:${r.code}`)
        }
      }
    }
    const b = await api('DELETE', `/energy/budgets?year=${year}`)
    if (b.code !== 0 && b.code !== 1008) issues.push(`budgets ${year}:${b.code}`)
  } catch (e) {
    issues.push(`${year}:${e.message}`)
  }
  return issues
}
async function cleanupAll() {
  const issues = []
  if (!TOKEN) return { ok: false, issues: ['未登录，无法清理'] }
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }).catch(() => {})
  for (const y of TEST_YEARS) issues.push(...(await resetYear(y)))
  for (const u of createdUsers) {
    try {
      const r = await api('PUT', `/system/users/${u.id}`, {
        username: u.username, realName: u.realName, post: '验收', status: 0, roleIds: []
      })
      if (r.code !== 0) issues.push(`user#${u.id}:${r.code}`)
    } catch (e) { issues.push('user:' + e.message) }
  }
  for (const rid of createdRoles) {
    try {
      const r = await api('DELETE', `/system/roles/${rid}`)
      if (r.code !== 0) issues.push(`role#${rid}:${r.code}`)
    } catch (e) { issues.push('role:' + e.message) }
  }
  return { ok: issues.length === 0, issues }
}

try {
  // ================================================================ 0. 登录 / 元数据 / 预清理
  const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
  TOKEN = login?.data?.token
  ok('登录获取 token', !!TOKEN, `code=${login?.code}`)
  const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('管理密码验证', mv.code === 0)
  const preIssues = []
  for (const y of TEST_YEARS) preIssues.push(...(await resetYear(y)))
  ok('预清理测试年度（2002~2006 / 2099）无残留', preIssues.length === 0, preIssues.join(' | '))

  const meta = (await api('GET', '/energy/meta')).data || {}
  const mTypes = meta.types || []
  ok('meta 返回四类能源（顺序 水/电/燃气/燃油）与单位',
    mTypes.length === 4
    && JSON.stringify(mTypes.map((t) => t.value)) === JSON.stringify(['WATER', 'ELECTRIC', 'GAS', 'FUEL'])
    && JSON.stringify(mTypes.map((t) => t.label)) === JSON.stringify(['水', '电', '燃气', '燃油'])
    && JSON.stringify(mTypes.map((t) => t.unit)) === JSON.stringify(['m³', 'kWh', 'm³', 'L']),
    short(mTypes))
  const now = new Date()
  ok('meta 年份范围 2000~2100 且当前年月正确',
    meta.minYear === 2000 && meta.maxYear === 2100
    && meta.currentYear === now.getFullYear() && meta.currentMonth === now.getMonth() + 1,
    `${meta.minYear}-${meta.maxYear} now=${meta.currentYear}-${meta.currentMonth}`)
  ok('meta 预算填充方式两种 + 导入说明',
    (meta.modes || []).length === 2 && meta.importAccept === '.xlsx,.xls'
    && typeof meta.importHint === 'string' && meta.importHint.includes('用量'))

  // ================================================================ 1. 月度能耗：录入 / 计算 / 回显
  const r2002_01 = await saveMonth(PREV, 1, [
    { t: 'WATER', q: 125, p: 3.0 }, { t: 'ELECTRIC', q: 8000, p: 0.6 },
    { t: 'GAS', q: 500, p: 2.5 }, { t: 'FUEL', q: 200, p: 7.0 }
  ])
  ok('保存 2002-01 四类：费用按 用量×单价 后端计算（375/4800/1250/1400）',
    r2002_01.code === 0
    && [IT(r2002_01.data, 'WATER'), IT(r2002_01.data, 'ELECTRIC'), IT(r2002_01.data, 'GAS'), IT(r2002_01.data, 'FUEL')]
      .every((x) => x.saved === true)
    && eq(IT(r2002_01.data, 'WATER').amount, 375) && eq(IT(r2002_01.data, 'ELECTRIC').amount, 4800)
    && eq(IT(r2002_01.data, 'GAS').amount, 1250) && eq(IT(r2002_01.data, 'FUEL').amount, 1400),
    short(IT(r2002_01.data, 'WATER')))
  const r2002_02 = await saveMonth(PREV, 2, [{ t: 'WATER', q: 110, p: 3.2 }])
  ok('保存 2002-02 仅水 110×3.2=352',
    r2002_02.code === 0 && IT(r2002_02.data, 'WATER').saved === true
    && eq(IT(r2002_02.data, 'WATER').amount, 352)
    && IT(r2002_02.data, 'ELECTRIC').saved === false && IT(r2002_02.data, 'ELECTRIC').amount == null)
  const r2002_12 = await saveMonth(PREV, 12, [{ t: 'WATER', q: 100, p: 3.0 }, { t: 'ELECTRIC', q: 8000, p: 0.6 }])
  ok('保存 2002-12 水 300 / 电 4800（燃气燃油未录）',
    r2002_12.code === 0 && eq(IT(r2002_12.data, 'WATER').amount, 300)
    && eq(IT(r2002_12.data, 'ELECTRIC').amount, 4800)
    && IT(r2002_12.data, 'GAS').saved === false && IT(r2002_12.data, 'FUEL').saved === false)

  const r2003_01 = await saveMonth(YEAR, 1, [
    { t: 'WATER', q: 130, p: 3.3, remark: '年初抄表' }, { t: 'ELECTRIC', q: 8600, p: 0.65 },
    { t: 'GAS', q: 520, p: 2.6 }, { t: 'FUEL', q: 250, p: 7.25 }
  ])
  ok('保存 2003-01 四类：429/5590/1352/1812.5',
    r2003_01.code === 0 && eq(IT(r2003_01.data, 'WATER').amount, 429)
    && eq(IT(r2003_01.data, 'ELECTRIC').amount, 5590)
    && eq(IT(r2003_01.data, 'GAS').amount, 1352)
    && eq(IT(r2003_01.data, 'FUEL').amount, 1812.5))
  const r2003_02 = await saveMonth(YEAR, 2, [{ t: 'WATER', q: 110.5, p: 3.4 }])
  ok('保存 2003-02 仅水 110.5×3.4=375.7',
    r2003_02.code === 0 && eq(IT(r2003_02.data, 'WATER').amount, 375.7))
  const r2003_03 = await saveMonth(YEAR, 3, [{ t: 'WATER', q: 100, p: 3.5 }, { t: 'ELECTRIC', q: 7800, p: 0.68 }])
  ok('保存 2003-03 水 350 / 电 5304',
    r2003_03.code === 0 && eq(IT(r2003_03.data, 'WATER').amount, 350)
    && eq(IT(r2003_03.data, 'ELECTRIC').amount, 5304))
  const r2003_12 = await saveMonth(YEAR, 12, [{ t: 'WATER', q: 150, p: 3.6 }, { t: 'ELECTRIC', q: 9000, p: 0.7 }])
  ok('保存 2003-12 水 540 / 电 6300',
    r2003_12.code === 0 && eq(IT(r2003_12.data, 'WATER').amount, 540)
    && eq(IT(r2003_12.data, 'ELECTRIC').amount, 6300))
  const r2004_05 = await saveMonth(ZERO, 5, [{ t: 'WATER', q: 10, p: 2.0 }])
  ok('保存 2004-05 水 10×2=20（该年无预算）',
    r2004_05.code === 0 && eq(IT(r2004_05.data, 'WATER').amount, 20))

  // 月详情回显 + 上月单价带出
  const d2003_02 = (await api('GET', `/energy/records/month?year=${YEAR}&month=2`)).data
  ok('月详情固定 4 类顺序且水为已录、电燃气燃油未录',
    d2003_02?.items?.length === 4
    && JSON.stringify(d2003_02.items.map((i) => i.energyType)) === JSON.stringify(['WATER', 'ELECTRIC', 'GAS', 'FUEL'])
    && IT(d2003_02, 'WATER').saved === true && eq(IT(d2003_02, 'WATER').amount, 375.7)
    && IT(d2003_02, 'WATER').remark == null
    && IT(d2003_02, 'ELECTRIC').saved === false)
  ok('月详情带出上月单价（2003-02 电 0.65 / 气 2.6 / 油 7.25，均来自 2003-01）',
    eq(IT(d2003_02, 'ELECTRIC').prevUnitPrice, 0.65) && IT(d2003_02, 'ELECTRIC').prevYearMonth === '2003-01'
    && eq(IT(d2003_02, 'GAS').prevUnitPrice, 2.6) && IT(d2003_02, 'GAS').prevYearMonth === '2003-01'
    && eq(IT(d2003_02, 'FUEL').prevUnitPrice, 7.25) && IT(d2003_02, 'FUEL').prevYearMonth === '2003-01'
    && eq(IT(d2003_02, 'WATER').prevUnitPrice, 3.3))
  const d2004_01 = (await api('GET', `/energy/records/month?year=${ZERO}&month=1`)).data
  ok('1 月月详情带出上年 12 月单价（2004-01 水 3.6 / 电 0.7，来自 2003-12；气油无上年数据为空）',
    d2004_01?.year === ZERO && d2004_01?.month === 1
    && eq(IT(d2004_01, 'WATER').prevUnitPrice, 3.6) && IT(d2004_01, 'WATER').prevYearMonth === '2003-12'
    && eq(IT(d2004_01, 'ELECTRIC').prevUnitPrice, 0.7) && IT(d2004_01, 'ELECTRIC').prevYearMonth === '2003-12'
    && IT(d2004_01, 'GAS').prevUnitPrice == null && IT(d2004_01, 'GAS').prevYearMonth == null)

  const y2003 = (await api('GET', `/energy/records?year=${YEAR}`)).data
  ok('年度列表：12 个月、年合计 22053.2、1/2/3/12 月合计正确',
    y2003?.year === YEAR && y2003?.months?.length === 12 && eq(y2003.totalAmount, 22053.2)
    && eq(MONTH(y2003, 1).totalAmount, 9183.5) && eq(MONTH(y2003, 2).totalAmount, 375.7)
    && eq(MONTH(y2003, 3).totalAmount, 5654) && eq(MONTH(y2003, 12).totalAmount, 6840))
  ok('年度列表：1 月 4 类均已录、2 月仅水已录且未录项不输出金额',
    MONTH(y2003, 1).saved === true && MONTH(y2003, 1).items.every((i) => i.saved === true)
    && MONTH(y2003, 2).saved === true && IT(MONTH(y2003, 2), 'WATER').saved === true
    && IT(MONTH(y2003, 2), 'WATER').unitPrice != null
    && IT(MONTH(y2003, 2), 'ELECTRIC').saved === false && IT(MONTH(y2003, 2), 'ELECTRIC').amount == null
    && IT(MONTH(y2003, 1), 'WATER').remark === '年初抄表')
  ok('年度列表：未录月份 saved=false、totalAmount=0',
    MONTH(y2003, 4).saved === false && eq(MONTH(y2003, 4).totalAmount, 0)
    && MONTH(y2003, 4).items.every((i) => i.saved === false))
  ok('年度列表 2005（未导入前）为空：totalAmount=0 且无已录月份',
    await (async () => {
      const d = (await api('GET', `/energy/records?year=${IMP}`)).data
      return d?.totalAmount === 0 && d.months.every((m) => m.saved === false)
    })())
  ok('未传 year 默认当前年',
    await (async () => {
      const r = await api('GET', '/energy/records')
      return r.code === 0 && r.data.year === now.getFullYear()
    })())

  // ================================================================ 2. upsert / 清除类型 / 舍入
  const u1 = await saveMonth(UPER, 1, [{ t: 'WATER', q: 10, p: 2 }])
  const u2 = await saveMonth(UPER, 1, [{ t: 'WATER', q: 12, p: 2.5 }])
  const uYear = (await api('GET', `/energy/records?year=${UPER}`)).data
  ok('同月同类型再次保存为 upsert（金额 20→30、不产生重复行）',
    u1.code === 0 && u2.code === 0 && eq(IT(u1.data, 'WATER').amount, 20)
    && eq(IT(u2.data, 'WATER').amount, 30)
    && uYear.months[0].items.filter((i) => i.saved).length === 1
    && eq(uYear.months[0].totalAmount, 30))

  const c1 = await saveMonth(UPER, 10, [{ t: 'WATER', q: 10, p: 2 }, { t: 'ELECTRIC', q: 100, p: 1 }])
  const c2 = await saveMonth(UPER, 10, [{ t: 'WATER', q: null, p: null }, { t: 'ELECTRIC', q: 120, p: 1 }])
  ok('同请求中用量与单价都清空 = 清除该类型记录，其余类型正常保存',
    c1.code === 0 && c2.code === 0
    && IT(c2.data, 'WATER').saved === false && IT(c2.data, 'WATER').amount == null
    && IT(c2.data, 'ELECTRIC').saved === true && eq(IT(c2.data, 'ELECTRIC').amount, 120))

  const q1 = await saveMonth(UPER, 11, [{ t: 'WATER', q: 1.23456, p: 1.23456 }])
  ok('用量保留 3 位、单价保留 4 位、费用 = ROUND(1.235×1.2346, 2)=1.52',
    q1.code === 0 && eq(IT(q1.data, 'WATER').consumption, 1.235)
    && eq(IT(q1.data, 'WATER').unitPrice, 1.2346) && eq(IT(q1.data, 'WATER').amount, 1.52))

  // 校验：全部 1001
  const bad = async (body) => {
    const r = await api('POST', '/energy/records/month', body)
    return r.code === 1001
  }
  ok('校验：只填用量不填单价 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: 10 }] }))
  ok('校验：只填单价不填用量 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', unitPrice: 2 }] }))
  ok('校验：只填备注不填数值 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', remark: 'x' }] }))
  ok('校验：负数用量 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: -1, unitPrice: 1 }] }))
  ok('校验：负数单价 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: 1, unitPrice: -1 }] }))
  ok('校验：非法能源类型 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'STEAM', consumption: 1, unitPrice: 1 }] }))
  ok('校验：同请求重复类型（水 与 WATER）→ 1001',
    await bad({ year: UPER, month: 9, items: [{ energyType: '水', consumption: 1, unitPrice: 1 }, { energyType: 'WATER', consumption: 2, unitPrice: 1 }] }))
  ok('校验：items 为空 → 1001', await bad({ year: UPER, month: 9, items: [] }))
  ok('校验：全部类型都清空（无实际保存）→ 1001',
    await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: null, unitPrice: null }] }))
  ok('校验：月份 13 → 1001', await bad({ year: UPER, month: 13, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1 }] }))
  ok('校验：年份 1999 → 1001', await bad({ year: 1999, month: 9, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1 }] }))
  ok('校验：用量超上限 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: 1000000000001, unitPrice: 1 }] }))
  ok('校验：单价超上限 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1000001 }] }))
  ok('校验：备注超 500 字 → 1001', await bad({ year: UPER, month: 9, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1, remark: 'x'.repeat(501) }] }))
  const badYearRecords = await api('GET', `/energy/records?year=1999`)
  const badMonthDetail = await api('GET', `/energy/records/month?year=${YEAR}&month=13`)
  ok('校验：查询年份 1999 / 月份 13 → 1001', badYearRecords.code === 1001 && badMonthDetail.code === 1001)

  // 清空当月（管理密码已验）
  const clr1 = await api('DELETE', `/energy/records/month?year=${UPER}&month=1`)
  const clrAgain = await api('DELETE', `/energy/records/month?year=${UPER}&month=1`)
  const uYearAfter = (await api('GET', `/energy/records?year=${UPER}`)).data
  ok('清空 2006-01：成功且该月归零；再次清空 1008',
    clr1.code === 0 && clrAgain.code === 1008
    && MONTH(uYearAfter, 1).saved === false && eq(MONTH(uYearAfter, 1).totalAmount, 0))
  ok('清空 2006-01 后其余月份保留：2006 年合计 121.52',
    eq(uYearAfter.totalAmount, 121.52) && eq(MONTH(uYearAfter, 10).totalAmount, 120)
    && eq(MONTH(uYearAfter, 11).totalAmount, 1.52))

  // ================================================================ 3. 预算
  const b2002 = await api('PUT', '/energy/budgets', { year: PREV, items: allBudgetItems(TYPE_BUDGET) })
  ok('保存 2002 全年 48 格预算：年合计 132000、1 月合计 11000、水年合计 12000',
    b2002.code === 0 && eq(b2002.data?.grandTotal, ANNUAL_BUDGET)
    && eq(b2002.data?.monthTotals?.[0], MONTH_BUDGET)
    && eq(TYPE(b2002.data, 'WATER')?.total, 12000)
    && eq(TYPE(b2002.data, 'WATER')?.months?.[0], 1000))
  const b2003 = await api('PUT', '/energy/budgets', { year: YEAR, items: allBudgetItems(TYPE_BUDGET) })
  ok('保存 2003 全年预算并返回矩阵（4 类 × 12 月）',
    b2003.code === 0 && b2003.data?.types?.length === 4 && b2003.data?.types?.every((t) => t.months.length === 12)
    && JSON.stringify(b2003.data.types.map((t) => t.energyType)) === JSON.stringify(['WATER', 'ELECTRIC', 'GAS', 'FUEL'])
    && eq(b2003.data.grandTotal, ANNUAL_BUDGET))
  ok('预算矩阵界面字段：label/unit 正确',
    TYPE(b2003.data, 'WATER').label === '水' && TYPE(b2003.data, 'WATER').unit === 'm³'
    && TYPE(b2003.data, 'ELECTRIC').label === '电' && TYPE(b2003.data, 'ELECTRIC').unit === 'kWh'
    && TYPE(b2003.data, 'GAS').label === '燃气' && TYPE(b2003.data, 'FUEL').label === '燃油' && TYPE(b2003.data, 'FUEL').unit === 'L')

  // 0 = 未编 → 清除该格
  const bZero = await api('PUT', '/energy/budgets', { year: YEAR, items: [{ energyType: 'WATER', month: 1, amount: 0 }] })
  ok('预算填 0 视为未编：清掉该格，年合计 131000、1 月合计 10000',
    bZero.code === 0 && TYPE(bZero.data, 'WATER').months[0] === 0
    && eq(bZero.data.grandTotal, 131000) && eq(bZero.data.monthTotals[0], 10000))
  const bBack = await api('PUT', '/energy/budgets', { year: YEAR, items: [{ energyType: 'WATER', month: 1, amount: 1000 }] })
  ok('预算回补 2003-01 水 1000 后恢复 132000', bBack.code === 0 && eq(bBack.data.grandTotal, ANNUAL_BUDGET))

  const badBudget = async (body) => (await api('PUT', '/energy/budgets', body)).code === 1001
  ok('预算校验：金额为 null → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'WATER', month: 2, amount: null }] }))
  ok('预算校验：金额为负 → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'WATER', month: 2, amount: -1 }] }))
  ok('预算校验：非法类型 → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'STEAM', month: 2, amount: 1 }] }))
  ok('预算校验：月份 0 → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'WATER', month: 0, amount: 1 }] }))
  ok('预算校验：重复的类型+月份 → 1001', await badBudget({
    year: YEAR, items: [{ energyType: 'WATER', month: 2, amount: 1 }, { energyType: '水', month: 2, amount: 2 }]
  }))
  ok('预算校验：年份 1999 → 1001', await badBudget({ year: 1999, items: [{ energyType: 'WATER', month: 2, amount: 1 }] }))
  ok('预算校验：items 空 → 1001', await badBudget({ year: YEAR, items: [] }))
  ok('预算校验：金额超上限 → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'WATER', month: 2, amount: 1000000000001 }] }))
  ok('预算校验：备注超 500 字 → 1001', await badBudget({ year: YEAR, items: [{ energyType: 'WATER', month: 2, amount: 1, remark: 'x'.repeat(501) }] }))

  // 填充：按年总额均摊（不落库）
  const fillSpread = await api('POST', '/energy/budgets/fill', {
    year: YEAR, mode: 'spreadAnnual', items: [{ energyType: 'FUEL', annualAmount: 10000 }]
  })
  const spCells = fillSpread.data?.items || []
  const spFuel = spCells.filter((c) => c.energyType === 'FUEL').sort((a, b) => a.month - b.month)
  ok('均摊 10000：12 格，1~11 月 833.33、12 月补余数 833.37，合计 10000',
    fillSpread.code === 0 && spCells.length === 12 && spFuel.length === 12
    && spFuel.slice(0, 11).every((c) => eq(c.amount, 833.33)) && eq(spFuel[11].amount, 833.37)
    && eq(spFuel.reduce((s, c) => s + num(c.amount), 0), 10000))
  const fillSpread2 = await api('POST', '/energy/budgets/fill', {
    year: YEAR, mode: 'spreadAnnual',
    items: [{ energyType: 'WATER', annualAmount: 1000 }, { energyType: 'ELECTRIC', annualAmount: 600 }]
  })
  const spW = (fillSpread2.data?.items || []).filter((c) => c.energyType === 'WATER').sort((a, b) => a.month - b.month)
  const spE = (fillSpread2.data?.items || []).filter((c) => c.energyType === 'ELECTRIC').sort((a, b) => a.month - b.month)
  ok('均摊多类型：水 1000 → 83.33×11 + 83.37；电 600 → 50×12（整除无余数）',
    fillSpread2.code === 0 && fillSpread2.data.items.length === 24
    && eq(spW[0].amount, 83.33) && eq(spW[11].amount, 83.37)
    && spE.every((c) => eq(c.amount, 50)))
  ok('均摊只返回预填矩阵、不改动已存预算（2003 年合计仍 132000）',
    eq((await api('GET', `/energy/budgets?year=${YEAR}`)).data?.grandTotal, ANNUAL_BUDGET))
  const badFill = async (body) => (await api('POST', '/energy/budgets/fill', body)).code === 1001
  ok('均摊校验：年度总额为负 → 1001',
    await badFill({ year: YEAR, mode: 'spreadAnnual', items: [{ energyType: 'WATER', annualAmount: -1 }] }))
  ok('均摊校验：类型重复 → 1001', await badFill({
    year: YEAR, mode: 'spreadAnnual', items: [{ energyType: 'WATER', annualAmount: 1 }, { energyType: '水', annualAmount: 2 }]
  }))
  ok('均摊校验：年总额为空 → 1001', await badFill({ year: YEAR, mode: 'spreadAnnual', items: [{ energyType: 'WATER' }] }))
  ok('均摊校验：items 空 → 1001', await badFill({ year: YEAR, mode: 'spreadAnnual', items: [] }))
  ok('填充校验：不支持的 mode → 1001', await badFill({ year: YEAR, mode: 'magic' }))

  // 填充：复制上年
  const fillCopy = await api('POST', '/energy/budgets/fill', { year: YEAR, mode: 'copyLastYear' })
  const cpCells = fillCopy.data?.items || []
  const cpW = cpCells.find((c) => c.energyType === 'WATER' && c.month === 1)
  const cpE12 = cpCells.find((c) => c.energyType === 'ELECTRIC' && c.month === 12)
  ok('复制上年 2002 → 2003：48 格、水 1 月 1000、电 12 月 7000、合计 132000',
    fillCopy.code === 0 && fillCopy.data.mode === 'copyLastYear' && cpCells.length === 48
    && eq(cpW?.amount, 1000) && eq(cpE12?.amount, 7000)
    && eq(cpCells.reduce((s, c) => s + num(c.amount), 0), ANNUAL_BUDGET))
  const copyNone = await api('POST', '/energy/budgets/fill', { year: FUTURE, mode: 'copyLastYear' })
  ok('复制上年：上一年无预算 → 1001 且提示年份',
    copyNone.code === 1001 && String(copyNone.message || '').includes(String(FUTURE - 1)),
    short(copyNone.message))

  // 清空本年
  const zPut = await api('PUT', '/energy/budgets', { year: ZERO, items: [{ energyType: 'WATER', month: 6, amount: 500 }] })
  const zClr = await api('DELETE', `/energy/budgets?year=${ZERO}`)
  const zMat = await api('GET', `/energy/budgets?year=${ZERO}`)
  const zClrAgain = await api('DELETE', `/energy/budgets?year=${ZERO}`)
  ok('清空 2004 年预算：先有 500 → 清空后为 0 → 再清空 1008',
    zPut.code === 0 && eq(zPut.data.grandTotal, 500) && zClr.code === 0
    && eq(zMat.data.grandTotal, 0) && zMat.data.types.every((t) => t.total === 0) && zClrAgain.code === 1008)

  // ================================================================ 4. 分析看板
  const a1 = (await api('GET', `/energy/analysis?year=${YEAR}&month=1`)).data
  ok('分析 KPI（2003-01 全部能源）：ytdMonths=12、ytdAmount=22053.2、ytdBudget/annualBudget=132000',
    a1?.year === YEAR && a1?.month === 1 && a1?.ytdMonths === 12
    && eq(a1.ytdAmount, 22053.2) && eq(a1.ytdBudget, ANNUAL_BUDGET) && eq(a1.annualBudget, ANNUAL_BUDGET)
    && a1.energyType == null)
  ok('分析 KPI：ytdRate=16.7%、annualCompletionRate=16.7%、ytdAmountYoy=66.1%',
    eq(a1.ytdRate, 16.7) && eq(a1.annualCompletionRate, 16.7) && eq(a1.ytdAmountYoy, 66.1),
    `${a1?.ytdRate}/${a1?.annualCompletionRate}/${a1?.ytdAmountYoy}`)
  ok('分析选中月：actual=9183.5、budget=11000、rate=83.5%、环比 80.1%、同比 17.4%、较上月 +37.1pp',
    eq(a1.monthActualAmount, 9183.5) && eq(a1.monthBudgetAmount, 11000) && eq(a1.monthRate, 83.5)
    && eq(a1.monthAmountMom, 80.1) && eq(a1.monthAmountYoy, 17.4) && eq(a1.monthRateDeltaPp, 37.1),
    `${a1?.monthRate}/${a1?.monthAmountMom}/${a1?.monthAmountYoy}/${a1?.monthRateDeltaPp}`)
  ok('分析 selected（全部能源）：有数据、金额/预算/达成率/环比同比正确、用量不可合计为空',
    a1.selected?.saved === true && eq(a1.selected?.amount, 9183.5) && eq(a1.selected?.budget, 11000)
    && eq(a1.selected?.rate, 83.5) && eq(a1.selected?.amountMom, 80.1) && eq(a1.selected?.amountYoy, 17.4)
    && a1.selected?.consumption == null)
  const m1p = MONTH(a1, 1)
  ok('月度序列 1 月：实际/预算/达成率/环比/同比正确',
    a1.months?.length === 12 && m1p?.saved === true && eq(m1p.actualAmount, 9183.5)
    && eq(m1p.budgetAmount, 11000) && eq(m1p.rate, 83.5)
    && eq(m1p.amountMom, 80.1) && eq(m1p.amountYoy, 17.4))
  const w1 = m1p?.types?.WATER
  ok('1 月水明细：130×3.3=429、预算 1000、达成率 42.9%、用量环比 +30%、同比 +4%、费用环比 +43%、同比 +14.4%',
    w1?.saved === true && eq(w1.consumption, 130) && eq(w1.unitPrice, 3.3) && eq(w1.amount, 429)
    && eq(w1.budget, 1000) && eq(w1.rate, 42.9) && eq(w1.consumptionMom, 30)
    && eq(w1.consumptionYoy, 4) && eq(w1.amountMom, 43) && eq(w1.amountYoy, 14.4))
  const m2p = MONTH(a1, 2)
  ok('月度序列 2 月：实际 375.7、达成率 3.4%、费用环比 -95.9%、同比 +6.7%；电未录仅回预算 7000',
    m2p?.saved === true && eq(m2p.actualAmount, 375.7) && eq(m2p.budgetAmount, 11000)
    && eq(m2p.rate, 3.4) && eq(m2p.amountMom, -95.9) && eq(m2p.amountYoy, 6.7)
    && m2p.types?.ELECTRIC?.saved === false && eq(m2p.types?.ELECTRIC?.budget, 7000)
    && m2p.types?.ELECTRIC?.consumption == null && m2p.types?.ELECTRIC?.rate == null)
  const m3p = MONTH(a1, 3)
  const m4p = MONTH(a1, 4)
  const m12p = MONTH(a1, 12)
  ok('月度序列 3 月：实际 5654、达成率 51.4%、环比 1404.9%、同比基期无数据为 null',
    m3p?.saved === true && eq(m3p.actualAmount, 5654) && eq(m3p.rate, 51.4)
    && eq(m3p.amountMom, 1404.9) && m3p.amountYoy == null)
  ok('月度序列 4 月（未录）：saved=false、actualAmount 为空、仅预算 11000、rate/环比为空',
    m4p?.saved === false && m4p.actualAmount == null && eq(m4p.budgetAmount, 11000)
    && m4p.rate == null && m4p.amountMom == null && m4p.amountYoy == null)
  ok('月度序列 12 月：实际 6840、达成率 62.2%、环比（11 月未录）为 null、同比 +34.1%',
    m12p?.saved === true && eq(m12p.actualAmount, 6840) && eq(m12p.rate, 62.2)
    && m12p.amountMom == null && eq(m12p.amountYoy, 34.1))

  const a2 = (await api('GET', `/energy/analysis?year=${YEAR}&month=2`)).data
  ok('2003-02：达成率 3.4%、费用环比 -95.9%、同比 +6.7%、较上月 -80.1pp',
    eq(a2.monthActualAmount, 375.7) && eq(a2.monthRate, 3.4) && eq(a2.monthAmountMom, -95.9)
    && eq(a2.monthAmountYoy, 6.7) && eq(a2.monthRateDeltaPp, -80.1),
    `${a2?.monthRate}/${a2?.monthAmountMom}/${a2?.monthAmountYoy}/${a2?.monthRateDeltaPp}`)
  const a2w = (await api('GET', `/energy/analysis?year=${YEAR}&month=2&energyType=WATER`)).data
  ok('2003-02 水 selected：110.5×3.4=375.7、水达成率 37.6%、用量环比 -15%、同比 +0.5%、费用环比 -12.4%、同比 +6.7%',
    a2w.selected?.saved === true && eq(a2w.selected?.consumption, 110.5) && eq(a2w.selected?.unitPrice, 3.4)
    && eq(a2w.selected?.amount, 375.7) && eq(a2w.selected?.budget, 1000) && eq(a2w.selected?.rate, 37.6)
    && eq(a2w.selected?.consumptionMom, -15) && eq(a2w.selected?.consumptionYoy, 0.5)
    && eq(a2w.selected?.amountMom, -12.4) && eq(a2w.selected?.amountYoy, 6.7),
    short(a2w?.selected))
  ok('指定 energyType=WATER：selected 取该月该类型指标；KPI 仍为全部能源口径',
    a2w.energyType === 'WATER' && eq(a2w.selected?.rate, 37.6) && eq(a2w.selected?.consumption, 110.5)
    && eq(a2w.ytdAmount, 22053.2) && a2w.types?.length === 4)
  const a1e = (await api('GET', `/energy/analysis?year=${YEAR}&month=1&energyType=ELECTRIC`)).data
  ok('指定 energyType=ELECTRIC（1 月）：8600×0.65=5590、达成率 79.9%、用量环比/同比均 +7.5%、费用环比/同比 +16.5%',
    a1e.selected?.saved === true && eq(a1e.selected?.consumption, 8600) && eq(a1e.selected?.unitPrice, 0.65)
    && eq(a1e.selected?.amount, 5590) && eq(a1e.selected?.budget, 7000) && eq(a1e.selected?.rate, 79.9)
    && eq(a1e.selected?.consumptionMom, 7.5) && eq(a1e.selected?.consumptionYoy, 7.5)
    && eq(a1e.selected?.amountMom, 16.5) && eq(a1e.selected?.amountYoy, 16.5))
  // 跨年环比 1 月对上年 12 月：可再验证一个类型（气 2003-01 无 2002-12 基期 → 环比 null，预算 1500）
  const a1g = (await api('GET', `/energy/analysis?year=${YEAR}&month=1&energyType=GAS`)).data
  ok('1 月对上年 12 月：气上年 12 月未录 → selected 环比为 null（而非 0）',
    a1g.selected?.saved === true && a1g.selected?.consumptionMom == null && a1g.selected?.amountMom == null
    && eq(a1g.selected?.consumptionYoy, 4) && eq(a1g.selected?.amountYoy, 8.2))

  const sW = TYPE(a1, 'WATER')
  ok('水年度汇总：用量 490.5、费用 1694.7、预算 12000、均价 3.455、YTD 达成率 14.1%、用量同比 +46.4%、费用同比 +65.0%',
    sW?.label === '水' && sW?.unit === 'm³' && eq(sW.ytdConsumption, 490.5) && eq(sW.ytdAmount, 1694.7)
    && eq(sW.ytdBudget, 12000) && eq(sW.annualBudget, 12000) && eq(sW.annualConsumption, 490.5)
    && eq(sW.annualAmount, 1694.7) && eq(sW.avgUnitPrice, 3.455)
    && eq(sW.ytdRate, 14.1) && eq(sW.annualCompletionRate, 14.1)
    && eq(sW.consumptionYoy, 46.4) && eq(sW.amountYoy, 65),
    short(sW))
  ok('水选中月字段：month=1、已录、130/3.3/429、预算 1000、达成率 42.9%',
    sW.month === 1 && sW.monthSaved === true && eq(sW.monthConsumption, 130) && eq(sW.monthUnitPrice, 3.3)
    && eq(sW.monthAmount, 429) && eq(sW.monthBudget, 1000) && eq(sW.monthRate, 42.9)
    && eq(sW.monthConsumptionMom, 30) && eq(sW.monthConsumptionYoy, 4)
    && eq(sW.monthAmountMom, 43) && eq(sW.monthAmountYoy, 14.4))
  const sE = TYPE(a1, 'ELECTRIC')
  ok('电年度汇总：用量 25400、费用 17194、预算 84000、均价 0.6769、达成率 20.5%、用量同比 +58.8%、费用同比 +79.1%',
    eq(sE.ytdConsumption, 25400) && eq(sE.ytdAmount, 17194) && eq(sE.ytdBudget, 84000)
    && eq(sE.avgUnitPrice, 0.6769) && eq(sE.ytdRate, 20.5)
    && eq(sE.consumptionYoy, 58.8) && eq(sE.amountYoy, 79.1))
  const sG = TYPE(a1, 'GAS')
  ok('燃气年度汇总：用量 520、费用 1352、预算 18000、均价 2.6、达成率 7.5%、用量同比 +4.0%、费用同比 +8.2%',
    sG.label === '燃气' && eq(sG.ytdConsumption, 520) && eq(sG.ytdAmount, 1352)
    && eq(sG.ytdBudget, 18000) && eq(sG.avgUnitPrice, 2.6) && eq(sG.ytdRate, 7.5)
    && eq(sG.consumptionYoy, 4) && eq(sG.amountYoy, 8.2))
  const sF = TYPE(a1, 'FUEL')
  ok('燃油年度汇总：用量 250、费用 1812.5、预算 18000、均价 7.25、达成率 10.1%、用量同比 +25.0%、费用同比 +29.5%',
    sF.label === '燃油' && sF.unit === 'L' && eq(sF.ytdConsumption, 250) && eq(sF.ytdAmount, 1812.5)
    && eq(sF.ytdBudget, 18000) && eq(sF.avgUnitPrice, 7.25) && eq(sF.ytdRate, 10.1)
    && eq(sF.consumptionYoy, 25) && eq(sF.amountYoy, 29.5))

  // 有能耗无预算年度 2004-05：分母 0 → 达成率为 null
  const a0 = (await api('GET', `/energy/analysis?year=${ZERO}&month=5`)).data
  ok('2004-05（无预算）：ytdAmount=20、ytdBudget=0、ytdRate/annualCompletionRate 为空、ytdAmountYoy=-99.9%',
    a0.ytdMonths === 12 && eq(a0.ytdAmount, 20) && eq(a0.ytdBudget, 0) && eq(a0.annualBudget, 0)
    && a0.ytdRate == null && a0.annualCompletionRate == null && eq(a0.ytdAmountYoy, -99.9),
    `${a0?.ytdAmount}/${a0?.ytdRate}/${a0?.ytdAmountYoy}`)
  ok('2004-05 选中月：actual=20、budget=0、monthRate 为空、较上月为空、selected 有数据但 rate 为空',
    eq(a0.monthActualAmount, 20) && eq(a0.monthBudgetAmount, 0) && a0.monthRate == null
    && a0.monthRateDeltaPp == null && a0.selected?.saved === true && eq(a0.selected?.amount, 20)
    && eq(a0.selected?.budget, 0) && a0.selected?.rate == null)
  const s0W = TYPE(a0, 'WATER')
  const s0E = TYPE(a0, 'ELECTRIC')
  ok('2004 水汇总：均价 2.0、达成率为空、用量同比 -98.0%、费用同比 -98.8%',
    eq(s0W.avgUnitPrice, 2) && s0W.ytdRate == null && s0W.annualCompletionRate == null
    && eq(s0W.consumptionYoy, -98) && eq(s0W.amountYoy, -98.8))
  ok('2004 电汇总（用量 0）：均价为空、达成率为空、同比 -100%',
    eq(s0E.ytdConsumption, 0) && eq(s0E.ytdAmount, 0) && s0E.avgUnitPrice == null
    && s0E.ytdRate == null && eq(s0E.consumptionYoy, -100) && eq(s0E.amountYoy, -100))

  // 未来年 2099：YTD 月数 0，所有比率类指标为空
  const af = (await api('GET', `/energy/analysis?year=${FUTURE}&month=1`)).data
  ok('未来年 2099：ytdMonths=0、年累计 0/0/0、ytdRate/annualCompletionRate/ytdAmountYoy 为空',
    af?.ytdMonths === 0 && eq(af.ytdAmount, 0) && eq(af.ytdBudget, 0) && eq(af.annualBudget, 0)
    && af.ytdRate == null && af.annualCompletionRate == null && af.ytdAmountYoy == null)
  ok('未来年 2099：选中月无数据、monthRate/较上月为空、4 类 ytdRate 与均价均为空',
    af.monthActualAmount == null && af.monthRate == null && af.monthRateDeltaPp == null
    && af.selected?.saved === false && MONTH(af, 1)?.saved === false
    && af.types?.length === 4
    && af.types.every((t) => t.ytdRate == null && t.annualCompletionRate == null && t.avgUnitPrice == null))

  const aBadYear = await api('GET', '/energy/analysis?year=1999')
  const aBadMonth = await api('GET', `/energy/analysis?year=${YEAR}&month=13`)
  const aBadType = await api('GET', `/energy/analysis?year=${YEAR}&month=1&energyType=STEAM`)
  ok('分析入参校验：年份 1999 / 月份 13 / 非法类型 → 1001',
    aBadYear.code === 1001 && aBadMonth.code === 1001 && aBadType.code === 1001,
    `${aBadYear.code}/${aBadMonth.code}/${aBadType.code}`)
  ok('分析未传 month 默认当前月',
    await (async () => {
      const r = await api('GET', `/energy/analysis?year=${YEAR}`)
      return r.code === 0 && r.data.month === now.getMonth() + 1
    })())
  ok('分析能源类型支持中文名（电 → ELECTRIC）',
    await (async () => {
      const r = await api('GET', `/energy/analysis?year=${YEAR}&month=1&energyType=${encodeURIComponent('电')}`)
      return r.code === 0 && r.data.energyType === 'ELECTRIC' && eq(r.data.selected?.amount, 5590)
    })())

  // ================================================================ 5. 导出 / 模板 / 导入
  const expRec = await raw('GET', `/energy/records/export?year=${YEAR}`)
  const expBud = await raw('GET', `/energy/budgets/export?year=${YEAR}`)
  const expAna = await raw('GET', `/energy/analysis/export?year=${YEAR}`)
  ok('导出月度台账 / 预算 / 年度汇总：均返回 xlsx（PK 头、>1KB）',
    expRec.status === 200 && expRec.buf[0] === 0x50 && expRec.buf.length > 1024
    && expBud.status === 200 && expBud.buf[0] === 0x50 && expBud.buf.length > 1024
    && expAna.status === 200 && expAna.buf[0] === 0x50 && expAna.buf.length > 1024,
    `${expRec.buf.length}/${expBud.buf.length}/${expAna.buf.length}`)
  const tpl = await raw('GET', '/energy/records/template')
  ok('导入模板下载为 xlsx（PK 头）', tpl.status === 200 && tpl.buf[0] === 0x50, `${tpl.buf.length} bytes`)

  const tplImp = await importXlsx(tpl.buf, false)
  ok('直接导入模板文件：示例行自动忽略（total=0、无错误）',
    tplImp.code === 0 && tplImp.data.total === 0 && tplImp.data.created === 0
    && tplImp.data.skipped === 0 && tplImp.data.errors.length === 0, short(tplImp.data))

  const HEAD = ['年份', '月份', '能源类型', '用量', '单价', '备注']
  const bigRows = [
    HEAD,
    [IMP, 1, '水', 100, 3.2, '导入A'],
    [IMP, 1, 'ELECTRIC', 500, 0.6, null],
    [IMP, 2, 'GAS', 50, 2.5, null],
    [IMP, 13, '水', 10, 1, '月份越界'],
    [IMP, 3, '蒸汽', 10, 1, '类型非法'],
    [IMP, 3, '水', null, 1, '缺用量'],
    [IMP, 3, '水', 10, null, '缺单价'],
    [IMP, 3, '水', 'abc', 1, '用量非数字'],
    [IMP, 3, '水', -5, 1, '负数用量'],
    [IMP, 3, '水', 10, -1, '负数单价'],
    [IMP, 1, '水', 200, 4, '文件内重复'],
    [1999, 1, '水', 10, 1, '年份越界'],
    [IMP, 4, '水', '10000000000000', 1, '用量超限'],
    [IMP, 4, '水', 10, 2000000, '单价超限'],
    [null, null, null, null, null, null]
  ]
  const imp1 = await importXlsx(buildXlsx(bigRows), false)
  const errRows = (imp1.data?.errors || []).map((e) => e.row)
  const errFields = Object.fromEntries((imp1.data?.errors || []).map((e) => [e.row, e.field]))
  ok('导入首轮：total=14、created=3、空行不计、错误 11 行',
    imp1.code === 0 && imp1.data.total === 14 && imp1.data.created === 3
    && imp1.data.updated === 0 && imp1.data.skipped === 0 && imp1.data.errors.length === 11,
    short(imp1.data))
  ok('导入错误行号正确（第 5~15 行，跳过空行）',
    JSON.stringify(errRows) === JSON.stringify([5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15]), JSON.stringify(errRows))
  ok('导入错误字段归类正确（月份/能源类型/用量/单价/整行/年份）',
    errFields[5] === '月份' && errFields[6] === '能源类型' && errFields[7] === '用量'
    && errFields[8] === '单价' && errFields[9] === '用量' && errFields[10] === '用量'
    && errFields[11] === '单价' && errFields[12] === '整行' && errFields[13] === '年份'
    && errFields[14] === '用量' && errFields[15] === '单价', short(errFields))
  ok('导入文件内重复行报「文件内重复」',
    (imp1.data.errors || []).some((e) => e.row === 12 && String(e.message).includes('文件内重复')))

  const impYear = (await api('GET', `/energy/records?year=${IMP}`)).data
  ok('导入落库：2005-01 水 100×3.2=320、电 500×0.6=300、2005-02 气 50×2.5=125、年合计 745',
    eq(IT(MONTH(impYear, 1), 'WATER').amount, 320) && eq(IT(MONTH(impYear, 1), 'ELECTRIC').amount, 300)
    && IT(MONTH(impYear, 1), 'GAS').saved === false
    && eq(IT(MONTH(impYear, 2), 'GAS').amount, 125) && eq(impYear.totalAmount, 745))

  const imp2 = await importXlsx(buildXlsx(bigRows), false)
  ok('重复导入 overwrite=false：created=0、skipped=3、错误仍 11 行',
    imp2.code === 0 && imp2.data.created === 0 && imp2.data.updated === 0
    && imp2.data.skipped === 3 && imp2.data.errors.length === 11, short(imp2.data))

  const oneRow = buildXlsx([HEAD, [IMP, 1, '水', 150, 4, '覆盖']])
  const imp3 = await importXlsx(oneRow, true)
  const imp3Detail = (await api('GET', `/energy/records/month?year=${IMP}&month=1`)).data
  ok('overwrite=true 覆盖更新：updated=1，水 150×4=600、备注更新；同月电不受影响',
    imp3.code === 0 && imp3.data.updated === 1 && imp3.data.created === 0
    && IT(imp3Detail, 'WATER').saved === true && eq(IT(imp3Detail, 'WATER').amount, 600)
    && IT(imp3Detail, 'WATER').remark === '覆盖' && eq(IT(imp3Detail, 'ELECTRIC').amount, 300))
  const imp4 = await importXlsx(oneRow, false)
  ok('overwrite=false 遇到已存在：skipped=1 且不覆盖（仍为 600）',
    imp4.code === 0 && imp4.data.skipped === 1 && imp4.data.updated === 0
    && eq(IT((await api('GET', `/energy/records/month?year=${IMP}&month=1`)).data, 'WATER').amount, 600))
  const midRows = [
    HEAD,
    [IMP, 9, '水', 10, 1, '前'],
    [IMP, 10, '水', 1, 1, '示例行，导入前请删除'],
    [IMP, 10, '水', 10, 2, '后']
  ]
  const imp5 = await importXlsx(buildXlsx(midRows), false)
  const impDetail10 = (await api('GET', `/energy/records/month?year=${IMP}&month=10`)).data
  ok('导入中的模板示例行忽略且不计 total：2 条有效 created=2、10 月水 20',
    imp5.code === 0 && imp5.data.total === 2 && imp5.data.created === 2
    && imp5.data.errors.length === 0 && eq(IT(impDetail10, 'WATER').amount, 20), short(imp5.data))
  // 导入能源类型编码规范化（water → WATER 大写）、小数用量
  const codeRow = buildXlsx([HEAD, [IMP, 11, 'fuel', 2.5, 7.2, '编码小写']])
  const imp6 = await importXlsx(codeRow, false)
  ok('导入支持类型编码（fuel → FUEL）与小数：2.5×7.2=18',
    imp6.code === 0 && imp6.data.created === 1
    && eq(IT((await api('GET', `/energy/records/month?year=${IMP}&month=11`)).data, 'FUEL').amount, 18))

  // ================================================================ 6. 权限（临时角色 / 用户）
  // 6.1 只读角色：三子模块 view
  const roRole = await createTempRole(`SMKERO${STAMP}`, `${TAG}-能源只读`, [
    'energy.analysis:view', 'energy.records:view', 'energy.budgets:view'
  ], 'ALL')
  const ro = await createTempUser(`smkero_${STAMP}`, `${TAG}-能源只读用户`, [roRole])
  const roMeta = await apiAs('GET', '/energy/meta', undefined, ro.token)
  const roRec = await apiAs('GET', `/energy/records?year=${YEAR}`, undefined, ro.token)
  const roBud = await apiAs('GET', `/energy/budgets?year=${YEAR}`, undefined, ro.token)
  const roAna = await apiAs('GET', `/energy/analysis?year=${YEAR}&month=1`, undefined, ro.token)
  ok('只读角色：meta / 月度能耗 / 预算矩阵 / 分析看板均可读',
    roMeta.code === 0 && roRec.code === 0 && roBud.code === 0 && roAna.code === 0
    && eq(roRec.data.totalAmount, 22053.2) && eq(roAna.data.ytdRate, 16.7))
  const roMp = await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, ro.token)
  const roWrites = await Promise.all([
    apiAs('POST', '/energy/records/month', { year: YEAR, month: 7, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1 }] }, ro.token),
    apiAs('DELETE', `/energy/records/month?year=${YEAR}&month=1`, undefined, ro.token),
    apiAs('PUT', '/energy/budgets', { year: YEAR, items: [{ energyType: 'WATER', month: 7, amount: 1 }] }, ro.token),
    apiAs('POST', '/energy/budgets/fill', { year: YEAR, mode: 'copyLastYear' }, ro.token),
    apiAs('DELETE', `/energy/budgets?year=${YEAR}`, undefined, ro.token)
  ])
  ok('只读角色写接口全部 1006（录入/清空当月/保存预算/填充/清空预算）',
    roMp.code === 0 && roWrites.every((r) => r.code === 1006), roWrites.map((r) => r.code).join(','))
  const roExpRec = await textCode(`/energy/records/export?year=${YEAR}`, ro.token)
  const roExpBud = await textCode(`/energy/budgets/export?year=${YEAR}`, ro.token)
  const roExpAna = await textCode(`/energy/analysis/export?year=${YEAR}`, ro.token)
  const roTpl = await textCode('/energy/records/template', ro.token)
  const roImp = await importXlsxAs(ro.token, buildXlsx([HEAD, [IMP, 12, '水', 1, 1, null]]), false)
  ok('只读角色导出三接口 / 模板 / 导入全部 1006',
    roExpRec === 1006 && roExpBud === 1006 && roExpAna === 1006 && roTpl === 1006 && roImp.code === 1006,
    `${roExpRec}/${roExpBud}/${roExpAna}/${roTpl}/${roImp.code}`)
  ok('只读角色的越权操作未写入数据（2003-07 仍为空）',
    (await api('GET', `/energy/records?year=${YEAR}`)).data.months[6].saved === false)

  // 6.2 只有 records:view：meta 走模块级反向聚合通过，其余子模块 1006
  const onlyRecRole = await createTempRole(`SMKEREC${STAMP}`, `${TAG}-仅能耗查看`, ['energy.records:view'], 'ALL')
  const onlyRec = await createTempUser(`smkerec_${STAMP}`, `${TAG}-仅能耗查看用户`, [onlyRecRole])
  const orMeta = await apiAs('GET', '/energy/meta', undefined, onlyRec.token)
  const orRec = await apiAs('GET', `/energy/records?year=${YEAR}`, undefined, onlyRec.token)
  const orBud = await apiAs('GET', `/energy/budgets?year=${YEAR}`, undefined, onlyRec.token)
  const orAna = await apiAs('GET', `/energy/analysis?year=${YEAR}&month=1`, undefined, onlyRec.token)
  const orWrite = await apiAs('POST', '/energy/records/month', {
    year: YEAR, month: 7, items: [{ energyType: 'WATER', consumption: 1, unitPrice: 1 }]
  }, onlyRec.token)
  const orExp = await textCode(`/energy/records/export?year=${YEAR}`, onlyRec.token)
  ok('仅 energy.records:view：可读能耗与 meta（模块级 view 聚合），预算/分析/写入/导出均 1006',
    orMeta.code === 0 && orRec.code === 0 && orBud.code === 1006 && orAna.code === 1006
    && orWrite.code === 1006 && orExp === 1006,
    `${orMeta.code}/${orRec.code}/${orBud.code}/${orAna.code}/${orWrite.code}/${orExp}`)

  // 6.3 授权 import 的普通角色可下载模板并导入（需管理密码）
  const impRole = await createTempRole(`SMKEIMP${STAMP}`, `${TAG}-能源导入`, [
    'energy.analysis:view', 'energy.records:view', 'energy.budgets:view', 'energy.records:import'
  ], 'ALL')
  const impUser = await createTempUser(`smkeimp_${STAMP}`, `${TAG}-能源导入用户`, [impRole])
  const iuMp = await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, impUser.token)
  const iuTpl = await fetch(BASE + '/energy/records/template', { headers: { Authorization: `Bearer ${impUser.token}` } })
  const iuTplBuf = Buffer.from(await iuTpl.arrayBuffer())
  const iuImp = await importXlsxAs(impUser.token, buildXlsx([HEAD, [IMP, 8, '水', 10, 2, '授权导入']]), false)
  ok('授予 energy.records:import 的普通角色：模板可下载（PK）、验证管理密码后可导入 created=1',
    impRole > 0 && iuMp.code === 0 && iuTpl.status === 200 && iuTplBuf[0] === 0x50
    && iuImp.code === 0 && iuImp.data.created === 1, short(iuImp.data))
  ok('授权导入落库：2005-08 水 20',
    eq(IT((await api('GET', `/energy/records/month?year=${IMP}&month=8`)).data, 'WATER').amount, 20))

  // 6.4 未登录 1005
  const noToken = await fetch(BASE + '/energy/records')
  const noTokenJson = await noToken.json().catch(() => ({}))
  ok('未登录访问能源接口返回 1005', noTokenJson.code === 1005, `code=${noTokenJson.code}`)

  // ================================================================ 7. 管理密码门禁 1002
  const logout = await api('POST', '/system/manage-auth/logout')
  const noMpClear = await api('DELETE', `/energy/records/month?year=${UPER}&month=10`)
  const noMpBudClear = await api('DELETE', `/energy/budgets?year=${ZERO}`)
  const noMpImport = await importXlsx(buildXlsx([HEAD, [IMP, 12, '水', 1, 1, null]]), false)
  ok('退出管理态后：清空当月 / 清空预算 / 导入 均返回 1002',
    logout.code === 0 && noMpClear.code === 1002 && noMpBudClear.code === 1002 && noMpImport.code === 1002,
    `${noMpClear.code}/${noMpBudClear.code}/${noMpImport.code}`)
  const reMp = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('重新验证管理密码成功', reMp.code === 0)

  // ================================================================ 8. 审计
  const audits = (await api('GET', '/system/audit-logs?module=energy&page=1&size=1000')).data?.list || []
  const acts = new Set(audits.map((a) => a.action))
  const needActs = ['record_save', 'record_delete', 'budget_save', 'budget_clear',
    'export', 'import', 'download_template']
  const missActs = needActs.filter((a) => !acts.has(a))
  ok('审计覆盖能源全部写操作动作', audits.length > 0 && missActs.length === 0, missActs.join(',') || `共 ${audits.length} 条`)
  ok('审计日志 module 均为 energy 且带操作人/时间',
    audits.every((a) => a.module === 'energy') && audits.some((a) => a.userName && a.createdAt))
  const recSaveAudit = audits.find((a) => a.action === 'record_save'
    && String(a.afterJson || '').includes('"amount":429'))
  ok('录入审计 record_save：target=enm_record、after 含 429 金额、targetId 非空',
    !!recSaveAudit && recSaveAudit.targetType === 'enm_record' && recSaveAudit.targetId != null
    && String(recSaveAudit.afterJson || '').includes('"consumption":130'),
    short(recSaveAudit?.afterJson))
  const upsertAudit = audits.find((a) => a.action === 'record_save'
    && String(a.beforeJson || '').includes('"amount":20') && String(a.afterJson || '').includes('"amount":30'))
  ok('upsert 审计：before 含旧值 20、after 含新值 30',
    !!upsertAudit, short(upsertAudit?.beforeJson))
  const clrAudit = audits.find((a) => a.action === 'record_delete' && a.afterJson === '[]')
  ok('清空当月审计 record_delete：before 含被清记录、after 为 []',
    !!clrAudit && clrAudit.targetType === 'enm_record' && String(clrAudit.beforeJson || '').includes('"energyType"')
    && clrAudit.targetId != null, short(clrAudit?.beforeJson))
  const budAudit = audits.find((a) => a.action === 'budget_save'
    && String(a.afterJson || '').includes('"amount":1000'))
  ok('预算保存审计 budget_save：target=enm_budget、after 含 1000 金额；有 before 快照',
    !!budAudit && budAudit.targetType === 'enm_budget' && String(budAudit.afterJson || '').includes('"year":2003')
    && budAudit.beforeJson != null, short(budAudit?.afterJson))
  const budClrAudit = audits.find((a) => a.action === 'budget_clear' && a.afterJson === '[]')
  ok('清空预算审计 budget_clear：target=enm_budget、before 含被清记录',
    !!budClrAudit && budClrAudit.targetType === 'enm_budget'
    && String(budClrAudit.beforeJson || '').includes('"amount":500'))
  const expTargets = new Set(audits.filter((a) => a.action === 'export').map((a) => a.targetType))
  ok('导出审计 action=export 覆盖三个台账 target（enm_record/enm_budget/enm_analysis）',
    expTargets.has('enm_record') && expTargets.has('enm_budget') && expTargets.has('enm_analysis'),
    [...expTargets].join(','))
  const impAudit = audits.find((a) => a.action === 'import'
    && String(a.afterJson || '').includes('"created":3'))
  ok('导入审计 import：target=enm_record、after 含结果统计（created:3）',
    !!impAudit && impAudit.targetType === 'enm_record', short(impAudit?.afterJson))
  ok('模板下载审计 action=download_template 存在',
    audits.some((a) => a.action === 'download_template' && a.targetType === 'enm_record'))
} catch (e) {
  console.error('脚本执行异常：', e)
  ok('脚本执行未抛异常', false, e && e.stack ? e.stack.split('\n').slice(0, 2).join(' | ') : String(e))
} finally {
  const clean = await cleanupAll()
  ok('清理临时数据（测试年度记录/预算 + 临时角色/用户）', clean.ok, clean.issues.join(' | '))
  if (TOKEN) {
    for (const y of TEST_YEARS) {
      const rec = await api('GET', `/energy/records?year=${y}`)
      const bud = await api('GET', `/energy/budgets?year=${y}`)
      ok(`清理校验：${y} 年度无残余能耗与预算`,
        rec.code === 0 && bud.code === 0
        && rec.data.months.every((m) => m.saved === false) && rec.data.totalAmount === 0
        && bud.data.grandTotal === 0 && bud.data.types.every((t) => t.total === 0))
    }
  }
}

// ---------------------------------------------------------------- 汇总
const failed = results.filter((r) => !r.pass)
console.log(`\n==== ${results.length - failed.length}/${results.length} 通过 ====`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(` - ${f.name} ${f.extra}`))
  process.exit(1)
}
