// 任务管理模块接口回归脚本（S6-01 导入 / S6-04 看板 / S7-01 权限·流程·门禁·数据范围·并发·审计）
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-task.mjs
// 可覆盖：PM_API / PM_USER / PM_PWD / PM_MANAGE_PWD
//
// 脚本自带唯一后缀，自建自清（任务以 `[SMK]-<stamp>` 命名，临时角色/用户/部门收尾解绑删除），
// 不依赖库中是否已有演示数据。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const num = (v) => Number(v)
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}
async function api(method, path, body, raw) {
  const headers = { Authorization: `Bearer ${TOKEN}` }
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (raw) return { status: r.status, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
async function apiAs(method, path, body, token) {
  const headers = { Authorization: `Bearer ${token}` }
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  return r.json().catch(() => ({}))
}
async function rawAs(method, path, token) {
  const r = await fetch(BASE + path, { method, headers: { Authorization: `Bearer ${token}` } })
  return { status: r.status, buf: Buffer.from(await r.arrayBuffer()) }
}
async function rawTextAs(path, token) {
  const r = await fetch(BASE + path, { headers: { Authorization: `Bearer ${token}` } })
  return { status: r.status, text: await r.text() }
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

// ---------- 纯 JS 构造最小 xlsx（sharedStrings + 单 sheet），用于导入用例 ----------
function crc32(buf) {
  let crc = 0xffffffff
  for (let i = 0; i < buf.length; i++) {
    crc ^= buf[i]
    for (let k = 0; k < 8; k++) crc = (crc & 1) ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1
  }
  return (crc ^ 0xffffffff) >>> 0
}
function zipStore(entries) {
  const localParts = []
  const centralParts = []
  let offset = 0
  for (const { name, data } of entries) {
    const nameBuf = Buffer.from(name, 'utf8')
    const crc = crc32(data)
    const local = Buffer.alloc(30)
    local.writeUInt32LE(0x04034b50, 0)
    local.writeUInt16LE(20, 4)
    local.writeUInt16LE(0x0800, 6)
    local.writeUInt16LE(0, 8)
    local.writeUInt32LE(crc, 14)
    local.writeUInt32LE(data.length, 18)
    local.writeUInt32LE(data.length, 22)
    local.writeUInt16LE(nameBuf.length, 26)
    localParts.push(local, nameBuf, data)
    const cd = Buffer.alloc(46)
    cd.writeUInt32LE(0x02014b50, 0)
    cd.writeUInt16LE(20, 4)
    cd.writeUInt16LE(20, 6)
    cd.writeUInt16LE(0x0800, 8)
    cd.writeUInt32LE(crc, 16)
    cd.writeUInt32LE(data.length, 20)
    cd.writeUInt32LE(data.length, 24)
    cd.writeUInt16LE(nameBuf.length, 28)
    cd.writeUInt32LE(offset, 42)
    centralParts.push(cd, nameBuf)
    offset += 30 + nameBuf.length + data.length
  }
  const cdBuf = Buffer.concat(centralParts)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(entries.length, 8)
  end.writeUInt16LE(entries.length, 10)
  end.writeUInt32LE(cdBuf.length, 12)
  end.writeUInt32LE(offset, 16)
  return Buffer.concat([...localParts, cdBuf, end])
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
    + `<sheets><sheet name="任务管理" sheetId="1" r:id="rId1"/></sheets></workbook>`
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
    { name: '[Content_Types].xml', data: Buffer.from(ct, 'utf8') },
    { name: '_rels/.rels', data: Buffer.from(rels, 'utf8') },
    { name: 'xl/workbook.xml', data: Buffer.from(wbXml, 'utf8') },
    { name: 'xl/_rels/workbook.xml.rels', data: Buffer.from(wbRels, 'utf8') },
    { name: 'xl/sharedStrings.xml', data: Buffer.from(sharedXml, 'utf8') },
    { name: 'xl/worksheets/sheet1.xml', data: Buffer.from(sheetXml, 'utf8') }
  ])
}
async function importXlsx(buf, overwrite) {
  const fd = new FormData()
  fd.append('file', new Blob([buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'tasks.xlsx')
  return api('POST', `/task/tasks/import?overwrite=${overwrite}`, fd)
}

const STAMP = String(Date.now()).slice(-6)
const TAG = `SMK${STAMP}`
const tag = `[SMK]-${STAMP}`
const digits = STAMP
const trackedIds = []
const createdRoles = []
const createdUsers = []
const createdDepts = []
let rootDeptId = null
function track(id) { if (id) trackedIds.push(num(id)) }
async function findTasks(keyword = tag) {
  const r = await api('GET', `/task/tasks?keyword=${encodeURIComponent(keyword)}&page=1&size=100`)
  return r.data?.list || []
}
async function mkTask(body) {
  const r = await api('POST', '/task/tasks', body)
  track(r.data)
  return r
}

// 1x1 红色 PNG，用作交付物附件
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8AAAwAB/gGiAgAAAABJRU5ErkJggg==',
  'base64'
)
function pngForm(fileName) {
  const fd = new FormData()
  fd.append('file', new Blob([PNG], { type: 'image/png' }), fileName)
  return fd
}
async function submitDeliverable(id, bytes, fileName) {
  const fd = new FormData()
  fd.append('file', new Blob([bytes], { type: 'image/png' }), fileName)
  return api('POST', `/task/deliverables/${id}/submit`, fd)
}
async function createTempRole(code, name, perms, dataScope) {
  const r = await api('POST', '/system/roles', { code, name, remark: TAG })
  if (r.code !== 0) throw new Error(`创建临时角色失败 ${code}: ${r.code} ${r.message || ''}`)
  const id = num(r.data)
  createdRoles.push(id)
  const p = await api('PUT', `/system/roles/${id}/perms`, { perms, dataScope })
  if (p.code !== 0) throw new Error(`临时角色授权失败 ${code}: ${p.code} ${p.message || ''}`)
  return id
}
async function createTempUser(username, realName, roleIds, deptId) {
  const payload = { username, realName, post: '验收', password: 'Test@123', status: 1, roleIds }
  if (deptId) payload.deptId = deptId
  const r = await api('POST', '/system/users', payload)
  if (r.code !== 0) throw new Error(`创建临时用户失败 ${username}: ${r.code} ${r.message || ''}`)
  const id = num(r.data)
  createdUsers.push({ id, username, realName, post: '验收', deptId: deptId || null })
  return { id, token: await loginAs(username, 'Test@123') }
}
async function cleanupAll() {
  const issues = []
  if (!TOKEN) return { ok: false, issues: ['未登录，无法清理'] }
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }).catch(() => {})
  try {
    const left = await findTasks()
    for (const t of left) {
      const r = await api('DELETE', `/task/tasks/${t.id}`)
      if (r.code !== 0) issues.push(`task#${t.id}:${r.code}`)
    }
  } catch (e) { issues.push('task:' + e.message) }
  for (const u of createdUsers) {
    try {
      const body = { username: u.username, realName: u.realName, post: u.post, status: 0, roleIds: [] }
      if (u.deptId) body.deptId = rootDeptId || null
      const r = await api('PUT', `/system/users/${u.id}`, body)
      if (r.code !== 0) issues.push(`user#${u.id}:${r.code}`)
    } catch (e) { issues.push('user:' + e.message) }
  }
  for (const rid of createdRoles) {
    try {
      const r = await api('DELETE', `/system/roles/${rid}`)
      if (r.code !== 0) issues.push(`role#${rid}:${r.code}`)
    } catch (e) { issues.push('role:' + e.message) }
  }
  for (const did of [...createdDepts].reverse()) {
    try {
      const r = await api('DELETE', `/system/depts/${did}`)
      if (r.code !== 0) issues.push(`dept#${did}:${r.code}`)
    } catch (e) { issues.push('dept:' + e.message) }
  }
  return { ok: issues.length === 0, issues }
}

