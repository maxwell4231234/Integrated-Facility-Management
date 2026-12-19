// 任务管理模块接口回归脚本（按模块优化清单分阶段补齐断言）
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-task.mjs
// 可覆盖：PM_API / PM_USER / PM_PWD / PM_MANAGE_PWD
//
// 脚本自带唯一后缀，自建自清，不依赖库中是否已有演示数据。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const num = (v) => Number(v)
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

const TAG = `SMK${String(Date.now()).slice(-6)}`
const tag = `[${TAG}]`
const trackedIds = []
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

// ---------- 登录与权限 ----------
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

// ---------- 收尾清理 ----------
const leftovers = await findTasks()
for (const t of leftovers) {
  await api('DELETE', `/task/tasks/${t.id}`)
}
const remain = await findTasks()
ok('脚本清理：本脚本创建的任务无存活残留', remain.length === 0, `remain=${remain.length}`)

// ---------- 汇总 ----------
const failed = results.filter((r) => !r.pass)
console.log(`\n==== ${results.length - failed.length}/${results.length} 通过 ====`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(` - ${f.name} ${f.extra}`))
  process.exit(1)
}