// ---------- 登录与权限 ----------
try {
const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
TOKEN = login?.data?.token
ok('登录获取 token', !!TOKEN)
const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('管理密码验证', mv.code === 0)

// ---------- S6-01 导入模板 / 行级校验 / 匹配与覆盖 / 编号不可复用 ----------
const tpl = await api('GET', '/task/tasks/template', undefined, true)
ok('导入模板下载为 xlsx（zip 头 PK）', tpl.status === 200 && tpl.buf[0] === 0x50, `${tpl.buf.length} bytes`)
const tplImp = await importXlsx(tpl.buf, false)
ok('直接导入模板：示例行跳过不落库',
  tplImp.code === 0 && num(tplImp.data.created) === 0 && num(tplImp.data.skipped) >= 1,
  `created=${tplImp.data?.created} skipped=${tplImp.data?.skipped}`)

const HEAD = ['任务编号', '任务名称', '任务类型', '优先级', '责任人', '计划开始', '计划结束', '任务描述', '备注']
const runNo = `RW-IMP-${TAG}-A`
const importA = buildXlsx([
  HEAD,
  [runNo, `${tag}导入A`, '专项整改', 'P1', '张三', '2026-12-01', '2026-12-31', 'descA1', 'rmkA1'],
  [null, `${tag}缺责任人`, '日常运维', 'P2', null, '2026-12-01', '2026-12-31', 'no owner', null],
  [null, `${tag}非法日期`, '日常运维', 'P2', '李四', '2026-13-45', '2026-12-31', 'bad date', null],
  [null, `${tag}日期倒挂`, '日常运维', 'P2', '李四', '2026-12-31', '2026-12-01', 'end before start', null],
  [null, null, '日常运维', 'P2', '王五', '2026-12-01', '2026-12-31', null, null],
  [null, `${tag}缺结束`, '日常运维', 'P2', '李四', '2026-12-01', null, 'no end', null],
  [null, `${tag}导入B`, '日常运维', 'P3', '李四', '2026-12-01', '2026-12-31', 'descB', 'rmkB'],
  [runNo, `${tag}导入A`, '专项整改', 'P1', '张三', '2026-12-01', '2026-12-31', 'descA2', 'rmkA2']
])
const imp1 = await importXlsx(importA, false)
ok('导入行级校验：2 行合法入库、6 行记错误跳过（含同文件重复编号行）',
  imp1.code === 0 && num(imp1.data.created) === 2 && num(imp1.data.skipped) === 6
  && (imp1.data.errors || []).length === 6,
  `total=${imp1.data?.total} created=${imp1.data?.created} skipped=${imp1.data?.skipped} errs=${imp1.data?.errors?.length}`)
const errRows = (imp1.data.errors || []).map((e) => num(e.row)).sort((a, b) => a - b)
ok('错误明细带行号且定位到 6 个非法行',
  JSON.stringify(errRows) === JSON.stringify([3, 4, 5, 6, 7, 9]), `rows=${errRows.join(',')}`)
ok('错误原因覆盖责任人/日期/名称/结束日期',
  (imp1.data.errors || []).some((e) => /责任人不能为空/.test(e.message))
  && (imp1.data.errors || []).some((e) => /日期格式无法识别/.test(e.message))
  && (imp1.data.errors || []).some((e) => /不能早于/.test(e.message))
  && (imp1.data.errors || []).some((e) => /名称为空/.test(e.message))
  && (imp1.data.errors || []).some((e) => /计划结束日期不能为空/.test(e.message)),
  (imp1.data.errors || []).map((e) => e.message).slice(0, 3).join(' | '))

const list1 = await findTasks()
const voA = list1.find((t) => t.name === `${tag}导入A`)
const voB = list1.find((t) => t.name === `${tag}导入B`)
if (voA) track(voA.id)
if (voB) track(voB.id)
ok('导入指定任务编号原样保留并解析类型/优先级',
  !!voA && voA.taskNo === runNo && voA.taskType === 'RECTIFY' && voA.priority === 'P1'
  && voA.status === 'TODO' && num(voA.progress) === 0 && voA.remark === 'rmkA1',
  `${voA?.taskNo} ${voA?.taskType} ${voA?.priority} ${voA?.remark}`)
ok('未填编号行自动生成编号（RW-年-三位序号）并入库',
  !!voB && /^RW-\d{4}-\d{3}$/.test(voB.taskNo || '') && voB.ownerName === '李四' && voB.remark === 'rmkB',
  `${voB?.taskNo} / ${voB?.ownerName}`)
ok('非法行均未入库', !list1.some((t) => /缺责任人|非法日期|日期倒挂|缺结束/.test(t.name)),
  list1.map((t) => t.name).join(','))

// ownerName 为空不按名称匹配；名称+责任人不同则视为新任务
const sameName = `${tag}同名`
const xCreated = await mkTask({
  name: sameName, ownerName: '赵六', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-12-01', planEnd: '2026-12-31', remark: 'orig-x'
})
const idX = num(xCreated.data)
ok('建立同名基准任务 X', xCreated.code === 0 && idX > 0, `id=${idX}`)
const importOwner = buildXlsx([
  HEAD,
  [null, sameName, '日常运维', 'P2', null, '2026-12-01', '2026-12-31', 'noowner', 'hack-x'],
  [null, sameName, '日常运维', 'P2', '钱七', '2026-12-01', '2026-12-31', 'other owner', 'other-y'],
  [null, sameName, '日常运维', 'P2', '赵六', '2026-12-01', '2026-12-31', 'same owner', 'skip-z']
])
const impOwner = await importXlsx(importOwner, false)
ok('ownerName 为空行报错跳过、不同责任人视为新任务、同名同责任人不覆盖则跳过',
  impOwner.code === 0 && num(impOwner.data.created) === 1 && num(impOwner.data.skipped) === 2
  && (impOwner.data.errors || []).length === 2,
  `created=${impOwner.data?.created} skipped=${impOwner.data?.skipped} errs=${impOwner.data?.errors?.length}`)
const voX = (await api('GET', `/task/tasks/${idX}`)).data
ok('ownerName 为空/未覆盖均不改动原同名任务 X',
  voX?.remark === 'orig-x' && voX?.ownerName === '赵六' && voX?.planEnd === '2026-12-31',
  `${voX?.ownerName}/${voX?.remark}`)
const listOwner = await findTasks()
const voY = listOwner.find((t) => t.name === sameName && t.ownerName === '钱七')
if (voY) track(voY.id)
ok('同名但不同责任人导入为新任务', !!voY && voY.taskNo !== voX?.taskNo, `${voY?.taskNo} vs ${voX?.taskNo}`)

// 按编号覆盖：更新字段、进度与状态保留、归档补一条
const arcsBefore = ((await api('GET', `/system/archives?module=task&objectType=tsk_task&objectId=${voA?.id}&page=1&size=100`)).data?.list || []).length
const overwriteA = buildXlsx([
  HEAD,
  [runNo, `${tag}导入A`, '应急抢修', 'P0', '张三', '2026-12-02', '2026-12-20', 'descA-over', 'rmkA-over']
])
const impOver = await importXlsx(overwriteA, true)
const voA2 = (await api('GET', `/task/tasks/${voA?.id}`)).data
ok('勾选覆盖按编号命中并更新字段（任务编号不变、状态/进度保留）',
  impOver.code === 0 && num(impOver.data.updated) === 1 && num(impOver.data.created) === 0
  && voA2?.taskNo === runNo && voA2?.taskType === 'EMERGENCY' && voA2?.priority === 'P0'
  && voA2?.remark === 'rmkA-over' && voA2?.planStart === '2026-12-02'
  && voA2?.status === 'TODO' && num(voA2?.progress) === 0,
  `updated=${impOver.data?.updated} ${voA2?.taskType}/${voA2?.priority} ${voA2?.planStart}`)
const arcsAfter = ((await api('GET', `/system/archives?module=task&objectType=tsk_task&objectId=${voA?.id}&page=1&size=100`)).data?.list || []).length
ok('覆盖导入成功补归档', arcsAfter === arcsBefore + 1, `${arcsBefore} → ${arcsAfter}`)

// 终态任务不可覆盖（DONE / CANCELLED）
const doneCreated = await mkTask({
  name: `${tag}已完成`, ownerName: '孙八', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-12-01', planEnd: '2026-12-31', remark: 'orig-done'
})
const idDone = num(doneCreated.data)
const toDone = await api('POST', `/task/tasks/${idDone}/progress`, { progress: 100, reportDate: '2026-12-10', note: 'done' })
ok('构造已完成后任务', toDone.code === 0 && toDone.data?.status === 'DONE', `${toDone.code} ${toDone.data?.status}`)
const cancelCreated = await mkTask({
  name: `${tag}已取消`, ownerName: '周九', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-12-01', planEnd: '2026-12-31', remark: 'orig-cancel'
})
const idCancel = num(cancelCreated.data)
const toCancel = await api('POST', `/task/tasks/${idCancel}/cancel?reason=${encodeURIComponent('冒烟取消')}`)
ok('构造已取消任务', toCancel.code === 0, `${toCancel.code} ${toCancel.message || ''}`)
const impTerminal = buildXlsx([
  HEAD,
  [null, `${tag}已完成`, '日常运维', 'P2', '孙八', '2026-12-01', '2026-12-31', 'hack done', 'hack-done'],
  [null, `${tag}已取消`, '日常运维', 'P2', '周九', '2026-12-01', '2026-12-31', 'hack cancel', 'hack-cancel']
])
const impTerm = await importXlsx(impTerminal, true)
const voDone = (await api('GET', `/task/tasks/${idDone}`)).data
const voCancel = (await api('GET', `/task/tasks/${idCancel}`)).data
ok('覆盖导入命中 DONE/CANCELLED 任务记错误跳过',
  impTerm.code === 0 && num(impTerm.data.updated) === 0 && num(impTerm.data.skipped) === 2
  && (impTerm.data.errors || []).every((e) => /不能覆盖/.test(e.message)),
  `updated=${impTerm.data?.updated} skipped=${impTerm.data?.skipped} ${impTerm.data?.errors?.[0]?.message}`)
ok('终态任务原数据不变',
  voDone?.status === 'DONE' && num(voDone?.progress) === 100 && voDone?.remark === 'orig-done'
  && voCancel?.status === 'CANCELLED' && (voCancel?.remark || '').startsWith('orig-cancel 取消原因：'),
  `${voDone?.status}/${voDone?.remark} · ${voCancel?.status}/${voCancel?.remark}`)

// 编号不可复用（含软删）：单条新建 / 更新 / 导入
const delNo = `RW-IMP-${TAG}-DEL`
const dCreated = await mkTask({
  name: `${tag}待删`, ownerName: '吴十', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-12-01', planEnd: '2026-12-31', taskNo: delNo
})
const idDel = num(dCreated.data)
ok('建立指定编号任务', dCreated.code === 0 && idDel > 0, `id=${idDel} no=${delNo}`)
const delResp = await api('DELETE', `/task/tasks/${idDel}`)
ok('删除任务成功（逻辑删）', delResp.code === 0, `${delResp.code} ${delResp.message || ''}`)
const reuse = await api('POST', '/task/tasks', {
  name: `${tag}复用编号`, ownerName: '吴十', planStart: '2026-12-01', planEnd: '2026-12-31', taskNo: delNo
})
ok('新建使用已删任务编号返回 1009 且提示不可复用',
  reuse.code === 1009 && /不可复用/.test(reuse.message || ''),
  `${reuse.code} ${reuse.message}`)
const impDel = await importXlsx(buildXlsx([
  HEAD,
  [delNo, `${tag}导入复用编号`, '日常运维', 'P2', '吴十', '2026-12-01', '2026-12-31', 'reuse deleted', null]
]), true)
ok('导入使用已删任务编号记错误跳过',
  impDel.code === 0 && num(impDel.data.created) === 0 && num(impDel.data.updated) === 0
  && num(impDel.data.skipped) === 1 && /不可复用/.test(impDel.data.errors?.[0]?.message || ''),
  `${impDel.data?.errors?.[0]?.message}`)
const listAfterDel = await findTasks(`${delNo}`)
ok('已删编号复用的导入行未落库', !listAfterDel.some((t) => t.name.includes('导入复用编号')),
  listAfterDel.map((t) => t.name).join(','))

// ---------- S6-04 到期清单 / 看板口径 / 状态与逾期叠加语义 ----------
const pad2 = (n) => String(n).padStart(2, '0')
const dOff = (off) => {
  const t = new Date()
  t.setDate(t.getDate() + off)
  return `${t.getFullYear()}-${pad2(t.getMonth() + 1)}-${pad2(t.getDate())}`
}
const today = dOff(0)
const tOverResp = await mkTask({
  name: `${tag}逾期待办`, ownerName: '甲', taskType: 'DAILY', priority: 'P1',
  planStart: '2026-07-01', planEnd: dOff(-2), remark: 'over'
})
const idOver = num(tOverResp.data)
const tSoonResp = await mkTask({
  name: `${tag}近7天到期`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-07-01', planEnd: dOff(3), remark: 'soon'
})
const idSoon = num(tSoonResp.data)
const tDoneResp = await mkTask({
  name: `${tag}已完成到期`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-07-01', planEnd: dOff(1), remark: 'done-soon'
})
const idDoneSoon = num(tDoneResp.data)
const tCancelResp = await mkTask({
  name: `${tag}已取消到期`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-07-01', planEnd: dOff(1), remark: 'cancel-soon'
})
const idCancelSoon = num(tCancelResp.data)
const startOver = await api('POST', `/task/tasks/${idOver}/start`)
ok('S6 逾期待办任务进入进行中', startOver.code === 0 && startOver.data?.status === 'DOING',
  `${startOver.code} ${startOver.data?.status}`)
const doneSoon = await api('POST', `/task/tasks/${idDoneSoon}/complete`)
const cancelSoon = await api('POST', `/task/tasks/${idCancelSoon}/cancel?reason=${encodeURIComponent('冒烟取消到期')}`)
ok('S6 构造已完成/已取消的到期任务', doneSoon.code === 0 && cancelSoon.code === 0,
  `${doneSoon.code}/${cancelSoon.code}`)

const exp7 = (await api('GET', '/task/tasks/expiring?days=7')).data || []
const expIds = exp7.map((x) => num(x.id));
ok('S6 /tasks/expiring 排除 DONE 与 CANCELLED',
  expIds.includes(idOver) && expIds.includes(idSoon)
  && !expIds.includes(idDoneSoon) && !expIds.includes(idCancelSoon)
  && exp7.every((x) => x.status !== 'DONE' && x.status !== 'CANCELLED'),
  `n=${exp7.length} ids=${expIds.slice(0, 8).join(',')}`)
const expOrderOk = exp7.every((x, i) => {
  if (i === 0) return true
  const a = exp7[i - 1]
  const aOver = a.planEnd < today
  const bOver = x.planEnd < today
  if (aOver !== bOver) return aOver && !bOver
  return a.planEnd <= x.planEnd
})
ok('S6 /tasks/expiring 排序：已逾期在前（最久逾期在前）、再近 7 天到期（计划结束升序）',
  expOrderOk, exp7.slice(0, 6).map((x) => `${x.planEnd}${x.planEnd < today ? '*' : ''}`).join(' '))

// 概览：total/done/doing/overdue 与列表一致；完成率分母排除已取消；monthly 按 planStart 月份
const dashBefore = (await api('GET', '/task/dashboard')).data || {}
const allPage = (await api('GET', '/task/tasks?page=1&size=1')).data || {}
const donePage = (await api('GET', '/task/tasks?status=DONE&page=1&size=1')).data || {}
const doingPage = (await api('GET', '/task/tasks?status=DOING&page=1&size=1')).data || {}
const overduePage = (await api('GET', '/task/tasks?status=OVERDUE&page=1&size=1')).data || {}
const cancelPage = (await api('GET', '/task/tasks?status=CANCELLED&page=1&size=1')).data || {}
const totalAll = num(allPage.total)
const cancelledAll = num(cancelPage.total)
const expectedRate = totalAll - cancelledAll <= 0 ? '-'
  : Math.round(num(dashBefore.done) * 100 / (totalAll - cancelledAll)) + '%'
ok('S6 概览 total/doing/done/overdue 与列表口径一致',
  num(dashBefore.total) === totalAll && num(dashBefore.doing) === num(doingPage.total)
  && num(dashBefore.done) === num(donePage.total) && num(dashBefore.overdue) === num(overduePage.total),
  `total=${dashBefore.total}/${totalAll} doing=${dashBefore.doing}/${doingPage.total} done=${dashBefore.done}/${donePage.total} overdue=${dashBefore.overdue}/${overduePage.total}`)
ok('S6 完成率分母排除已取消任务（done / (total - cancelled)）',
  cancelledAll > 0 && dashBefore.doneRateLabel === expectedRate,
  `label=${dashBefore.doneRateLabel} expect=${expectedRate} total=${totalAll} cancelled=${cancelledAll} done=${dashBefore.done}`)

const tMonth = await mkTask({
  name: `${tag}月度统计`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-07-01', planEnd: dOff(20), remark: 'month'
})
const idMonth = num(tMonth.data)
const monthDone = await api('POST', `/task/tasks/${idMonth}/complete`)
const dashAfter = (await api('GET', '/task/dashboard')).data || {}
const mB = (dashBefore.monthly || [])[6] || {}
const mA = (dashAfter.monthly || [])[6] || {}
ok('S6 monthly 按 planStart 月份统计（7 月 total/done 各 +1，固定 12 个月）',
  monthDone.code === 0 && (dashAfter.monthly || []).length === 12
  && num(mA.total) === num(mB.total) + 1 && num(mA.done) === num(mB.done) + 1,
  `m7 total ${mB.total}→${mA.total} done ${mB.done}→${mA.done}`)

const dashExp = dashAfter.expiringList || []
const dashExpOk = dashExp.length <= 20
  && dashExp.every((x) => x.status !== 'DONE' && x.status !== 'CANCELLED'
    && x.planEnd && x.planEnd <= dOff(7))
  && dashExp.every((x, i) => {
    if (i === 0) return true
    const a = dashExp[i - 1]
    const aOver = a.planEnd < today
    const bOver = x.planEnd < today
    if (aOver !== bOver) return aOver && !bOver
    return a.planEnd <= x.planEnd
  })
ok('S6 概览 expiringList 最多 20 条、排除终态且与 /tasks/expiring 同排序',
  dashExpOk, `n=${dashExp.length}`)

// 查询语义：status 与 overdueOnly 叠加（AND）；status=OVERDUE 等价于只看逾期
const qDoOver = (await api('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&status=DOING&overdueOnly=1&page=1&size=50`)).data || {}
const qDoOverIds = (qDoOver.list || []).map((x) => num(x.id))
const qTodoOver = (await api('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&status=TODO&overdueOnly=1&page=1&size=50`)).data || {}
const qOverdue = (await api('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&status=OVERDUE&page=1&size=50`)).data || {}
const qOverdueIds = (qOverdue.list || []).map((x) => num(x.id))
ok('S6 status=DOING + overdueOnly 叠加为「进行中且逾期」',
  qDoOverIds.length === 1 && qDoOverIds[0] === idOver, `ids=${qDoOverIds.join(',')}`)
ok('S6 status=TODO + overdueOnly 交集为空（投入进度进行中不算 TODO）',
  num(qTodoOver.total) === 0, `total=${qTodoOver.total}`)
ok('S6 status=OVERDUE 只返回逾期未结项任务',
  qOverdueIds.includes(idOver) && !qOverdueIds.includes(idSoon)
  && !qOverdueIds.includes(idDoneSoon) && !qOverdueIds.includes(idCancelSoon),
  `ids=${qOverdueIds.join(',')}`)

// ================================================================ S7-01 权限 / 流程 / 门禁 / 数据范围 / 并发 / 审计

// 根部门 id（清理临时用户时挂回根部门，便于删除临时部门）
const s7DeptTree = (await api('GET', '/system/depts')).data || []
if (s7DeptTree[0]) rootDeptId = num(s7DeptTree[0].id)

// ---------- ② 任务 CRUD / 校验 / 编号重复 / 终态编辑 / 删除 ----------
const s7BadName = await api('POST', '/task/tasks', { name: '   ', ownerName: '甲', planEnd: dOff(5) })
const s7BadOwner = await api('POST', '/task/tasks', { name: `${tag}缺责任人S7`, ownerName: ' ', planEnd: dOff(5) })
const s7BadEnd = await api('POST', '/task/tasks', { name: `${tag}缺结束S7`, ownerName: '甲' })
const s7BadRange = await api('POST', '/task/tasks', {
  name: `${tag}日期倒挂S7`, ownerName: '甲', planStart: dOff(5), planEnd: dOff(2)
})
ok('S7 新建任务名称/责任人/结束日期/区间校验均 1001',
  [s7BadName, s7BadOwner, s7BadEnd, s7BadRange].every((r) => r.code === 1001),
  [s7BadName, s7BadOwner, s7BadEnd, s7BadRange].map((r) => r.code).join(','))

const s7No1 = `RW-CRUD-${TAG}-1`
const s7No2 = `RW-CRUD-${TAG}-2`
const s7Crud1 = await mkTask({
  name: `${tag}CRUD-1`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(10), taskNo: s7No1, description: 'desc1', remark: 'r1'
})
const s7Id1 = num(s7Crud1.data)
const s7Crud2 = await mkTask({
  name: `${tag}CRUD-2`, ownerName: '乙', taskType: 'DAILY', priority: 'P3',
  planStart: dOff(0), planEnd: dOff(10), taskNo: s7No2, remark: 'r2'
})
const s7Id2 = num(s7Crud2.data)
const s7DupNew = await api('POST', '/task/tasks', {
  name: `${tag}重复编号S7`, ownerName: '乙', planEnd: dOff(5), taskNo: s7No1
})
ok('S7 新建重复任务编号返回 1009 且提示不可复用',
  s7Crud1.code === 0 && s7Crud2.code === 0 && s7DupNew.code === 1009 && /不可复用/.test(s7DupNew.message || ''),
  `${s7Crud1.code}/${s7Crud2.code} dup=${s7DupNew.code} ${s7DupNew.message || ''}`)

const s7Upd = await api('PUT', `/task/tasks/${s7Id1}`, {
  taskNo: s7No1, name: `${tag}CRUD-1改`, ownerName: '丙', taskType: 'INSPECT', priority: 'P1',
  planStart: dOff(0), planEnd: dOff(15), description: 'desc2', remark: 'r1改'
})
const s7Vo1 = (await api('GET', `/task/tasks/${s7Id1}`)).data || {}
ok('S7 编辑任务字段生效且任务编号不变',
  s7Upd.code === 0 && s7Vo1.name === `${tag}CRUD-1改` && s7Vo1.ownerName === '丙'
  && s7Vo1.taskType === 'INSPECT' && s7Vo1.priority === 'P1' && s7Vo1.planEnd === dOff(15)
  && s7Vo1.remark === 'r1改' && s7Vo1.taskNo === s7No1,
  `${s7Upd.code} ${s7Vo1.name}/${s7Vo1.ownerName}/${s7Vo1.taskType}/${s7Vo1.taskNo}`)
const s7UpdDup = await api('PUT', `/task/tasks/${s7Id2}`, {
  taskNo: s7No1, name: `${tag}CRUD-2`, ownerName: '乙', taskType: 'DAILY', priority: 'P3',
  planStart: dOff(0), planEnd: dOff(10)
})
const s7Vo2 = (await api('GET', `/task/tasks/${s7Id2}`)).data || {}
ok('S7 编辑改编号为他人编号返回 1009 且原编号不变',
  s7UpdDup.code === 1009 && s7Vo2.taskNo === s7No2, `${s7UpdDup.code} ${s7Vo2.taskNo}`)

const s7EditDone = await api('PUT', `/task/tasks/${idDone}`, {
  name: `${tag}已完成改`, ownerName: '孙八', taskType: 'DAILY', priority: 'P2',
  planStart: '2026-12-01', planEnd: '2026-12-31'
})
ok('S7 已完成任务编辑被拒 1009', s7EditDone.code === 1009 && /已完成/.test(s7EditDone.message || ''),
  `${s7EditDone.code} ${s7EditDone.message || ''}`)

const s7CrudDelTask = await mkTask({
  name: `${tag}待删CRUD`, ownerName: '丁', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(5)
})
const s7IdCrudDelTask = num(s7CrudDelTask.data)
const s7DelResp = await api('DELETE', `/task/tasks/${s7IdCrudDelTask}`)
const s7Gone = await api('GET', `/task/tasks/${s7IdCrudDelTask}`)
ok('S7 删除任务成功（逻辑删）且详情返回 1008',
  s7CrudDelTask.code === 0 && s7DelResp.code === 0 && s7Gone.code === 1008,
  `${s7DelResp.code}/${s7Gone.code}`)
const s7GoneDel = await api('GET', `/task/tasks/${s7IdCrudDelTask}/deliverables`)
ok('S7 已删除任务的交付物列表返回 1008', s7GoneDel.code === 1008, `${s7GoneDel.code}`)

// ---------- ③ 开始 / 上报 / 回退 ----------
const s7Flow = await mkTask({
  name: `${tag}流程任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20)
})
const s7IdFlow = num(s7Flow.data)
const s7P0 = await api('POST', `/task/tasks/${s7IdFlow}/progress`, { progress: 0, reportDate: today, note: '0%' })
ok('S7 TODO 任务上报 0% 仍为 TODO 且不写 actualStart、进度 0',
  s7P0.code === 0 && s7P0.data?.status === 'TODO' && !s7P0.data?.actualStart
  && num(s7P0.data?.progress) === 0 && (s7P0.data?.progressList || []).length === 1,
  `${s7P0.code} ${s7P0.data?.status} start=${s7P0.data?.actualStart || 'null'} p=${s7P0.data?.progress}`)
const s7P30 = await api('POST', `/task/tasks/${s7IdFlow}/progress`, { progress: 30, reportDate: today, note: '30%' })
ok('S7 TODO 上报 30% 进入 DOING 并写 actualStart',
  s7P30.code === 0 && s7P30.data?.status === 'DOING' && !!s7P30.data?.actualStart
  && num(s7P30.data?.progress) === 30,
  `${s7P30.code} ${s7P30.data?.status} p=${s7P30.data?.progress}`)
const s7PDown = await api('POST', `/task/tasks/${s7IdFlow}/progress`, { progress: 20 })
const s7POver = await api('POST', `/task/tasks/${s7IdFlow}/progress`, { progress: 101 })
const s7PNeg = await api('POST', `/task/tasks/${s7IdFlow}/progress`, { progress: -1 })
ok('S7 上报进度下调/越界返回 1001',
  [s7PDown, s7POver, s7PNeg].every((r) => r.code === 1001),
  [s7PDown, s7POver, s7PNeg].map((r) => r.code).join(','))
const s7Rb100 = await api('POST', `/task/tasks/${s7IdFlow}/progress-rollback`, { progress: 100, reason: 'x' })
const s7RbEmpty = await api('POST', `/task/tasks/${s7IdFlow}/progress-rollback`, { progress: 10, reason: '  ' })
const s7RbNeg = await api('POST', `/task/tasks/${s7IdFlow}/progress-rollback`, { progress: -1, reason: 'x' })
ok('S7 回退目标 100 / 原因为空 / 越界均 1001',
  [s7Rb100, s7RbEmpty, s7RbNeg].every((r) => r.code === 1001),
  `${s7Rb100.code}/${s7RbEmpty.code}/${s7RbNeg.code} ${s7Rb100.message || ''}`)
const s7Rb10 = await api('POST', `/task/tasks/${s7IdFlow}/progress-rollback`, { progress: 10, reason: '口径修正' })
const s7RbVo = s7Rb10.data || {}
const s7RbRec = (s7RbVo.progressList || []).find((p) => num(p.rollbackFlag) === 1)
ok('S7 回退成功落 rollback_flag=1 记录且进度/状态更新',
  s7Rb10.code === 0 && num(s7RbVo.progress) === 10 && s7RbVo.status === 'DOING'
  && !!s7RbRec && num(s7RbRec.progress) === 10 && s7RbRec.rollbackReason === '口径修正',
  `${s7Rb10.code} p=${s7RbVo.progress} rec=${s7RbRec?.rollbackReason || ''}`)

const s7TodoStart = await mkTask({
  name: `${tag}开始任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20)
})
const s7IdStart = num(s7TodoStart.data)
const s7StartResp = await api('POST', `/task/tasks/${s7IdStart}/start`)
ok('S7 TODO 任务开始进入 DOING 并写 actualStart',
  s7StartResp.code === 0 && s7StartResp.data?.status === 'DOING' && !!s7StartResp.data?.actualStart,
  `${s7StartResp.code} ${s7StartResp.data?.status}`)

const s7DoneFlow = await mkTask({
  name: `${tag}完成回退任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20)
})
const s7IdDoneFlow = num(s7DoneFlow.data)
const s7StartFlow = await api('POST', `/task/tasks/${s7IdDoneFlow}/start`)
const s7DoneResp = await api('POST', `/task/tasks/${s7IdDoneFlow}/progress`, {
  progress: 100, reportDate: today, note: 'done'
})
const s7DoneVo = s7DoneResp.data || {}
ok('S7 无必备交付物任务上报 100% 自动完成并写 actualEnd',
  s7StartFlow.code === 0 && s7DoneResp.code === 0 && s7DoneVo.status === 'DONE'
  && num(s7DoneVo.progress) === 100 && !!s7DoneVo.actualEnd,
  `${s7DoneResp.code} ${s7DoneVo.status} end=${s7DoneVo.actualEnd || 'null'}`)
const s7CompleteAgain = await api('POST', `/task/tasks/${s7IdDoneFlow}/complete`)
ok('S7 已完成任务再次完成幂等（返回 DONE）',
  s7CompleteAgain.code === 0 && s7CompleteAgain.data?.status === 'DONE' && num(s7CompleteAgain.data?.progress) === 100,
  `${s7CompleteAgain.code} ${s7CompleteAgain.data?.status}`)
const s7RbDone = await api('POST', `/task/tasks/${s7IdDoneFlow}/progress-rollback`, { progress: 60, reason: '回到进行中' })
const s7RbDoneVo = s7RbDone.data || {}
ok('S7 DONE 任务回退到 60%：状态 DOING 且 actualEnd 清空',
  s7RbDone.code === 0 && s7RbDoneVo.status === 'DOING' && num(s7RbDoneVo.progress) === 60
  && s7RbDoneVo.actualEnd == null,
  `${s7RbDone.code} ${s7RbDoneVo.status} p=${s7RbDoneVo.progress} end=${s7RbDoneVo.actualEnd ?? 'null'}`)
const s7RbDone100 = await api('POST', `/task/tasks/${s7IdDoneFlow}/progress-rollback`, { progress: 100, reason: '试到 100' })
ok('S7 DONE 任务回退目标 100 仍被拒 1001',
  s7RbDone100.code === 1001, `${s7RbDone100.code} ${s7RbDone100.message || ''}`)

const s7TodoRb = await mkTask({
  name: `${tag}TODO回退任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20)
})
const s7IdTodoRb = num(s7TodoRb.data)
const s7TodoRbResp = await api('POST', `/task/tasks/${s7IdTodoRb}/progress-rollback`, { progress: 50, reason: 'TODO 直接回退' })
ok('S7 TODO 回退到 50% 自动转 DOING 并补 actualStart',
  s7TodoRbResp.code === 0 && s7TodoRbResp.data?.status === 'DOING'
  && num(s7TodoRbResp.data?.progress) === 50 && !!s7TodoRbResp.data?.actualStart,
  `${s7TodoRbResp.code} ${s7TodoRbResp.data?.status} start=${s7TodoRbResp.data?.actualStart || 'null'}`)

const s7CancelT = await mkTask({
  name: `${tag}取消任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20)
})
const s7IdCancel = num(s7CancelT.data)
const s7CancelEmpty = await api('POST', `/task/tasks/${s7IdCancel}/cancel?reason=${encodeURIComponent('   ')}`)
const s7CancelOk = await api('POST', `/task/tasks/${s7IdCancel}/cancel?reason=${encodeURIComponent('S7 冒烟取消')}`)
const s7CancelVo = (await api('GET', `/task/tasks/${s7IdCancel}`)).data || {}
const s7CancelAgain = await api('POST', `/task/tasks/${s7IdCancel}/cancel?reason=x`)
const s7CancelComplete = await api('POST', `/task/tasks/${s7IdCancel}/complete`)
const s7CancelProg = await api('POST', `/task/tasks/${s7IdCancel}/progress`, { progress: 10 })
const s7CancelRb = await api('POST', `/task/tasks/${s7IdCancel}/progress-rollback`, { progress: 5, reason: 'x' })
ok('S7 取消原因必填、取消成功且终态不可再取消/完成/上报/回退',
  s7CancelEmpty.code === 1001 && s7CancelOk.code === 0 && s7CancelVo.status === 'CANCELLED'
  && /S7 冒烟取消/.test(s7CancelVo.remark || '')
  && [s7CancelAgain, s7CancelComplete, s7CancelProg, s7CancelRb].every((r) => r.code === 1009),
  `empty=${s7CancelEmpty.code} ok=${s7CancelOk.code} again/complete/prog/rb=${[s7CancelAgain, s7CancelComplete, s7CancelProg, s7CancelRb].map((r) => r.code).join('/')}`)

// ---------- ④ 100% 完成必备交付物门禁 ----------
const s7Gate = await mkTask({
  name: `${tag}门禁任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20),
  deliverables: [
    { name: '必备验收报告', deliverableType: 'REPORT', requiredFlag: 1 },
    { name: '可选现场照片', deliverableType: 'PHOTO', requiredFlag: 0 }
  ]
})
const s7IdGate = num(s7Gate.data)
const s7GateVo0 = (await api('GET', `/task/tasks/${s7IdGate}`)).data || {}
const s7GateDels = s7GateVo0.deliverables || []
const s7ReqDel = s7GateDels.find((d) => d.name === '必备验收报告')
const s7OptDel = s7GateDels.find((d) => d.name === '可选现场照片')
ok('S7 新建任务可带必备/可选交付物初始清单',
  s7Gate.code === 0 && s7GateDels.length === 2 && s7ReqDel?.requiredFlag === 1
  && s7ReqDel?.status === 'PENDING' && s7OptDel?.requiredFlag === 0,
  `${s7Gate.code} dels=${s7GateDels.map((d) => `${d.name}:${d.status}`).join(',')}`)
await api('POST', `/task/tasks/${s7IdGate}/start`)
const s7GateBefore = (await api('GET', `/task/tasks/${s7IdGate}`)).data || {}
const s7GateP100 = await api('POST', `/task/tasks/${s7IdGate}/progress`, {
  progress: 100, reportDate: today, note: '提前完成'
})
const s7GateC100 = await api('POST', `/task/tasks/${s7IdGate}/complete`)
const s7GateAfter = (await api('GET', `/task/tasks/${s7IdGate}`)).data || {}
ok('S7 必备交付物未验收时上报 100% 返回 1009 且不写进度/不改状态',
  s7GateP100.code === 1009 && /必备交付物未验收/.test(s7GateP100.message || '')
  && s7GateAfter.status === 'DOING' && num(s7GateAfter.progress) === 0
  && (s7GateAfter.progressList || []).length === (s7GateBefore.progressList || []).length,
  `${s7GateP100.code} ${s7GateP100.message || ''} status=${s7GateAfter.status} p=${s7GateAfter.progress}`)
ok('S7 complete() 同样受必备交付物门禁拦截 1009 且任务仍 DOING',
  s7GateC100.code === 1009 && /必备交付物未验收/.test(s7GateC100.message || '')
  && s7GateAfter.status === 'DOING' && num(s7GateAfter.progress) === 0,
  `${s7GateC100.code} ${s7GateC100.message || ''}`)

const s7ReqSub = await submitDeliverable(s7ReqDel.id, PNG, 'gate-report.png')
ok('S7 提交必备交付物成功：SUBMITTED、文件名/大小/MD5 落库',
  s7ReqSub.code === 0 && s7ReqSub.data?.status === 'SUBMITTED'
  && s7ReqSub.data?.fileName === 'gate-report.png' && num(s7ReqSub.data?.fileSize) === PNG.length
  && !!s7ReqSub.data?.md5,
  `${s7ReqSub.code} ${s7ReqSub.data?.status} ${s7ReqSub.data?.fileName} ${s7ReqSub.data?.fileSize}`)
const s7ReqAcc = await api('POST', `/task/deliverables/${s7ReqDel.id}/accept`)
const s7GateP100Ok = await api('POST', `/task/tasks/${s7IdGate}/progress`, {
  progress: 100, reportDate: today, note: '验收后完成'
})
const s7GateDoneVo = s7GateP100Ok.data || {}
const s7GateOptAfter = (s7GateDoneVo.deliverables || []).find((d) => d.name === '可选现场照片')
ok('S7 必备交付物验收后上报 100% 成功变 DONE（可选交付物未验收不阻断）',
  s7ReqAcc.code === 0 && s7ReqAcc.data?.status === 'ACCEPTED' && s7GateP100Ok.code === 0
  && s7GateDoneVo.status === 'DONE' && num(s7GateDoneVo.progress) === 100
  && !!s7GateDoneVo.actualEnd && s7GateOptAfter?.status === 'PENDING'
  && (s7GateDoneVo.progressList || []).some((p) => num(p.progress) === 100),
  `${s7ReqAcc.code} ${s7GateP100Ok.code} ${s7GateDoneVo.status} opt=${s7GateOptAfter?.status}`)

const s7Gate2 = await mkTask({
  name: `${tag}门禁完成任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(20),
  deliverables: [{ name: '必备清单', deliverableType: 'LIST', requiredFlag: 1 }]
})
const s7IdGate2 = num(s7Gate2.data)
const s7Gate2Del = ((await api('GET', `/task/tasks/${s7IdGate2}`)).data || {}).deliverables?.[0]
const s7Gate2Blocked = await api('POST', `/task/tasks/${s7IdGate2}/complete`)
const s7Gate2Sub = await submitDeliverable(s7Gate2Del.id, PNG, 'gate2-list.png')
const s7Gate2Acc = await api('POST', `/task/deliverables/${s7Gate2Del.id}/accept`)
const s7Gate2Done = await api('POST', `/task/tasks/${s7IdGate2}/complete`)
const s7Gate2Vo = s7Gate2Done.data || {}
ok('S7 complete() 路径：验收前 1009，验收后完成 DONE 并写 100 进度记录',
  s7Gate2.code === 0 && s7Gate2Blocked.code === 1009 && s7Gate2Sub.code === 0
  && s7Gate2Acc.code === 0 && s7Gate2Done.code === 0 && s7Gate2Vo.status === 'DONE'
  && num(s7Gate2Vo.progress) === 100 && !!s7Gate2Vo.actualEnd
  && (s7Gate2Vo.progressList || []).some((p) => p.note === '完成任务' && num(p.progress) === 100),
  `${s7Gate2Blocked.code}/${s7Gate2Sub.code}/${s7Gate2Acc.code}/${s7Gate2Done.code} ${s7Gate2Vo.status}`)

// ---------- ⑤ 交付物流转 / 冻结 / 删除保护 ----------
const s7DelTask = await mkTask({
  name: `${tag}交付物流转`, ownerName: '乙', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(15),
  deliverables: [{ name: '流转报告', deliverableType: 'REPORT', requiredFlag: 0 }]
})
const s7IdDelTask = num(s7DelTask.data)
const s7DelA = (((await api('GET', `/task/tasks/${s7IdDelTask}`)).data || {}).deliverables || [])[0]
const s7DelBCreate = await api('POST', `/task/tasks/${s7IdDelTask}/deliverables`, {
  name: '新增图片', deliverableType: 'PHOTO', requiredFlag: 0, remark: 'photo'
})
const s7DelBId = num(s7DelBCreate.data)
const s7DelBUpd = await api('PUT', `/task/deliverables/${s7DelBId}`, {
  name: '新增图片改', deliverableType: 'PHOTO', requiredFlag: 1, remark: 'photo2'
})
const s7DelList1 = (await api('GET', `/task/tasks/${s7IdDelTask}/deliverables`)).data || []
const s7DelBVo = s7DelList1.find((d) => num(d.id) === s7DelBId)
ok('S7 交付物新增/编辑（PENDING 可改）成功',
  s7DelTask.code === 0 && s7DelBCreate.code === 0 && s7DelBUpd.code === 0
  && s7DelList1.length === 2 && s7DelBVo?.name === '新增图片改' && s7DelBVo?.requiredFlag === 1
  && s7DelBVo?.remark === 'photo2',
  `${s7DelBCreate.code}/${s7DelBUpd.code} ${s7DelBVo?.name}`)

const s7AccPending = await api('POST', `/task/deliverables/${s7DelA.id}/accept`)
const s7RejPending = await api('POST', `/task/deliverables/${s7DelA.id}/reject`)
ok('S7 待提交交付物直接验收/驳回均 1009',
  s7AccPending.code === 1009 && s7RejPending.code === 1009,
  `${s7AccPending.code}/${s7RejPending.code} ${s7AccPending.message || ''}`)

const s7DelASub = await submitDeliverable(s7DelA.id, PNG, 'flow-report.png')
ok('S7 交付物上传提交成功（SUBMITTED）',
  s7DelASub.code === 0 && s7DelASub.data?.status === 'SUBMITTED'
  && s7DelASub.data?.fileName === 'flow-report.png' && !!s7DelASub.data?.md5,
  `${s7DelASub.code} ${s7DelASub.data?.status}`)
const s7DelADl = await api('GET', `/task/deliverables/${s7DelA.id}/download`, undefined, true)
const s7DelAPv = await api('GET', `/task/deliverables/${s7DelA.id}/preview`, undefined, true)
ok('S7 交付物下载/PNG 预览返回与上传一致的字节',
  s7DelADl.status === 200 && Buffer.compare(s7DelADl.buf, PNG) === 0
  && s7DelAPv.status === 200 && Buffer.compare(s7DelAPv.buf, PNG) === 0,
  `dl=${s7DelADl.status}/${s7DelADl.buf.length} pv=${s7DelAPv.status}/${s7DelAPv.buf.length}`)
const s7SubAgain = await submitDeliverable(s7DelA.id, PNG, 'flow-report2.png')
const s7UpdSubmitted = await api('PUT', `/task/deliverables/${s7DelA.id}`, {
  name: '越权改已提交', deliverableType: 'REPORT', requiredFlag: 1
})
const s7DelSubmitted = await api('DELETE', `/task/deliverables/${s7DelA.id}`)
ok('S7 已提交交付物不可重复提交/修改/删除（均 1009）',
  s7SubAgain.code === 1009 && /不能重复提交/.test(s7SubAgain.message || '')
  && s7UpdSubmitted.code === 1009 && /已提交/.test(s7UpdSubmitted.message || '')
  && s7DelSubmitted.code === 1009 && /已提交/.test(s7DelSubmitted.message || ''),
  `${s7SubAgain.code}/${s7UpdSubmitted.code}/${s7DelSubmitted.code}`)

const s7DelAAcc = await api('POST', `/task/deliverables/${s7DelA.id}/accept`)
const s7AccAgain = await api('POST', `/task/deliverables/${s7DelA.id}/accept`)
const s7RejAccepted = await api('POST', `/task/deliverables/${s7DelA.id}/reject`)
const s7UpdAccepted = await api('PUT', `/task/deliverables/${s7DelA.id}`, {
  name: '越权改已验收', deliverableType: 'REPORT', requiredFlag: 0
})
const s7SubAccepted = await submitDeliverable(s7DelA.id, PNG, 'again.png')
const s7DelAccepted = await api('DELETE', `/task/deliverables/${s7DelA.id}`)
ok('S7 已验收交付物不可重复验收/驳回/修改/重提/删除（全 1009）',
  s7DelAAcc.code === 0 && s7DelAAcc.data?.status === 'ACCEPTED'
  && [s7AccAgain, s7RejAccepted, s7UpdAccepted, s7SubAccepted, s7DelAccepted].every((r) => r.code === 1009)
  && /已验收的交付物不能重新提交/.test(s7SubAccepted.message || '')
  && /已验收/.test(s7UpdAccepted.message || '')
  && /已验收/.test(s7DelAccepted.message || ''),
  `acc=${s7DelAAcc.code} rest=${[s7AccAgain, s7RejAccepted, s7UpdAccepted, s7SubAccepted, s7DelAccepted].map((r) => r.code).join('/')}`)

const s7DelBSub = await submitDeliverable(s7DelBId, PNG, 'b.png')
const s7DelBRej = await api('POST', `/task/deliverables/${s7DelBId}/reject`)
const s7DelBRejVo = s7DelBRej.data || {}
const s7DelBUpdRej = await api('PUT', `/task/deliverables/${s7DelBId}`, {
  name: '驳回后可改', deliverableType: 'LIST', requiredFlag: 0, remark: 'rej-edit'
})
const s7DelBResub = await submitDeliverable(s7DelBId, PNG, 'b2.png')
const s7DelBRej2 = await api('POST', `/task/deliverables/${s7DelBId}/reject`)
const s7DelBDel = await api('DELETE', `/task/deliverables/${s7DelBId}`)
const s7DelLeft = (await api('GET', `/task/tasks/${s7IdDelTask}/deliverables`)).data || []
ok('S7 不合格交付物可编辑/可重提/可删除，删除后列表仅剩 1 项',
  s7DelBSub.code === 0 && s7DelBRej.code === 0 && s7DelBRejVo.status === 'REJECTED'
  && s7DelBUpdRej.code === 0 && s7DelBResub.code === 0 && s7DelBResub.data?.status === 'SUBMITTED'
  && s7DelBRej2.code === 0 && s7DelBDel.code === 0 && s7DelLeft.length === 1
  && num(s7DelLeft[0].id) === num(s7DelA.id),
  `sub=${s7DelBSub.code} rej=${s7DelBRej.code} upd=${s7DelBUpdRej.code} resub=${s7DelBResub.code} del=${s7DelBDel.code} left=${s7DelLeft.length}`)

const s7GateCreateDel = await api('POST', `/task/tasks/${s7IdGate}/deliverables`, {
  name: '完成后新增', deliverableType: 'OTHER', requiredFlag: 0
})
const s7GateUpdDel = await api('PUT', `/task/deliverables/${s7ReqDel.id}`, {
  name: '完成后改', deliverableType: 'REPORT', requiredFlag: 1
})
const s7GateSubDel = await submitDeliverable(s7ReqDel.id, PNG, 'x.png')
const s7GateDelDel = await api('DELETE', `/task/deliverables/${s7ReqDel.id}`)
ok('S7 已完成任务的交付物新增/修改/重提/删除均被拒 1009（任务终态冻结）',
  [s7GateCreateDel, s7GateUpdDel, s7GateSubDel, s7GateDelDel].every((r) => r.code === 1009)
  && /已完成/.test(s7GateCreateDel.message || ''),
  [s7GateCreateDel, s7GateUpdDel, s7GateSubDel, s7GateDelDel].map((r) => `${r.code}:${r.message || ''}`).join(' | '))

// ---------- ⑨ 乐观锁并发 1009 ----------
const s7ConcBody = (name) => ({
  taskNo: s7No2, name, ownerName: '乙', taskType: 'DAILY', priority: 'P3',
  planStart: dOff(0), planEnd: dOff(10), remark: 'conc'
})
const [s7C1, s7C2] = await Promise.all([
  api('PUT', `/task/tasks/${s7Id2}`, s7ConcBody(`${tag}并发A`)),
  api('PUT', `/task/tasks/${s7Id2}`, s7ConcBody(`${tag}并发B`))
])
const s7ConcCodes = [s7C1.code, s7C2.code].sort((a, b) => a - b)
const s7ConcVo = (await api('GET', `/task/tasks/${s7Id2}`)).data || {}
const s7ConcWinName = s7C1.code === 0 ? `${tag}并发A` : `${tag}并发B`
const s7ConcLose = s7C1.code === 0 ? s7C2 : s7C1
ok('S7 并发两次 PUT 编辑同一任务：一个成功一个 1009，库内为胜方值',
  s7ConcCodes[0] === 0 && s7ConcCodes[1] === 1009
  && s7ConcVo.name === s7ConcWinName && /任务已被他人修改/.test(s7ConcLose.message || ''),
  `codes=${s7C1.code}/${s7C2.code} name=${s7ConcVo.name} msg=${s7ConcLose.message || ''}`)

const s7ConcNo = `RW-CONC-${TAG}`
const s7ConcCreates = await Promise.all([0, 1, 2, 3].map((i) => api('POST', '/task/tasks', {
  name: `${tag}并发编号${i}`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(5), taskNo: s7ConcNo
})))
for (const r of s7ConcCreates) if (r.code === 0) track(r.data)
const s7ConcCreateCodes = s7ConcCreates.map((r) => r.code).sort((a, b) => a - b)
const s7ConcCreateBad = s7ConcCreates.filter((r) => r.code !== 0)
const s7ConcSearch = (await api('GET',
  `/task/tasks?keyword=${encodeURIComponent(s7ConcNo)}&page=1&size=20`)).data?.list || []
ok('S7 并发 4 次同 taskNo 创建：仅 1 成功、3 个 1009 且文案不含 SQL/索引',
  s7ConcCreateCodes[0] === 0 && s7ConcCreateCodes.slice(1).every((c) => c === 1009)
  && s7ConcSearch.length === 1
  && s7ConcCreateBad.every((r) => !/SQL|Exception|H2|PRIMARY|UK_|INDEX|constraint|Duplicate|主键|唯一索引/i.test(r.message || '')),
  `codes=${s7ConcCreates.map((r) => r.code).join('/')} found=${s7ConcSearch.length} msg=${s7ConcCreateBad[0]?.message || ''}`)

// ---------- ⑧ 数据范围 SELF / DEPT 与交付物越权 ----------
const s7SelfRoleId = await createTempRole(`SMKSELF${digits}`, `${tag}-SELF角色`, [
  'task.tasks:view', 'task.tasks:write', 'task.deliverables:view', 'task.deliverables:write'
], 'SELF')
const s7Su1 = await createTempUser(`smkslf_${digits}_1`, `${tag}-SELF用户1`, [s7SelfRoleId])
const s7Su2 = await createTempUser(`smkslf_${digits}_2`, `${tag}-SELF用户2`, [s7SelfRoleId])
ok('S7 SELF 临时角色/用户创建并登录成功',
  s7SelfRoleId > 0 && !!s7Su1.token && !!s7Su2.token,
  `role=${s7SelfRoleId} u1=${s7Su1.id} u2=${s7Su2.id}`)

const s7ScopeAdmin = await mkTask({
  name: `${tag}范围管理员任务`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(30),
  deliverables: [{ name: '管理员交付物', deliverableType: 'REPORT', requiredFlag: 0 }]
})
const s7IdScopeAdmin = num(s7ScopeAdmin.data)
const s7ScopeAdmDel = (((await api('GET', `/task/tasks/${s7IdScopeAdmin}`)).data || {}).deliverables || [])[0]
const s7ScopeAdmSub = await submitDeliverable(s7ScopeAdmDel.id, PNG, 'scope-admin.png')
ok('S7 管理员范围基准任务与交付物已上传',
  s7ScopeAdmin.code === 0 && s7ScopeAdmSub.code === 0, `${s7ScopeAdmin.code}/${s7ScopeAdmSub.code}`)

const s7U1Create = await apiAs('POST', '/task/tasks', {
  name: `${tag}SELF用户1任务`, ownerName: 'SELF一', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(30)
}, s7Su1.token)
const s7IdU1Task = num(s7U1Create.data)
ok('S7 SELF 用户1 可新建自己的任务', s7U1Create.code === 0 && s7IdU1Task > 0,
  `${s7U1Create.code} ${s7U1Create.message || ''}`)

const s7U1List = await apiAs('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&page=1&size=100`, undefined, s7Su1.token)
const s7U1ListIds = (s7U1List.data?.list || []).map((x) => num(x.id))
ok('S7 SELF 用户1 列表仅见自己创建的任务',
  s7U1List.code === 0 && s7U1ListIds.length === 1 && s7U1ListIds[0] === s7IdU1Task,
  `ids=${s7U1ListIds.join(',')}`)
const s7U1GetAdmin = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}`, undefined, s7Su1.token)
const s7U1AdminDels = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}/deliverables`, undefined, s7Su1.token)
ok('S7 SELF 用户1 读他人任务详情/交付物列表返回 1008',
  s7U1GetAdmin.code === 1008 && s7U1AdminDels.code === 1008,
  `${s7U1GetAdmin.code}/${s7U1AdminDels.code}`)
const s7U1Dl = await apiAs('GET', `/task/deliverables/${s7ScopeAdmDel.id}/download`, undefined, s7Su1.token)
const s7U1Pv = await apiAs('GET', `/task/deliverables/${s7ScopeAdmDel.id}/preview`, undefined, s7Su1.token)
const s7U1Upd = await apiAs('PUT', `/task/deliverables/${s7ScopeAdmDel.id}`, {
  name: '越权改他人交付物', deliverableType: 'REPORT', requiredFlag: 0
}, s7Su1.token)
const s7U1Mp = await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, s7Su1.token)
const s7U1Del = await apiAs('DELETE', `/task/deliverables/${s7ScopeAdmDel.id}`, undefined, s7Su1.token)
const s7U1Sub = await apiAs('POST', `/task/deliverables/${s7ScopeAdmDel.id}/submit`, pngForm('hack.png'), s7Su1.token)
ok('S7 SELF 用户1 下载/预览/修改/重提/删除他人交付物全部 1008（管理态下也不能越权）',
  s7U1Mp.code === 0 && [s7U1Dl, s7U1Pv, s7U1Upd, s7U1Del, s7U1Sub].every((r) => r.code === 1008),
  [s7U1Dl, s7U1Pv, s7U1Upd, s7U1Del, s7U1Sub].map((r) => r.code).join(','))

const s7U2List = await apiAs('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&page=1&size=100`, undefined, s7Su2.token)
const s7U2Dash = await apiAs('GET', '/task/dashboard', undefined, s7Su2.token)
const s7U2Get = await apiAs('GET', `/task/tasks/${s7IdU1Task}`, undefined, s7Su2.token)
ok('S7 SELF 用户2 看不到用户1 的任务（列表 0 / 看板 0 / 详情 1008）',
  s7U2List.code === 0 && num(s7U2List.data?.total) === 0
  && s7U2Dash.code === 0 && num(s7U2Dash.data?.total) === 0 && s7U2Get.code === 1008,
  `list=${s7U2List.data?.total} dash=${s7U2Dash.data?.total} get=${s7U2Get.code}`)
const s7U1Dash = await apiAs('GET', '/task/dashboard', undefined, s7Su1.token)
const s7U1Exp = await apiAs('GET', '/task/tasks/expiring?days=3650', undefined, s7Su1.token)
const s7U1ExpIds = (s7U1Exp.data || []).map((x) => num(x.id))
ok('S7 SELF 用户1 看板/到期清单仅统计自己任务',
  s7U1Dash.code === 0 && num(s7U1Dash.data?.total) === 1
  && s7U1Exp.code === 0 && s7U1ExpIds.includes(s7IdU1Task) && !s7U1ExpIds.includes(s7IdScopeAdmin),
  `dash=${s7U1Dash.data?.total} expHasOwn=${s7U1ExpIds.includes(s7IdU1Task)} expHasAdmin=${s7U1ExpIds.includes(s7IdScopeAdmin)}`)

const s7D1 = await api('POST', '/system/depts', {
  parentId: rootDeptId, name: `${tag}-部门1`, code: `SMKD1${digits}`, sortNo: 99
})
const s7Dept1 = num(s7D1.data)
if (s7D1.code === 0) createdDepts.push(s7Dept1)
const s7D2 = await api('POST', '/system/depts', {
  parentId: s7Dept1, name: `${tag}-部门1子`, code: `SMKD2${digits}`, sortNo: 99
})
const s7Dept2 = num(s7D2.data)
if (s7D2.code === 0) createdDepts.push(s7Dept2)
const s7D3 = await api('POST', '/system/depts', {
  parentId: rootDeptId, name: `${tag}-部门2`, code: `SMKD3${digits}`, sortNo: 99
})
const s7Dept3 = num(s7D3.data)
if (s7D3.code === 0) createdDepts.push(s7Dept3)
ok('S7 临时部门（父/子/兄弟）创建成功',
  [s7D1, s7D2, s7D3].every((r) => r.code === 0), `${s7D1.code}/${s7D2.code}/${s7D3.code}`)

const s7DeptRoleId = await createTempRole(`SMKDEP${digits}`, `${tag}-DEPT角色`, [
  'task.tasks:view', 'task.tasks:write', 'task.deliverables:view'
], 'DEPT')
const s7Ud1 = await createTempUser(`smkdp_${digits}_1`, `${tag}-部门用户1`, [s7DeptRoleId], s7Dept1)
const s7Ud2 = await createTempUser(`smkdp_${digits}_2`, `${tag}-部门用户2`, [s7DeptRoleId], s7Dept2)
const s7Ud3 = await createTempUser(`smkdp_${digits}_3`, `${tag}-部门用户3`, [s7DeptRoleId], s7Dept3)
ok('S7 DEPT 临时角色/用户（挂父部门、子部门、兄弟部门）创建并登录',
  s7DeptRoleId > 0 && !!s7Ud1.token && !!s7Ud2.token && !!s7Ud3.token,
  `role=${s7DeptRoleId} u=${s7Ud1.id}/${s7Ud2.id}/${s7Ud3.id}`)
const s7MkDeptTask = async (u, suffix) => {
  const r = await apiAs('POST', '/task/tasks', {
    name: `${tag}部门任务${suffix}`, ownerName: `部门${suffix}`, taskType: 'DAILY', priority: 'P2',
    planStart: dOff(0), planEnd: dOff(30)
  }, u.token)
  return { code: r.code, id: num(r.data) }
}
const s7Td1 = await s7MkDeptTask(s7Ud1, '1')
const s7Td2 = await s7MkDeptTask(s7Ud2, '2')
const s7Td3 = await s7MkDeptTask(s7Ud3, '3')
ok('S7 三个部门用户各自新建任务成功',
  [s7Td1, s7Td2, s7Td3].every((x) => x.code === 0 && x.id > 0),
  `${s7Td1.code}/${s7Td2.code}/${s7Td3.code}`)
const s7DeptListIds = async (u) => ((await apiAs('GET',
  `/task/tasks?keyword=${encodeURIComponent(tag)}&page=1&size=100`, undefined, u.token)).data?.list || []).map((x) => num(x.id))
const s7D1Ids = await s7DeptListIds(s7Ud1)
const s7D2Ids = await s7DeptListIds(s7Ud2)
const s7D3Ids = await s7DeptListIds(s7Ud3)
ok('S7 DEPT 父部门用户可见本部门+子部门数据，不含兄弟部门/他人任务',
  s7D1Ids.includes(s7Td1.id) && s7D1Ids.includes(s7Td2.id)
  && !s7D1Ids.includes(s7Td3.id) && !s7D1Ids.includes(s7IdScopeAdmin) && !s7D1Ids.includes(s7IdU1Task),
  `d1=${s7D1Ids.join(',')}`)
ok('S7 DEPT 子部门用户仅见本部门数据，不含父部门/兄弟部门',
  s7D2Ids.length === 1 && s7D2Ids[0] === s7Td2.id && !s7D2Ids.includes(s7Td1.id) && !s7D2Ids.includes(s7Td3.id),
  `d2=${s7D2Ids.join(',')}`)
ok('S7 DEPT 兄弟部门用户仅见本部门数据',
  s7D3Ids.length === 1 && s7D3Ids[0] === s7Td3.id, `d3=${s7D3Ids.join(',')}`)
const s7D1GetD2 = await apiAs('GET', `/task/tasks/${s7Td2.id}`, undefined, s7Ud1.token)
const s7D1GetD3 = await apiAs('GET', `/task/tasks/${s7Td3.id}`, undefined, s7Ud1.token)
const s7D1GetAdmin = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}`, undefined, s7Ud1.token)
const s7D1AdminDels = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}/deliverables`, undefined, s7Ud1.token)
ok('S7 DEPT 父部门用户读子部门任务成功、读兄弟部门/管理员任务及交付物 1008',
  s7D1GetD2.code === 0 && s7D1GetD3.code === 1008 && s7D1GetAdmin.code === 1008 && s7D1AdminDels.code === 1008,
  `${s7D1GetD2.code}/${s7D1GetD3.code}/${s7D1GetAdmin.code}/${s7D1AdminDels.code}`)

// ---------- ① 未登录 / 只读角色权限拦截 ----------
const s7RoRoleId = await createTempRole(`SMKRO${digits}`, `${tag}-只读角色`, [
  'task.tasks:view', 'task.deliverables:view'
], 'ALL')
const s7Ro = await createTempUser(`smkro_${digits}`, `${tag}-只读用户`, [s7RoRoleId])
const s7RoMp = await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, s7Ro.token)
const s7RoList = await apiAs('GET', `/task/tasks?keyword=${encodeURIComponent(tag)}&page=1&size=100`, undefined, s7Ro.token)
const s7RoGet = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}`, undefined, s7Ro.token)
const s7RoDels = await apiAs('GET', `/task/tasks/${s7IdScopeAdmin}/deliverables`, undefined, s7Ro.token)
const s7RoDl = await rawAs('GET', `/task/deliverables/${s7ScopeAdmDel.id}/download`, s7Ro.token)
ok('S7 只读角色可读任务列表/详情/交付物列表并可下载交付物',
  s7RoRoleId > 0 && s7RoMp.code === 0 && s7RoList.code === 0 && s7RoGet.code === 0
  && s7RoDels.code === 0 && s7RoDl.status === 200 && Buffer.compare(s7RoDl.buf, PNG) === 0,
  `list=${s7RoList.code} get=${s7RoGet.code} dels=${s7RoDels.code} dl=${s7RoDl.status}/${s7RoDl.buf.length}`)

const s7RoTaskWrite = await Promise.all([
  apiAs('POST', '/task/tasks', { name: `${tag}越权新建`, ownerName: '甲', planEnd: dOff(3) }, s7Ro.token),
  apiAs('PUT', `/task/tasks/${s7IdScopeAdmin}`, { name: '越权改', ownerName: '甲', planEnd: dOff(3) }, s7Ro.token),
  apiAs('DELETE', `/task/tasks/${s7IdScopeAdmin}`, undefined, s7Ro.token),
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/start`, undefined, s7Ro.token),
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/progress`, { progress: 1 }, s7Ro.token),
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/progress-rollback`, { progress: 0, reason: 'x' }, s7Ro.token),
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/complete`, undefined, s7Ro.token),
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/cancel?reason=x`, undefined, s7Ro.token),
  apiAs('POST', '/task/tasks/import', pngForm('ro.png'), s7Ro.token)
])
ok('S7 只读角色任务写接口（新建/编辑/删除/开始/上报/回退/完成/取消/导入）全部 1006',
  s7RoTaskWrite.every((r) => r.code === 1006),
  s7RoTaskWrite.map((r) => r.code).join(','))
const s7RoDelWrite = await Promise.all([
  apiAs('POST', `/task/tasks/${s7IdScopeAdmin}/deliverables`, { name: '越权交付物' }, s7Ro.token),
  apiAs('PUT', `/task/deliverables/${s7ScopeAdmDel.id}`, { name: '越权改交付物' }, s7Ro.token),
  apiAs('DELETE', `/task/deliverables/${s7ScopeAdmDel.id}`, undefined, s7Ro.token),
  apiAs('POST', `/task/deliverables/${s7ScopeAdmDel.id}/submit`, pngForm('ro-sub.png'), s7Ro.token),
  apiAs('POST', `/task/deliverables/${s7ScopeAdmDel.id}/accept`, undefined, s7Ro.token),
  apiAs('POST', `/task/deliverables/${s7ScopeAdmDel.id}/reject`, undefined, s7Ro.token)
])
ok('S7 只读角色交付物写接口（新增/编辑/删除/提交/验收/驳回）全部 1006',
  s7RoDelWrite.every((r) => r.code === 1006),
  s7RoDelWrite.map((r) => r.code).join(','))
const s7RoExp = await rawTextAs(`/task/tasks/export?keyword=${encodeURIComponent(tag)}`, s7Ro.token)
const s7RoTpl = await rawTextAs('/task/tasks/template', s7Ro.token)
const s7RoExpCode = (() => { try { return JSON.parse(s7RoExp.text).code } catch (e) { return 'non-json' } })()
const s7RoTplCode = (() => { try { return JSON.parse(s7RoTpl.text).code } catch (e) { return 'non-json' } })()
ok('S7 只读角色导出/模板接口返回 1006',
  s7RoExpCode === 1006 && s7RoTplCode === 1006, `export=${s7RoExpCode} template=${s7RoTplCode}`)
const s7NoTokenRes = await fetch(BASE + '/task/tasks')
const s7NoTokenJson = await s7NoTokenRes.json().catch(() => ({}))
ok('S7 未登录访问任务接口返回 1005', s7NoTokenJson.code === 1005, `code=${s7NoTokenJson.code}`)

// ---------- ⑤ 管理密码门禁 1002（退出管理态后） ----------
const s7Logout = await api('POST', '/system/manage-auth/logout')
const s7NoMpRb = await api('POST', `/task/tasks/${s7IdFlow}/progress-rollback`, { progress: 5, reason: 'x' })
const s7NoMpDelTask = await api('DELETE', `/task/tasks/${s7Id2}`)
const s7NoMpCancel = await api('POST', `/task/tasks/${s7Id2}/cancel?reason=x`)
const s7NoMpDelDeliv = await api('DELETE', `/task/deliverables/${s7DelA.id}`)
const s7NoMpImport = await importXlsx(tpl.buf, false)
ok('S7 无管理态：回退/删任务/取消/删交付物/导入均返回 1002',
  s7Logout.code === 0
  && [s7NoMpRb, s7NoMpDelTask, s7NoMpCancel, s7NoMpDelDeliv, s7NoMpImport].every((r) => r.code === 1002),
  [s7NoMpRb, s7NoMpDelTask, s7NoMpCancel, s7NoMpDelDeliv, s7NoMpImport].map((r) => r.code).join(','))
const s7ReMp = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('S7 重新验证管理密码成功', s7ReMp.code === 0, `${s7ReMp.code}`)

// ---------- ⑦ 归档 objectId/versionNo 与导出归档 ----------
const s7ArcT = await mkTask({
  name: `${tag}归档版本`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(10), remark: 'arc'
})
const s7IdArc = num(s7ArcT.data)
const s7ArcUpd = await api('PUT', `/task/tasks/${s7IdArc}`, {
  name: `${tag}归档版本改`, ownerName: '甲', taskType: 'DAILY', priority: 'P2',
  planStart: dOff(0), planEnd: dOff(12), remark: 'arc2'
})
const s7ArcStart = await api('POST', `/task/tasks/${s7IdArc}/start`)
const s7ArcProg = await api('POST', `/task/tasks/${s7IdArc}/progress`, { progress: 20, reportDate: today, note: 'arc-prog' })
const s7ArcList = ((await api('GET',
  `/system/archives?module=task&objectType=tsk_task&objectId=${s7IdArc}&page=1&size=100`)).data?.list || [])
const s7ArcSorted = [...s7ArcList].sort((a, b) => num(a.versionNo) - num(b.versionNo))
const s7ArcVersions = s7ArcSorted.map((a) => num(a.versionNo))
const s7ArcTriggers = s7ArcSorted.map((a) => a.triggerType)
ok('S7 任务归档按 objectId 归属且版本号 1..N 连续递增、trigger 对齐',
  s7ArcT.code === 0 && s7ArcUpd.code === 0 && s7ArcStart.code === 0 && s7ArcProg.code === 0
  && s7ArcList.length === 4 && s7ArcList.every((a) => num(a.objectId) === s7IdArc)
  && JSON.stringify(s7ArcVersions) === JSON.stringify([1, 2, 3, 4])
  && JSON.stringify(s7ArcTriggers) === JSON.stringify(['create', 'update', 'start', 'progress']),
  `n=${s7ArcList.length} v=${s7ArcVersions.join(',')} t=${s7ArcTriggers.join(',')}`)
const s7ArcOne = s7ArcSorted[s7ArcSorted.length - 1]
const s7ArcDl = s7ArcOne ? await api('GET', `/system/archives/${s7ArcOne.id}/download`, undefined, true)
  : { status: 0, buf: Buffer.alloc(0) }
ok('S7 任务归档文件可下载为 xlsx（PK 头）',
  s7ArcDl.status === 200 && s7ArcDl.buf[0] === 0x50,
  `${s7ArcDl.status} ${s7ArcDl.buf.length} bytes`)

const s7ExpListBefore = ((await api('GET',
  '/system/archives?module=task&objectType=tsk_task_export&objectId=0&page=1&size=200')).data?.list || [])
const s7ExpMaxBefore = s7ExpListBefore.reduce((m, a) => Math.max(m, num(a.versionNo) || 0), 0)
const s7ExpRaw = await api('GET', `/task/tasks/export?keyword=${encodeURIComponent(tag)}`, undefined, true)
ok('S7 导出台账响应 xlsx（PK 头）',
  s7ExpRaw.status === 200 && s7ExpRaw.buf[0] === 0x50, `${s7ExpRaw.status} ${s7ExpRaw.buf.length} bytes`)
let s7ExpNew = null
for (let i = 0; i < 10 && !s7ExpNew; i++) {
  const arcs = ((await api('GET',
    '/system/archives?module=task&objectType=tsk_task_export&objectId=0&page=1&size=200')).data?.list || [])
  s7ExpNew = arcs.find((a) => a.triggerType === 'export' && num(a.versionNo) === s7ExpMaxBefore + 1)
  if (!s7ExpNew) await sleep(150)
}
ok('S7 导出归档 objectType=tsk_task_export/objectId=0 且 versionNo 按最大版本 +1 递增',
  !!s7ExpNew && num(s7ExpNew.objectId) === 0 && num(s7ExpNew.versionNo) === s7ExpMaxBefore + 1,
  `beforeMax=${s7ExpMaxBefore} after=${s7ExpNew?.versionNo}`)

// ---------- ⑩ 审计动作与快照 ----------
const s7AuditList = (await api('GET', '/system/audit-logs?module=task&page=1&size=1000')).data?.list || []
const s7AuditActs = new Set(s7AuditList.map((a) => a.action))
const s7NeedActs = ['create', 'update', 'delete', 'start', 'report_progress', 'rollback_progress',
  'complete', 'cancel', 'export', 'download_template', 'import',
  'create_deliverable', 'update_deliverable', 'delete_deliverable',
  'submit_deliverable', 'accept_deliverable', 'reject_deliverable']
const s7MissActs = s7NeedActs.filter((a) => !s7AuditActs.has(a))
ok('S7 审计动作覆盖任务与交付物全部写操作', s7MissActs.length === 0, s7MissActs.join(',') || '全部命中')
const s7ProgAudit = s7AuditList.find((a) => a.action === 'report_progress' && num(a.targetId) === s7IdFlow)
ok('S7 进度上报审计 targetId=任务 id 且 after 含 progress/status 快照',
  !!s7ProgAudit && /"progress":30/.test(s7ProgAudit.afterJson || '')
  && /"status":"DOING"/.test(s7ProgAudit.afterJson || '')
  && /"taskNo"/.test(s7ProgAudit.afterJson || ''),
  `after=${(s7ProgAudit?.afterJson || '').slice(0, 120)}`)
const s7RbAudit = s7AuditList.find((a) => a.action === 'rollback_progress' && num(a.targetId) === s7IdFlow)
ok('S7 进度回退审计 after 含回退后 progress=10',
  !!s7RbAudit && /"progress":10/.test(s7RbAudit.afterJson || ''),
  `after=${(s7RbAudit?.afterJson || '').slice(0, 120)}`)
const s7DelAudit = s7AuditList.find((a) => a.action === 'delete_deliverable' && num(a.targetId) === s7DelBId)
ok('S7 删除交付物审计 targetId=交付物 id 且 before 含名称快照',
  !!s7DelAudit && /驳回后可改/.test(s7DelAudit.beforeJson || ''),
  `target=${s7DelAudit?.targetId} before=${(s7DelAudit?.beforeJson || '').slice(0, 100)}`)
const s7DelTaskAudit = s7AuditList.find((a) => a.action === 'delete' && num(a.targetId) === s7IdCrudDelTask)
ok('S7 删除任务审计 targetId=任务 id 且 before 含任务名',
  !!s7DelTaskAudit && /待删CRUD/.test(s7DelTaskAudit.beforeJson || ''),
  `target=${s7DelTaskAudit?.targetId}`)
} catch (e) {
  console.error('脚本执行异常：', e)
  ok('脚本执行未抛异常', false, e && e.stack ? e.stack.split('\n')[0] : String(e))
} finally {
  const clean = await cleanupAll()
  ok('S7 清理临时角色/用户/部门成功', clean.ok, clean.issues.join(' | '))
  const remain = await findTasks()
  ok('脚本清理：本脚本创建的任务无存活残留', remain.length === 0, `remain=${remain.length}`)
  const smkAlive = await findTasks('[SMK]')
  ok('S7 自清后任务库无 [SMK] 存活残留', smkAlive.length === 0, `alive=${smkAlive.length}`)
}

// ---------- 汇总 ----------
const failed = results.filter((r) => !r.pass)
console.log(`\n==== ${results.length - failed.length}/${results.length} 通过 ====`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(` - ${f.name} ${f.extra}`))
  process.exit(1)
}
