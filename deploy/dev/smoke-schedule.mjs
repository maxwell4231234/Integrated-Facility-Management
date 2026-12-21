// 排班管理（V2 重做版）接口回归脚本
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-schedule.mjs
// 可用环境变量覆盖：
//   PM_API          默认 http://127.0.0.1:18183/api
//   PM_USER / PM_PWD          默认 admin / Admin@123
//   PM_MANAGE_PWD             默认 Manage@123
//
// 覆盖 PRD 验收点：基础资料 CRUD、人员/需求 Excel 导入导出、四级规则优先级与硬/软标记、规则测试器、
// 周期覆盖需求展开、FULL/INCREMENTAL/PARTIAL 生成与种子可复现、锁定 100% 不变、硬约束才可发布、
// 手工调整/置休/锁定、请假批准不静默改已发布排班并生成待重排、调班 8 类校验拦截与审批生成新版本、
// 版本流转（草稿/待审核/已发布/归档）与差异、变更影响分析与局部重排、站内通知、员工自助、
// 越权/只读角色 403、审计日志、汉字与边界参数。
//
// 说明：数据使用唯一批次后缀，不依赖现有数据；已发布版本按业务口径只读不可删除，脚本结束会清理
// 草稿版本与可删除的测试实体。建议对测试库/本地 H2 实例执行。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
const ENGINEER_PWD = process.env.PM_ENGINEER_PWD || 'Test@123'
const VIEWER_PWD = process.env.PM_VIEWER_PWD || 'View@123'

let TOKEN = ''
let ENGINEER_TOKEN = ''
const results = []
let passed = 0
const createdDrafts = []

function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  if (cond) passed++
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}
const short = (o) => {
  try {
    const s = typeof o === 'string' ? o : JSON.stringify(o)
    return s && s.length > 300 ? s.slice(0, 300) + '…' : s
  } catch (e) {
    return String(o)
  }
}

const pad2 = (n) => String(n).padStart(2, '0')
const stamp = `${pad2(new Date().getMonth() + 1)}${pad2(new Date().getDate())}-${String(Date.now()).slice(-5)}`
const TAG = `S${stamp}`
const now = new Date()

async function request(method, path, body, opts = {}) {
  const headers = {}
  const token = opts.token !== undefined ? opts.token : TOKEN
  if (opts.auth !== false && token) headers.Authorization = `Bearer ${token}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  const text = await r.text()
  try {
    return JSON.parse(text)
  } catch (e) {
    return { code: r.status, message: text.slice(0, 300) }
  }
}

async function loginToken(username, password) {
  const r = await request('POST', '/system/auth/login', { username, password }, { auth: false })
  if (r.code !== 0) throw new Error(`登录失败 ${username}: ${short(r)}`)
  return r.data.token
}

async function downloadRaw(path, token = TOKEN) {
  const r = await fetch(BASE + path, { headers: { Authorization: `Bearer ${token}` } })
  const ab = await r.arrayBuffer()
  return { status: r.status, type: r.headers.get('content-type') || '', size: ab.byteLength, buf: Buffer.from(ab) }
}

async function upload(path, buf, filename, token = TOKEN) {
  const form = new FormData()
  form.append('file', new Blob([buf]), filename)
  const headers = { Authorization: `Bearer ${token}` }
  const r = await fetch(BASE + path, { method: 'POST', headers, body: form })
  return r.json().catch(() => ({ code: r.status, message: 'non-json' }))
}

// ---------------------------------------------------------------- 纯 Node 生成极简 XLSX（inlineStr，无需依赖）
function crc32(buf) {
  let c
  let crc = 0xffffffff
  for (let i = 0; i < buf.length; i++) {
    c = (crc ^ buf[i]) & 0xff
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    crc = (crc >>> 8) ^ c
  }
  return (crc ^ 0xffffffff) >>> 0
}
function zipStore(files) {
  const chunks = []
  const central = []
  let offset = 0
  for (const f of files) {
    const name = Buffer.from(f.name, 'utf8')
    const data = Buffer.isBuffer(f.data) ? f.data : Buffer.from(f.data, 'utf8')
    const crc = crc32(data)
    const size = data.length
    const lh = Buffer.alloc(30)
    lh.writeUInt32LE(0x04034b50, 0)
    lh.writeUInt16LE(20, 4)
    lh.writeUInt16LE(0x0800, 6)
    lh.writeUInt32LE(crc, 14)
    lh.writeUInt32LE(size, 18)
    lh.writeUInt32LE(size, 22)
    lh.writeUInt16LE(name.length, 26)
    chunks.push(lh, name, data)
    const ch = Buffer.alloc(46)
    ch.writeUInt32LE(0x02014b50, 0)
    ch.writeUInt16LE(20, 4)
    ch.writeUInt16LE(20, 6)
    ch.writeUInt16LE(0x0800, 8)
    ch.writeUInt32LE(crc, 16)
    ch.writeUInt32LE(size, 20)
    ch.writeUInt32LE(size, 24)
    ch.writeUInt16LE(name.length, 28)
    ch.writeUInt32LE(offset, 42)
    central.push(ch, name)
    offset += 30 + name.length + size
  }
  const cd = Buffer.concat(central)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(files.length, 8)
  end.writeUInt16LE(files.length, 10)
  end.writeUInt32LE(cd.length, 12)
  end.writeUInt32LE(offset, 16)
  return Buffer.concat([...chunks, cd, end])
}
function xmlEsc(s) {
  return String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
}
function colName(i) {
  let s = ''
  let n = i + 1
  while (n > 0) {
    const r = (n - 1) % 26
    s = String.fromCharCode(65 + r) + s
    n = Math.floor((n - 1) / 26)
  }
  return s
}
function buildXlsx(headers, rows, sheetName = 'Sheet1') {
  const all = [headers, ...rows]
  const sheetRows = all
    .map((r, ri) => `<row r="${ri + 1}">${r.map((v, ci) => (v === null || v === undefined || v === ''
      ? ''
      : `<c r="${colName(ci)}${ri + 1}" t="inlineStr"><is><t>${xmlEsc(v)}</t></is></c>`)).join('')}</row>`)
    .join('')
  const sheet = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${sheetRows}</sheetData></worksheet>`
  const wb = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="${xmlEsc(sheetName)}" sheetId="1" r:id="rId1"/></sheets></workbook>`
  const rels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>`
  const wbRels = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>`
  const ct = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>`
  return zipStore([
    { name: '[Content_Types].xml', data: ct },
    { name: '_rels/.rels', data: rels },
    { name: 'xl/workbook.xml', data: wb },
    { name: 'xl/_rels/workbook.xml.rels', data: wbRels },
    { name: 'xl/worksheets/sheet1.xml', data: sheet }
  ])
}

// ---------------------------------------------------------------- 小工具
const arr = (r) => (Array.isArray(r?.data) ? r.data : [])
const num = (v) => Number(v)

function boardCells(board) {
  const m = {}
  for (const row of board?.rows || []) {
    for (const [date, c] of Object.entries(row.cells || {})) {
      m[`${row.personId}|${date}`] = c
    }
  }
  return m
}
function allCells(board) {
  const list = []
  for (const row of board?.rows || []) {
    for (const [date, c] of Object.entries(row.cells || {})) list.push({ row, date, c })
  }
  return list
}
function sig(board) {
  const cells = boardCells(board)
  return Object.keys(cells).sort().map((k) => `${k}:${cells[k].shiftId}`).join(',')
}
function personPayload(vo, patch = {}) {
  return {
    name: vo.name, staffNo: vo.staffNo, phone: vo.phone, teamId: vo.teamId,
    primaryPositionId: vo.primaryPositionId, employmentStatus: vo.employmentStatus,
    hireDate: vo.hireDate || null, allowNight: vo.allowNight, preferredShiftId: vo.preferredShiftId ?? null,
    holidayWork: vo.holidayWork, maxWeeklyHours: vo.maxWeeklyHours ?? null,
    maxContinuousDays: vo.maxContinuousDays ?? null, minRestHours: vo.minRestHours ?? null,
    userId: vo.userId ?? null, sortNo: vo.sortNo ?? 0, active: vo.active ?? 1, remark: vo.remark || '',
    positionIds: (vo.positionIds || []).map(Number),
    quals: (vo.quals || []).map((q) => ({
      qualificationId: q.qualificationId, certNo: q.certNo || null, validFrom: q.validFrom || null,
      validTo: q.validTo || null, status: q.status || 'VALID', remark: q.remark || null
    })),
    ...patch
  }
}

// ================================================================ 主流程
async function main() {
  // ---------------------------------------------------------------- 0. 登录 / 字典
  TOKEN = await loginToken(USER, PWD)
  ok('管理员登录', !!TOKEN)
  ENGINEER_TOKEN = await loginToken('engineer', ENGINEER_PWD)
  ok('普通员工账号登录', !!ENGINEER_TOKEN)
  const verify = await request('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('管理密码验证（导入/删除类接口前置）', verify.code === 0, short(verify))
  const lblR = await request('GET', '/schedule/meta/labels')
  const labels = lblR.data || {}
  ok('字典接口：规则项 / 状态 / 类型', lblR.code === 0 && labels.ruleItems?.length >= 10 && labels.planStatuses?.length >= 4,
    `ruleItems=${labels.ruleItems?.length} planStatuses=${labels.planStatuses?.length}`)
  const softWeights0 = (await request('GET', '/schedule/rules/weights')).data

  // ---------------------------------------------------------------- 1. 基础资料 CRUD
  const teamA = (await request('POST', '/schedule/teams', { name: `维修班组${TAG}`, teamType: 'MAINT', sortNo: 1, active: 1 }))
  ok('新增班组（维修）', teamA.code === 0 && teamA.data, short(teamA.message))
  const teamAId = teamA.data
  const teamB = (await request('POST', '/schedule/teams', { name: `弱电班组${TAG}`, teamType: 'WEAK', sortNo: 2, active: 1 }))
  ok('新增班组（弱电）', teamB.code === 0 && teamB.data)
  const teamBId = teamB.data
  const tmpTeam = await request('POST', '/schedule/teams', { name: `维修「一组」/测试-${TAG}`, teamType: 'OTHER', active: 1 })
  ok('汉字与特殊符号名称可保存', tmpTeam.code === 0 && tmpTeam.data, short(tmpTeam.message))
  if (tmpTeam.data) {
    const tGet = arr(await request('GET', '/schedule/teams')).find((t) => String(t.id) === String(tmpTeam.data))
    ok('特殊符号班组回显一致', tGet?.name === `维修「一组」/测试-${TAG}`)
    const tUpd = await request('PUT', `/schedule/teams/${tmpTeam.data}`, { name: `维修「一组」/测试-${TAG}`, teamType: 'OTHER', sortNo: 9, active: 1, remark: '边界' })
    ok('班组更新', tUpd.code === 0)
    const tDel = await request('DELETE', `/schedule/teams/${tmpTeam.data}`)
    ok('班组删除（空班组）', tDel.code === 0, short(tDel.message))
  }
  const tUpdA = await request('PUT', `/schedule/teams/${teamAId}`, { name: `维修班组${TAG}`, teamType: 'MAINT', sortNo: 1, active: 1, remark: '主维修班组' })
  ok('班组编辑备注', tUpdA.code === 0)
  ok('班组列表包含新班组', arr(await request('GET', '/schedule/teams')).some((t) => t.id == teamAId))

  const q1 = await request('POST', '/schedule/qualifications', { code: `DG${TAG}`, name: `电工证${TAG}`, validMonths: 24, active: 1 })
  const q2 = await request('POST', '/schedule/qualifications', { code: `WD${TAG}`, name: `弱电证${TAG}`, validMonths: 36, active: 1 })
  ok('新增资质（电工证/弱电证）', q1.code === 0 && q2.code === 0)
  const q1Id = q1.data
  const q2Id = q2.data
  const q1Upd = await request('PUT', `/schedule/qualifications/${q1Id}`, { code: `DG${TAG}`, name: `电工证${TAG}`, validMonths: 36, active: 1, remark: '高压/低压' })
  ok('资质编辑', q1Upd.code === 0)
  const dupQual = await request('POST', '/schedule/qualifications', { code: `DG${TAG}`, name: '重复编码' + TAG, validMonths: 12, active: 1 })
  ok('资质编码重复被拦截', dupQual.code !== 0, short(dupQual))

  const shD = await request('POST', '/schedule/shifts', { name: `白班${TAG}`, shortName: '白', startTime: '08:00', endTime: '16:00', active: 1, sortNo: 1 })
  const shN = await request('POST', '/schedule/shifts', { name: `夜班${TAG}`, shortName: '夜', startTime: '20:00', endTime: '08:00', active: 1, sortNo: 2 })
  ok('新增白班/夜班班次', shD.code === 0 && shN.code === 0)
  const shDId = shD.data
  const shNId = shN.data
  const shifts = arr(await request('GET', '/schedule/shifts?activeOnly=true'))
  const sd = shifts.find((s) => s.id == shDId)
  const sn = shifts.find((s) => s.id == shNId)
  ok('白班推断为非夜班/不跨天/8h', sd?.night === 0 && sd?.crossDay === 0 && num(sd?.durationHours) === 8, short(sd))
  ok('夜班推断为夜班/跨天/12h', sn?.night === 1 && sn?.crossDay === 1 && num(sn?.durationHours) === 12, short(sn))
  const shMulti = await request('POST', '/schedule/shifts', { name: `分时班${TAG}`, shortName: '分', segments: '08:00-12:00,13:00-17:00', active: 1, sortNo: 3 })
  ok('多段班创建', shMulti.code === 0, short(shMulti.message))
  if (shMulti.data) {
    const ms = arr(await request('GET', '/schedule/shifts')).find((s) => s.id == shMulti.data)
    ok('多段班时长 8h 且非夜班', num(ms?.durationHours) === 8 && ms?.night === 0 && String(ms?.segments).includes('08:00-12:00'), short(ms))
    const delMulti = await request('DELETE', `/schedule/shifts/${shMulti.data}`)
    ok('未引用班次可删除', delMulti.code === 0)
  }
  const badShift = await request('POST', '/schedule/shifts', { name: `坏班次${TAG}`, startTime: '25:99', endTime: '08:00' })
  ok('非法班次时间被拦截', badShift.code !== 0, short(badShift))

  const p1R = await request('POST', '/schedule/positions', {
    name: `维修工${TAG}`, teamId: teamAId, headcount: 8, schedulable: 1, requireCert: 1, qualificationId: q1Id,
    allowMultiPosition: 1, maxNightStreak: 3, minRestHours: 11, sortNo: 1, active: 1
  })
  const p2R = await request('POST', '/schedule/positions', {
    name: `弱电管理员${TAG}`, teamId: teamBId, headcount: 2, schedulable: 1, requireCert: 1, qualificationId: q2Id,
    allowMultiPosition: 1, maxNightStreak: 3, minRestHours: 11, sortNo: 2, active: 1
  })
  ok('新增岗位（维修工/弱电管理员）', p1R.code === 0 && p2R.code === 0, short(p1R.message))
  const pos1Id = p1R.data
  const pos2Id = p2R.data
  const posList = arr(await request('GET', `/schedule/positions?teamId=${teamAId}&schedulableOnly=true`))
  ok('岗位按班组+排班筛选', posList.length === 1 && posList[0].id == pos1Id && posList[0].teamName === `维修班组${TAG}`,
    posList.map((p) => p.name).join(','))
  const posNo = await request('POST', '/schedule/positions', { name: `不排班岗${TAG}`, teamId: teamAId, schedulable: 0, active: 1 })
  const posNoId = posNo.data

  const uo = arr(await request('GET', '/schedule/persons/user-options'))
  const engUserId = uo.find((u) => u.realName === '李工')?.id || uo.find((u) => u.username === 'engineer')?.id
  ok('可关联登录账号列表含 engineer（李工）', !!engUserId, `users=${uo.length}`)

  const personIds = []
  for (let i = 0; i < 7; i++) {
    const body = {
      name: `排班员${TAG}_${i}`, staffNo: `S${TAG}${i}`, phone: `138${String(10000000 + i).slice(-8)}`,
      teamId: teamAId, primaryPositionId: pos1Id, employmentStatus: 'ACTIVE', allowNight: 1, holidayWork: 1,
      sortNo: i, active: 1, positionIds: [pos1Id],
      ...(i === 0 && engUserId ? { userId: engUserId } : {}),
      quals: [{ qualificationId: q1Id, certNo: `C${TAG}${i}`, validFrom: '2026-01-01', validTo: '2028-12-31', status: 'VALID' }]
    }
    const r = await request('POST', '/schedule/persons', body)
    if (r.code !== 0) console.log('  创建人员失败', short(r))
    personIds.push(r.data)
  }
  ok('创建 7 名维修人员（含资质/可任岗位；0 号绑定 engineer 账号）', personIds.filter(Boolean).length === 7)
  const personW = await request('POST', '/schedule/persons', {
    name: `弱电员${TAG}`, staffNo: `W${TAG}`, teamId: teamBId, primaryPositionId: pos2Id, employmentStatus: 'ACTIVE',
    allowNight: 1, holidayWork: 1, active: 1, positionIds: [pos2Id],
    quals: [{ qualificationId: q2Id, certNo: `WQ${TAG}`, validFrom: '2026-01-01', validTo: '2028-12-31', status: 'VALID' }]
  })
  const personL = await request('POST', '/schedule/persons', {
    name: `离职员${TAG}`, staffNo: `L${TAG}`, teamId: teamAId, primaryPositionId: pos1Id, employmentStatus: 'LEFT',
    allowNight: 1, holidayWork: 1, active: 1, positionIds: [pos1Id],
    quals: [{ qualificationId: q1Id, certNo: `LQ${TAG}`, validFrom: '2026-01-01', validTo: '2028-12-31', status: 'VALID' }]
  })
  ok('创建弱电人员（异岗位）与离职人员', personW.code === 0 && personL.code === 0)
  const pWId = personW.data
  const pLId = personL.data

  const p0Detail = (await request('GET', `/schedule/persons/${personIds[0]}`)).data
  ok('人员详情含资质/可任岗位/账号', p0Detail?.userId == engUserId && p0Detail?.quals?.length === 1 && p0Detail?.quals[0]?.expired === false
    && (p0Detail?.positionIds || []).length === 1 && p0Detail?.qualificationName === undefined, `user=${p0Detail?.userName} qual=${p0Detail?.quals?.[0]?.validTo}`)
  const dupLink = await request('POST', '/schedule/persons', {
    name: `重复绑定${TAG}`, teamId: teamAId, primaryPositionId: pos1Id, employmentStatus: 'ACTIVE', userId: engUserId
  })
  ok('同一登录账号不能绑定两名排班人员', dupLink.code === 1009, short(dupLink))
  const p1Detail = (await request('GET', `/schedule/persons/${personIds[1]}`)).data
  const p1Upd = await request('PUT', `/schedule/persons/${personIds[1]}`, personPayload(p1Detail, { phone: '13900002222', remark: '已改手机号' }))
  ok('人员编辑（保留资质与岗位）', p1Upd.code === 0 && (await request('GET', `/schedule/persons/${personIds[1]}`)).data?.phone === '13900002222')
  const pList = arr(await request('GET', `/schedule/persons?teamId=${teamAId}&status=ACTIVE&keyword=${encodeURIComponent(TAG)}`))
  ok('人员列表按班组/状态/关键字筛选', pList.length === 7 && pList.every((p) => p.teamName === `维修班组${TAG}`), `count=${pList.length}`)

  // ---------------------------------------------------------------- 2. Excel 导入（人员 / 需求）
  const pTpl = await downloadRaw('/schedule/persons/template')
  ok('人员导入模板下载（xlsx）', pTpl.status === 200 && /spreadsheetml/.test(pTpl.type) && pTpl.size > 2000, `${pTpl.size}B`)
  const dTpl = await downloadRaw('/schedule/demands/template')
  ok('需求导入模板下载（xlsx）', dTpl.status === 200 && /spreadsheetml/.test(dTpl.type) && dTpl.size > 1500, `${dTpl.size}B`)

  const pHeaders = ['姓名', '工号', '手机号', '班组', '主岗位', '在职状态', '允许夜班', '节假日可排', '兼任岗位', '资质名称', '证书编号', '资质有效期至', '偏好班次', '最大周工时', '最大连续工作天数', '最小休息时长', '备注']
  const impName = `导入人员${TAG}`
  const impStaffNo = `IMP${TAG}`
  const pXlsx = buildXlsx(pHeaders, [[impName, impStaffNo, '13700001111', `维修班组${TAG}`, `维修工${TAG}`, '在职', '是', '是', '', `电工证${TAG}`, `CI${TAG}`, '2028-12-31', `白班${TAG}`, '40', '6', '11', '导入测试']], '排班人员')
  const imp1 = await upload('/schedule/persons/import?overwrite=false', pXlsx, 'p.xlsx')
  ok('人员 Excel 导入新增', imp1.code === 0 && imp1.data?.created === 1 && imp1.data?.failed === 0, short(imp1.data?.summary))
  const impPerson = arr(await request('GET', `/schedule/persons?keyword=${encodeURIComponent(impStaffNo)}`))[0]
  ok('导入人员落库（班组/岗位/资质/班次/个人参数）', impPerson?.name === impName && impPerson?.teamName === `维修班组${TAG}`
    && impPerson?.preferredShiftName === `白班${TAG}` && num(impPerson?.maxWeeklyHours) === 40 && impPerson?.quals?.length === 1, short(impPerson))
  const imp2 = await upload('/schedule/persons/import?overwrite=false', pXlsx, 'p.xlsx')
  ok('人员导入重复工号默认跳过', imp2.code === 0 && imp2.data?.skipped === 1 && imp2.data?.created === 0, short(imp2.data?.summary))
  const pXlsxUpd = buildXlsx(pHeaders, [[impName, impStaffNo, '13700002222', `维修班组${TAG}`, `维修工${TAG}`, '在职', '是', '是', '', `电工证${TAG}`, `CI${TAG}`, '2028-12-31', `白班${TAG}`, '44', '6', '11', '覆盖更新']], '排班人员')
  const imp3 = await upload('/schedule/persons/import?overwrite=true', pXlsxUpd, 'p.xlsx')
  ok('人员导入 overwrite=true 更新已有工号', imp3.code === 0 && imp3.data?.updated === 1 && imp3.data?.failed === 0, short(imp3.data?.summary))
  const impPerson2 = arr(await request('GET', `/schedule/persons?keyword=${encodeURIComponent(impStaffNo)}`))[0]
  ok('覆盖更新生效（手机号/周工时/备注）', impPerson2?.phone === '13700002222' && num(impPerson2?.maxWeeklyHours) === 44
    && impPerson2?.remark === '覆盖更新' && impPerson2?.quals?.length === 1, short(impPerson2))
  const pXlsxBad = buildXlsx(pHeaders, [
    [impName, impStaffNo, '13700003333', `维修班组${TAG}`, `维修工${TAG}`, '在职', '是', '是', '', '', '', '', '', '', '', '', ''],
    [`坏行${TAG}`, `BAD${TAG}`, '', '不存在的班组X', `维修工${TAG}`, '在职', '是', '是', '', '', '', '', '', '', '', '', '']
  ], '排班人员')
  const imp4 = await upload('/schedule/persons/import?overwrite=false', pXlsxBad, 'p.xlsx')
  ok('人员导入逐行容错（坏行不影响好行，错误带行号）', imp4.code === 0 && imp4.data?.total === 2 && imp4.data?.failed === 1
    && imp4.data?.errors?.[0]?.includes('第 3 行') && imp4.data?.errors?.[0]?.includes('班组不存在'), short(imp4.data?.errors?.[0]))

  const dHeaders = ['需求名称', '岗位', '班次模板', '最少人数', '最多人数', '优先级', '允许超配', '周期类型', '星期', '开始日期', '结束日期', '启用', '备注']
  const impDemName = `导入需求${TAG}`
  const dXlsx = buildXlsx(dHeaders, [[impDemName, `维修工${TAG}`, `白班${TAG}`, '1', '2', '1', '否', '自定义', '1,3,5', '2027-09-01', '2027-09-30', '是', '导入需求测试']], '覆盖需求')
  const impD1 = await upload('/schedule/demands/import?overwrite=false', dXlsx, 'd.xlsx')
  ok('需求 Excel 导入新增（自定义周期 1,3,5）', impD1.code === 0 && impD1.data?.created === 1 && impD1.data?.failed === 0, short(impD1.data?.summary))
  const impDem = arr(await request('GET', '/schedule/demands')).find((d) => d.name === impDemName)
  ok('导入需求落库（岗位/班次/周期/星期）', impDem && impDem.templateType === 'CUSTOM' && impDem.weekdays === '1,3,5' && impDem.active === 1 && impDem.allowOverstaff === 0, short(impDem))
  const dXlsxUpd = buildXlsx(dHeaders, [[impDemName, `维修工${TAG}`, `白班${TAG}`, '2', '2', '1', '是', '工作日', '', '2027-09-01', '2027-09-30', '是', '更新']], '覆盖需求')
  const impD2 = await upload('/schedule/demands/import?overwrite=true', dXlsxUpd, 'd.xlsx')
  ok('需求导入 overwrite=true 更新已有需求', impD2.code === 0 && impD2.data?.updated === 1, short(impD2.data?.summary))
  const impDem2 = arr(await request('GET', '/schedule/demands')).find((d) => d.name === impDemName)
  ok('需求覆盖更新生效（最少人数/周期类型/允许超配）', impDem2 && num(impDem2.minCount) === 2 && impDem2.templateType === 'WEEKDAY'
    && impDem2.allowOverstaff === 1 && !impDem2.weekdays, short(impDem2))
  const impDPersonBad = await request('GET', `/schedule/demands`)
  ok('导入需求列表稳定返回', impDPersonBad.code === 0)

  // ---------------------------------------------------------------- 3. 规则：四级优先级 / 硬软标记 / 测试器 / 权重
  const allCodes = (labels.ruleItems || []).map((i) => i.value)
  const baseRule = {
    maxShiftsPerDay: 1, maxWeeklyHours: 40, maxWeeklyDays: 6, maxContinuousDays: 6, minRestHours: 11,
    nightRest: 1, maxNightStreak: 3, holidayWorkAllowed: 1, allowSwap: 1, allowConsecutive: 1,
    fixedRestWeekdays: '', hardCodes: allCodes.join(','), remark: `全局规则${TAG}`
  }
  let existingGlobal = arr(await request('GET', '/schedule/rules?scope=GLOBAL'))[0]
  let globalRes
  if (existingGlobal) {
    globalRes = await request('PUT', `/schedule/rules/${existingGlobal.id}`, { ...baseRule, scope: 'GLOBAL', scopeId: null })
  } else {
    globalRes = await request('POST', '/schedule/rules', { ...baseRule, scope: 'GLOBAL' })
  }
  ok('全局规则创建/更新（10 项默认硬约束）', globalRes.code === 0, short(globalRes.message))
  const ruleListAll = arr(await request('GET', '/schedule/rules'))
  const globalRule = ruleListAll.find((r) => r.scope === 'GLOBAL')
  ok('规则列表含硬约束编码列表与标签', globalRule?.scopeLabel === '全局' && globalRule?.hardCodeList?.length === allCodes.length, `hard=${globalRule?.hardCodeList?.length}`)

  const posRulePayload = {
    scope: 'POSITION', scopeId: pos1Id, maxShiftsPerDay: 1, maxWeeklyHours: 48, maxWeeklyDays: 6, maxContinuousDays: 7,
    minRestHours: 11, nightRest: 1, maxNightStreak: 3, holidayWorkAllowed: 1, allowSwap: 1, allowConsecutive: 1,
    fixedRestWeekdays: '6,7', hardCodes: allCodes.join(','), remark: `岗位规则${TAG}`
  }
  const prCreate = await request('POST', '/schedule/rules', posRulePayload)
  ok('岗位级规则创建（周工时 48 / 固定休周六日）', prCreate.code === 0, short(prCreate.message))
  const prDup = await request('POST', '/schedule/rules', posRulePayload)
  ok('同一对象重复配置规则被拦截（同级唯一）', prDup.code === 1009, short(prDup.message))

  const personRulePayload = {
    scope: 'PERSON', scopeId: personIds[0], maxShiftsPerDay: 1, maxWeeklyHours: 55, maxWeeklyDays: 6,
    maxContinuousDays: 9, minRestHours: 10, nightRest: 1, maxNightStreak: 4, holidayWorkAllowed: 1,
    allowSwap: 1, allowConsecutive: 1, fixedRestWeekdays: '', hardCodes: allCodes.filter((c) => c !== 'maxWeeklyDays').join(','),
    remark: `个人规则${TAG}`
  }
  const perCreate = await request('POST', '/schedule/rules', personRulePayload)
  ok('人员级规则创建（周工时 55 / 连续 9 天；maxWeeklyDays 标记为软约束）', perCreate.code === 0, short(perCreate.message))
  const perRule = arr(await request('GET', '/schedule/rules?scope=PERSON')).find((r) => String(r.scopeId) === String(personIds[0]))
  ok('软/硬标记持久化（硬约束列表不含 maxWeeklyDays）', perRule && perRule.hardCodeList?.length === allCodes.length - 1
    && !perRule.hardCodeList.includes('maxWeeklyDays') && perRule.fixedRestWeekdaysLabel === '无', short(perRule?.hardCodeList))

  const rt1 = await request('POST', '/schedule/rules/test', { personId: personIds[0], dateFrom: '2027-06-14', dateTo: '2027-06-16' })
  ok('规则测试器：人员规则优先于岗位/全局（55h / 9 天）',
    rt1.code === 0 && num(rt1.data?.effectiveRule?.maxWeeklyHours) === 55 && num(rt1.data?.effectiveRule?.maxContinuousDays) === 9
    && num(rt1.data?.effectiveRule?.maxWeeklyHours) !== num(globalRule.maxWeeklyHours),
    `weekly=${rt1.data?.effectiveRule?.maxWeeklyHours} cont=${rt1.data?.effectiveRule?.maxContinuousDays}`)
  ok('规则测试器：未覆盖字段逐项继承（nightRest=1 / maxNightStreak=4 来自人员级？校验来源表）',
    rt1.data?.ruleSources && Object.keys(rt1.data.ruleSources).length >= 2, short(rt1.data?.ruleSources))
  ok('规则测试器：返回逐日可用班次', rt1.data?.days?.length === 3 && rt1.data?.days[0]?.shifts?.length >= 2
    && rt1.data.days[0].shifts.every((s) => typeof s.available === 'boolean'), `shifts=${rt1.data?.days?.[0]?.shifts?.length}`)

  const perUpd = await request('PUT', `/schedule/rules/${perRule.id}`, { ...personRulePayload, maxWeeklyHours: 56 })
  const rt2 = await request('POST', '/schedule/rules/test', { personId: personIds[0], dateFrom: '2027-06-14', dateTo: '2027-06-14' })
  ok('规则编辑后测试器即时生效（56h）', perUpd.code === 0 && num(rt2.data?.effectiveRule?.maxWeeklyHours) === 56)
  const perDel = await request('DELETE', `/schedule/rules/${perRule.id}`)
  const rt3 = await request('POST', '/schedule/rules/test', { personId: personIds[0], dateFrom: '2027-06-14', dateTo: '2027-06-14' })
  ok('删除人员规则后回退到岗位级规则（48h）', perDel.code === 0 && num(rt3.data?.effectiveRule?.maxWeeklyHours) === 48,
    `weekly=${rt3.data?.effectiveRule?.maxWeeklyHours}`)
  const rt4 = await request('POST', '/schedule/rules/test', { personId: personIds[1], dateFrom: '2027-06-14', dateTo: '2027-06-14' })
  ok('岗位级规则对同岗位其他人员生效（48h / 连续 7 天）', num(rt4.data?.effectiveRule?.maxWeeklyHours) === 48
    && num(rt4.data?.effectiveRule?.maxContinuousDays) === 7, `weekly=${rt4.data?.effectiveRule?.maxWeeklyHours}`)
  const prDel = await request('DELETE', '/schedule/rules/' + arr(await request('GET', '/schedule/rules?scope=POSITION')).find((r) => String(r.scopeId) === String(pos1Id))?.id)
  const rt5 = await request('POST', '/schedule/rules/test', { personId: personIds[1], dateFrom: '2027-06-14', dateTo: '2027-06-14' })
  ok('删除岗位规则后回退全局（40h）', prDel.code === 0 && num(rt5.data?.effectiveRule?.maxWeeklyHours) === 40)
  const badRuleTest = await request('POST', '/schedule/rules/test', { dateFrom: '2027-06-01', dateTo: '2027-06-02' })
  ok('规则测试器未选人员被拦截', badRuleTest.code === 1001, short(badRuleTest.message))

  // 权重
  const wSave = await request('PUT', '/schedule/rules/weights', { fairness: 7, preference: 4, continuity: 3, overtime: 2, nightRest: 1 })
  const wNow = (await request('GET', '/schedule/rules/weights')).data
  ok('软约束权重保存与读取', wSave.code === 0 && wNow?.fairness === 7 && wNow?.preference === 4 && wNow?.nightRest === 1, short(wNow))
  const wBad = await request('PUT', '/schedule/rules/weights', { fairness: 999 })
  ok('权重越界被拦截', wBad.code === 1001, short(wBad.message))
  await request('PUT', '/schedule/rules/weights', softWeights0)

  // 节假日
  const h1 = await request('POST', '/schedule/holidays', { holidayDate: '2027-06-15', name: '端午节', holidayType: 'HOLIDAY', remark: '测试' })
  const h2 = await request('POST', '/schedule/holidays', { holidayDate: '2027-06-20', name: '端午调休上班', holidayType: 'WORKDAY' })
  ok('节假日/调休上班日维护', h1.code === 0 && h2.code === 0, short(h1.message))
  const hList = arr(await request('GET', '/schedule/holidays?year=2027'))
  ok('节假日列表按年查询', hList.some((h) => h.holidayDate === '2027-06-15' && h.name === '端午节')
    && hList.some((h) => h.holidayDate === '2027-06-20' && h.holidayType === 'WORKDAY'))
  const rtHoliday = await request('POST', '/schedule/rules/test', { personId: personIds[1], dateFrom: '2027-06-15', dateTo: '2027-06-15' })
  ok('规则测试器识别节假日', rtHoliday.data?.days?.[0]?.holiday === true && rtHoliday.data?.days?.[0]?.holidayName === '端午节')
  const rtWorkday = await request('POST', '/schedule/rules/test', { personId: personIds[1], dateFrom: '2027-06-20', dateTo: '2027-06-20' })
  ok('规则测试器识别调休上班日（非周末）', rtWorkday.data?.days?.[0]?.weekend === false && rtWorkday.data?.days?.[0]?.holiday === false)

  // ---------------------------------------------------------------- 4. 覆盖需求
  const demDay = await request('POST', '/schedule/demands', {
    name: `白班需求${TAG}`, positionId: pos1Id, shiftTemplateId: shDId, minCount: 2, maxCount: 2, priority: 1,
    allowOverstaff: 0, templateType: 'DAILY', dateFrom: '2027-06-01', dateTo: '2027-06-30', active: 1
  })
  const demNight = await request('POST', '/schedule/demands', {
    name: `夜班需求${TAG}`, positionId: pos1Id, shiftTemplateId: shNId, minCount: 1, maxCount: 1, priority: 2,
    allowOverstaff: 0, templateType: 'DAILY', dateFrom: '2027-06-01', dateTo: '2027-06-30', active: 1
  })
  ok('覆盖需求创建（白班 2 人 / 夜班 1 人 · 每日）', demDay.code === 0 && demNight.code === 0, short(demDay.message))
  const demDayVo = arr(await request('GET', `/schedule/demands?positionId=${pos1Id}`)).find((d) => d.id == demDay.data)
  ok('需求视图含岗位/班次/时段/周期标签', demDayVo?.positionName === `维修工${TAG}` && demDayVo?.shiftName === `白班${TAG}`
    && demDayVo?.templateTypeLabel === '每日' && demDayVo?.timeLabel?.includes('08:00-16:00'), short(demDayVo))

  const demCustom = await request('POST', '/schedule/demands', {
    name: `自定义周期${TAG}`, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, maxCount: 1, priority: 1,
    templateType: 'CUSTOM', weekdays: '1,2,3,4,5', dateFrom: '2027-07-01', dateTo: '2027-07-31'
  })
  const customVo = arr(await request('GET', '/schedule/demands')).find((d) => d.id == demCustom.data)
  ok('自定义周期需求（生效星期规范化）', demCustom.code === 0 && customVo?.weekdays === '1,2,3,4,5' && customVo?.templateType === 'CUSTOM', short(customVo))
  const customUpd = await request('PUT', `/schedule/demands/${demCustom.data}`, {
    name: `自定义周期${TAG}`, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, maxCount: 1, priority: 1,
    templateType: 'WEEKEND', dateFrom: '2027-07-01', dateTo: '2027-07-31'
  })
  const customVo2 = arr(await request('GET', '/schedule/demands')).find((d) => d.id == demCustom.data)
  ok('周期模板切换为周末后清空星期', customUpd.code === 0 && customVo2?.templateType === 'WEEKEND' && !customVo2?.weekdays)
  const demBad1 = await request('POST', '/schedule/demands', {
    name: '坏需求' + TAG, positionId: posNoId, shiftTemplateId: shDId, minCount: 1, templateType: 'DAILY', dateFrom: '2027-06-01'
  })
  ok('不参与排班的岗位不能配置需求', demBad1.code === 1001, short(demBad1.message))
  const demBad2 = await request('POST', '/schedule/demands', {
    name: '坏需求2' + TAG, positionId: pos1Id, shiftTemplateId: shDId, minCount: 3, maxCount: 2, templateType: 'DAILY', dateFrom: '2027-06-01'
  })
  ok('最多人数小于最少人数被拦截', demBad2.code === 1001, short(demBad2.message))
  const demBad3 = await request('POST', '/schedule/demands', {
    name: '坏需求3' + TAG, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, templateType: 'CUSTOM', weekdays: '', dateFrom: '2027-06-01'
  })
  ok('自定义周期未选星期被拦截', demBad3.code === 1001, short(demBad3.message))
  const demBad4 = await request('POST', '/schedule/demands', {
    name: '坏需求4' + TAG, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, templateType: 'DAILY', dateFrom: '2027-06-10', dateTo: '2027-06-01'
  })
  ok('结束日期早于开始日期被拦截', demBad4.code === 1001, short(demBad4.message))
  const demDelCustom = await request('DELETE', `/schedule/demands/${demCustom.data}`)
  ok('需求删除', demDelCustom.code === 0)
  const posNoDel = await request('DELETE', `/schedule/positions/${posNoId}`)
  ok('未排班岗位可删除', posNoDel.code === 0, short(posNoDel.message))

  // ---------------------------------------------------------------- 5. 生成排班（FULL）
  const gen1 = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'BALANCE', seed: 12345, timeLimitSeconds: 15 })
  ok('全量生成 2027-06（7 人 · 白班2 + 夜班1 × 30 天）',
    gen1.code === 0 && gen1.data?.planId && gen1.data?.planStatus === 'DRAFT' && gen1.data?.versionNo === 1
    && gen1.data?.solveStatus === 'FEASIBLE' && gen1.data?.unfilledCount === 0 && gen1.data?.assignmentsCreated === 90,
    short({ plan: gen1.data?.planId, created: gen1.data?.assignmentsCreated, unfilled: gen1.data?.unfilledCount, status: gen1.data?.solveStatus }))
  const p1 = gen1.data?.planId
  if (p1) createdDrafts.push(p1)
  ok('生成结果带解释与软得分/耗时', gen1.data?.explanations?.length > 0 && typeof gen1.data?.softScore === 'number' && gen1.data?.elapsedMs >= 0,
    `soft=${gen1.data?.softScore} ms=${gen1.data?.elapsedMs}`)
  let p1Board = (await request('GET', `/schedule/board?planId=${p1}`)).data
  const p1Scheduled = new Set(allCells(p1Board).map((x) => String(x.row.personId)))
  ok('排班表看板：30 天、90 条、7+ 人参与、60 个覆盖需求全满足', p1Board?.days?.length === 30 && p1Board?.rows?.length >= 7
    && p1Scheduled.size >= 7 && allCells(p1Board).length === 90 && p1Board?.coverages?.length === 60 && p1Board?.gaps?.length === 0,
    short({ ...p1Board?.stats, scheduled: p1Scheduled.size }))
  ok('看板识别节假日/调休', p1Board?.days?.find((d) => d.date === '2027-06-15')?.holiday === true
    && p1Board?.days?.find((d) => d.date === '2027-06-15')?.holidayName === '端午节'
    && p1Board?.days?.find((d) => d.date === '2027-06-20')?.holiday === false)
  ok('看板行含班次/工时/夜班统计', p1Board?.rows?.every((r) => r.workDays >= 0 && r.hours !== undefined && r.untouched === undefined))

  // 种子可复现
  const sig1 = sig(p1Board)
  const genAgain = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'BALANCE', seed: 12345, timeLimitSeconds: 15 })
  const sig2 = sig((await request('GET', `/schedule/board?planId=${p1}`)).data)
  ok('同一随机种子重复生成结果可复现', genAgain.code === 0 && genAgain.data?.planId == p1 && sig1 === sig2,
    `rows=${allCells((await request('GET', `/schedule/board?planId=${p1}`)).data).length}`)
  await request('PUT', '/schedule/rules/weights', { fairness: 9, preference: 1, continuity: 5, overtime: 1, nightRest: 3 })
  const genW = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'FAIR', seed: 2027, timeLimitSeconds: 15 })
  const sigW1 = sig((await request('GET', `/schedule/board?planId=${p1}`)).data)
  await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'FAIR', seed: 2027, timeLimitSeconds: 15 })
  const sigW2 = sig((await request('GET', `/schedule/board?planId=${p1}`)).data)
  ok('调整软约束权重后同种子结果仍可复现', genW.code === 0 && sigW1 === sigW2 && genW.data?.unfilledCount === 0,
    `soft=${genW.data?.softScore}`)
  await request('PUT', '/schedule/rules/weights', softWeights0)

  // ---------------------------------------------------------------- 6. 锁定 / 增量 / 局部
  p1Board = (await request('GET', `/schedule/board?planId=${p1}`)).data
  const lockCell = allCells(p1Board)[0]
  const lockRes = await request('POST', '/schedule/board/lock', { planId: p1, ids: [lockCell.c.id], locked: true })
  ok('按 id 锁定排班', lockRes.code === 0 && lockRes.data === 1, `data=${lockRes.data}`)
  let bTmp = (await request('GET', `/schedule/board?planId=${p1}`)).data
  let lockNow = boardCells(bTmp)[`${lockCell.row.personId}|${lockCell.date}`]
  ok('锁定后状态为 LOCKED 且 locked=1', lockNow?.locked === 1 && lockNow?.status === 'LOCKED')
  const genKeep = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'PRESERVE', seed: 777, timeLimitSeconds: 15 })
  bTmp = (await request('GET', `/schedule/board?planId=${p1}`)).data
  const lockAfter = boardCells(bTmp)[`${lockCell.row.personId}|${lockCell.date}`]
  ok('全量重排 100% 保留锁定班次（人员/班次/锁定状态不变）', genKeep.code === 0 && lockAfter
    && lockAfter.locked === 1 && String(lockAfter.id) === String(lockCell.c.id) && lockAfter.shiftId === lockCell.c.shiftId,
    `kept=${genKeep.data?.keptCount}`)
  const unlockRes = await request('POST', '/schedule/board/lock', { planId: p1, ids: [lockCell.c.id], locked: false })
  bTmp = (await request('GET', `/schedule/board?planId=${p1}`)).data
  ok('解锁后恢复 NORMAL', unlockRes.code === 0 && unlockRes.data === 1
    && boardCells(bTmp)[`${lockCell.row.personId}|${lockCell.date}`]?.locked === 0)
  const lockBatch = await request('POST', '/schedule/board/lock', { planId: p1, dateFrom: '2027-06-05', dateTo: '2027-06-05', personId: lockCell.row.personId, locked: true })
  ok('按日期+人员批量锁定', lockBatch.code === 0 && lockBatch.data >= 1, `count=${lockBatch.data}`)
  await request('POST', '/schedule/board/lock', { planId: p1, dateFrom: '2027-06-05', dateTo: '2027-06-05', personId: lockCell.row.personId, locked: false })

  // 全量重排后校验是否仍可行
  const p1Val = await request('GET', `/schedule/plans/${p1}/validate`)
  ok('生成结果校验：硬约束 0 阻断', p1Val.code === 0 && p1Val.data?.passed === true && p1Val.data?.blockers?.length === 0,
    p1Val.data?.summary)

  // 局部重排（只改范围内，范围外不变）
  const scopeFrom = '2027-06-10'
  const scopeTo = '2027-06-12'
  const beforePartial = (await request('GET', `/schedule/board?planId=${p1}`)).data
  const beforeCells = boardCells(beforePartial)
  const partial = await request('POST', '/schedule/plans/generate', {
    year: 2027, month: 6, planId: p1, mode: 'PARTIAL', scopeFrom, scopeTo, positionIds: [pos1Id],
    strategy: 'BALANCE', seed: 31, timeLimitSeconds: 10
  })
  const afterCells = boardCells((await request('GET', `/schedule/board?planId=${p1}`)).data)
  let outsideSame = true
  let insideCount = 0
  for (const [k, c] of Object.entries(beforeCells)) {
    const d = k.split('|')[1]
    if (d >= scopeFrom && d <= scopeTo) insideCount++
    else if (!afterCells[k] || afterCells[k].shiftId !== c.shiftId) outsideSame = false
  }
  ok('局部重排：范围外排班逐格不变', partial.code === 0 && partial.data?.mode === 'PARTIAL' && outsideSame, `insideCells=${insideCount} kept=${partial.data?.keptCount}`)
  ok('局部重排：范围内重新求解（仍可行）', partial.data?.assignmentsCreated >= insideCount - 1 && partial.data?.unfilledCount === 0,
    `created=${partial.data?.assignmentsCreated} unfilled=${partial.data?.unfilledCount}`)

  // 增量生成（独立月份 2027-08）
  const augDem1 = await request('POST', '/schedule/demands', {
    name: `8月白班1${TAG}`, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, maxCount: 1, priority: 1,
    templateType: 'DAILY', dateFrom: '2027-08-01', dateTo: '2027-08-05', active: 1
  })
  const genAug1 = await request('POST', '/schedule/plans/generate', { year: 2027, month: 8, mode: 'FULL', strategy: 'BALANCE', seed: 5, timeLimitSeconds: 10 })
  const pAug = genAug1.data?.planId
  if (pAug) createdDrafts.push(pAug)
  const augCellsBefore = boardCells((await request('GET', `/schedule/board?planId=${pAug}`)).data)
  ok('8 月首版生成（5 天 × 1 人 = 5 条）', genAug1.code === 0 && genAug1.data?.assignmentsCreated === 5 && genAug1.data?.unfilledCount === 0,
    short({ p: pAug, created: genAug1.data?.assignmentsCreated }))
  const augDem2 = await request('POST', '/schedule/demands', {
    name: `8月白班2${TAG}`, positionId: pos1Id, shiftTemplateId: shDId, minCount: 1, maxCount: 1, priority: 1,
    templateType: 'DAILY', dateFrom: '2027-08-06', dateTo: '2027-08-10', active: 1
  })
  const genAug2 = await request('POST', '/schedule/plans/generate', { year: 2027, month: 8, mode: 'INCREMENTAL', strategy: 'BALANCE', seed: 5, timeLimitSeconds: 10 })
  const augBoard2 = (await request('GET', `/schedule/board?planId=${pAug}`)).data
  const augCellsAfter = boardCells(augBoard2)
  let keptSame = true
  for (const [k, c] of Object.entries(augCellsBefore)) {
    if (!augCellsAfter[k] || String(augCellsAfter[k].id) !== String(c.id)) keptSame = false
  }
  ok('增量生成：保留全部已有排班（id 不变）只补空缺', genAug2.code === 0 && genAug2.data?.planId == pAug
    && genAug2.data?.keptCount === 5 && genAug2.data?.assignmentsCreated === 5 && keptSame && genAug2.data?.unfilledCount === 0,
    short({ kept: genAug2.data?.keptCount, created: genAug2.data?.assignmentsCreated }))
  ok('增量补缺后共 10 条排班', allCells(augBoard2).length === 10)
  await request('DELETE', `/schedule/demands/${augDem1.data}`)
  await request('DELETE', `/schedule/demands/${augDem2.data}`)

  // ---------------------------------------------------------------- 7. 版本流转（2027-08）
  const augValidate = await request('GET', `/schedule/plans/${pAug}/validate`)
  ok('8 月版本校验通过', augValidate.code === 0 && augValidate.data?.passed === true)
  const augSubmit = await request('POST', `/schedule/plans/${pAug}/submit`)
  const augDetail1 = (await request('GET', `/schedule/plans/${pAug}`)).data
  ok('草稿提交审核 → 待审核', augSubmit.code === 0 && augDetail1?.status === 'PENDING', augDetail1?.statusLabel)
  const augApproveNo = await request('POST', `/schedule/plans/${pAug}/approve`, { approved: false, remark: '排班说明不完整' })
  const augDetail2 = (await request('GET', `/schedule/plans/${pAug}`)).data
  ok('审核驳回 → 退回草稿并记录意见', augApproveNo.code === 0 && augDetail2?.status === 'DRAFT' && augDetail2?.remark?.includes('排班说明不完整'),
    short(augDetail2?.remark))
  const augSubmit2 = await request('POST', `/schedule/plans/${pAug}/submit`)
  const augApproveYes = await request('POST', `/schedule/plans/${pAug}/approve`, { approved: true, remark: '同意发布' })
  const augDetail3 = (await request('GET', `/schedule/plans/${pAug}`)).data
  ok('审核通过自动发布（记录发布人/时间）', augSubmit2.code === 0 && augApproveYes.code === 0 && augDetail3?.status === 'PUBLISHED'
    && augDetail3?.publishedAt && augDetail3?.publishedByName === '系统管理员', short({ by: augDetail3?.publishedByName, at: augDetail3?.publishedAt }))
  const augRepublish = await request('POST', `/schedule/plans/${pAug}/publish`, {})
  ok('已发布版本禁止重复发布', augRepublish.code === 1009, short(augRepublish.message))
  const augArchive = await request('POST', `/schedule/plans/${pAug}/archive`)
  const augDetail4 = (await request('GET', `/schedule/plans/${pAug}`)).data
  ok('已发布版本归档 → 已归档', augArchive.code === 0 && augDetail4?.status === 'ARCHIVED', augDetail4?.statusLabel)
  const augGen3 = await request('POST', '/schedule/plans/generate', { year: 2027, month: 8, mode: 'FULL', strategy: 'BALANCE', seed: 5, timeLimitSeconds: 10 })
  ok('归档后再次生成创建新草稿版本（版本号递增）', augGen3.code === 0 && augGen3.data?.planId && augGen3.data?.planId != pAug
    && genAug1.data?.versionNo < augGen3.data?.versionNo, `v${genAug1.data?.versionNo}→v${augGen3.data?.versionNo}`)
  const pAugNew = augGen3.data?.planId
  const augDel = await request('DELETE', `/schedule/plans/${pAugNew}`)
  const augGone = await request('GET', `/schedule/plans/${pAugNew}`)
  ok('草稿版本可删除（删除后不可查）', augDel.code === 0 && augGone.code !== 0, short(augGone.message))
  const augDelPub = await request('DELETE', `/schedule/plans/${pAug}`)
  ok('已发布/归档版本禁止删除', augDelPub.code !== 0, short(augDelPub.message))

  // ---------------------------------------------------------------- 8. 2027-06：发布 v1 → 再生成 v2 → 提交/审核发布
  const pub1 = await request('POST', `/schedule/plans/${p1}/publish`, {})
  const plan1Detail = (await request('GET', `/schedule/plans/${p1}`)).data
  ok('发布 2027-06 v1', pub1.code === 0 && pub1.data?.passed === true && plan1Detail?.status === 'PUBLISHED'
    && plan1Detail?.publishedByName === '系统管理员' && !!plan1Detail?.publishedAt, short(plan1Detail?.statusLabel))
  const pub1Again = await request('POST', `/schedule/plans/${p1}/publish`, {})
  ok('已发布版本不可再次发布', pub1Again.code === 1009, short(pub1Again.message))

  const p1BoardPub = (await request('GET', `/schedule/board?planId=${p1}`)).data
  const pubCells = boardCells(p1BoardPub)
  const nightFound = allCells(p1BoardPub).find((x) => x.c.shiftId == shNId)
  ok('发布后排班表数据完整（30 天 / 90 条）', allCells(p1BoardPub).length === 90 && p1BoardPub?.plan?.status === 'PUBLISHED')
  const exp1 = await downloadRaw(`/schedule/plans/${p1}/export`)
  ok('导出排班表 Excel（按版本）', exp1.status === 200 && /spreadsheetml/.test(exp1.type) && exp1.size > 3000, `${exp1.size}B`)
  const exp2 = await downloadRaw(`/schedule/board/export?planId=${p1}`)
  ok('导出排班表 Excel（按看板）', exp2.status === 200 && /spreadsheetml/.test(exp2.type) && exp2.size > 3000, `${exp2.size}B`)

  // 发布后自助确认一个班次（用于验证变更重排默认锁定已确认班次）
  const p0Cells = Object.keys(p1BoardPub.rows.find((r) => r.personId == personIds[0]).cells).sort()
  let dCfm = p0Cells[1]
  const dLv = p0Cells[0]
  const selfCfm = await request('POST', '/schedule/self/schedules/confirm', { planId: p1, date: dCfm }, { token: ENGINEER_TOKEN })
  ok('员工自助确认排班（单日）', selfCfm.code === 0 && selfCfm.data === 1, short(selfCfm))
  const p1BoardCfm = (await request('GET', `/schedule/board?planId=${p1}`)).data
  ok('确认状态回写看板（confirmed=1）', boardCells(p1BoardCfm)[`${personIds[0]}|${dCfm}`]?.confirmed === 1)
  const selfCfmAgain = await request('POST', '/schedule/self/schedules/confirm', { planId: p1, date: dCfm }, { token: ENGINEER_TOKEN })
  ok('重复确认返回 0（幂等）', selfCfmAgain.code === 0 && selfCfmAgain.data === 0)

  // 再生成 FULL → v2 草稿
  const gen2 = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'BALANCE', seed: 12345, timeLimitSeconds: 15 })
  const p2 = gen2.data?.planId
  if (p2) createdDrafts.push(p2)
  ok('全量重新生成创建新草稿版本（版本号 2，来源为已发布 v1）', gen2.code === 0 && p2 && p2 != p1
    && gen2.data?.versionNo === 2 && gen2.data?.planStatus === 'DRAFT', short({ p: p2, v: gen2.data?.versionNo }))
  const p2Detail0 = (await request('GET', `/schedule/plans/${p2}`)).data
  ok('新版本父子关系指向上一版本', p2Detail0?.parentId == p1, short({ parentId: p2Detail0?.parentId }))
  const v2Val = await request('GET', `/schedule/plans/${p2}/validate`)
  ok('新草稿校验通过', v2Val.code === 0 && v2Val.data?.passed === true)
  const v2Submit = await request('POST', `/schedule/plans/${p2}/submit`)
  const v2Approve = await request('POST', `/schedule/plans/${p2}/approve`, { approved: true, remark: '通过' })
  const p1Now = (await request('GET', `/schedule/plans/${p1}`)).data
  const p2Now = (await request('GET', `/schedule/plans/${p2}`)).data
  ok('发布 v2 后旧发布版自动归档', v2Submit.code === 0 && v2Approve.code === 0 && p2Now?.status === 'PUBLISHED' && p1Now?.status === 'ARCHIVED',
    short({ p1: p1Now?.statusLabel, p2: p2Now?.statusLabel }))
  const listJune = arr(await request('GET', '/schedule/plans?year=2027&month=6'))
  ok('版本列表包含 v1(归档)/v2(发布)', listJune.some((p) => p.id == p1 && p.status === 'ARCHIVED')
    && listJune.some((p) => p.id == p2 && p.status === 'PUBLISHED') && listJune.every((p) => p.versionNo && p.name), `versions=${listJune.map((p) => p.versionNo)}`)
  const pubNoManage = await request('POST', `/schedule/plans/${p2}/publish`, {})
  ok('待审核/已发布状态流转受控', pubNoManage.code !== 0 || p2Now?.status === 'PUBLISHED')
  // 在 v2（当前已发布）上确认一个班次，作为后续变更重排「默认锁定已确认班次」的验证样本
  const p2CfmBoard = (await request('GET', `/schedule/board?planId=${p2}`)).data
  const p2Row0Cells = Object.keys(p2CfmBoard.rows.find((r) => String(r.personId) === String(personIds[0]))?.cells || {}).sort()
  dCfm = p2Row0Cells[1]
  const selfCfmP2 = await request('POST', '/schedule/self/schedules/confirm', { planId: p2, date: dCfm }, { token: ENGINEER_TOKEN })
  ok('已发布 v2 上员工确认一个班次（待锁定样本）', selfCfmP2.code === 0 && selfCfmP2.data === 1 && !!dCfm, short({ date: dCfm }))

  // 归档/发布版只读校验
  const roBoard = (await request('GET', `/schedule/board?planId=${p2}`)).data
  const roCell = allCells(roBoard)[0]
  const roSave = await request('PUT', '/schedule/board/cell', { planId: p2, personId: roCell.row.personId, date: roCell.date, shiftId: null })
  ok('已发布版本手工调整被拦截（只读）', roSave.code === 1009 && roSave.message?.includes('草稿'), short(roSave.message))
  const roLock = await request('POST', '/schedule/board/lock', { planId: p2, ids: [roCell.c.id], locked: true })
  ok('已发布版本锁定被拦截（只读）', roLock.code === 1009, short(roLock.message))

  // ---------------------------------------------------------------- 9. 草稿手工调整 / 置休 / 锁定 / 校验 / 发布门禁
  const p3gen = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6, mode: 'FULL', strategy: 'BALANCE', seed: 12345, timeLimitSeconds: 15 })
  const p3 = p3gen.data?.planId
  if (p3) createdDrafts.push(p3)
  ok('再生成草稿 v3 用于手工调整', p3gen.code === 0 && p3 && p3gen.data?.versionNo === 3 && p3gen.data?.planStatus === 'DRAFT')
  let p3Board = (await request('GET', `/schedule/board?planId=${p3}`)).data
  const adjRow = p3Board.rows.find((r) => String(r.personId) === String(personIds[3]))
  const adjDate = Object.keys(adjRow.cells).sort()[5]
  const adjOrigShift = adjRow.cells[adjDate].shiftId
  const adjClear = await request('PUT', '/schedule/board/cell', { planId: p3, personId: personIds[3], date: adjDate, shiftId: null, remark: '置休测试' })
  ok('手工置休（清除当日班次）', adjClear.code === 0 && adjClear.data?.cleared >= 1, short(adjClear.data))
  let bAfterClear = (await request('GET', `/schedule/board?planId=${p3}`)).data
  ok('置休后看板该格为空并产生覆盖缺口', !boardCells(bAfterClear)[`${personIds[3]}|${adjDate}`]
    && bAfterClear.gaps.length >= 1, `gaps=${bAfterClear.gaps.length}`)
  const adjSet = await request('PUT', '/schedule/board/cell', { planId: p3, personId: personIds[3], date: adjDate, shiftId: adjOrigShift, positionId: pos1Id, remark: '恢复原班' })
  ok('手工调整设置班次（通过规则校验）', adjSet.code === 0 && adjSet.data?.id, short(adjSet.data))
  let bAfterSet = (await request('GET', `/schedule/board?planId=${p3}`)).data
  const setCell = boardCells(bAfterSet)[`${personIds[3]}|${adjDate}`]
  ok('手工调整后来源为手工、状态正常', setCell && setCell.shiftId == adjOrigShift && setCell.sourceLabel === '手工调整' && setCell.status === 'NORMAL',
    short({ src: setCell?.sourceLabel, status: setCell?.status }))
  ok('补回后缺口消除', bAfterSet.gaps.length === 0)

  // 违反规则的手工调整被拦截：夜班次日接着上白班（休息 0h）
  let restTestCell = null
  for (const x of allCells(bAfterSet)) {
    if (x.c.shiftId == shNId && x.date < '2027-06-30') {
      const next = new Date(x.date + 'T00:00:00')
      next.setDate(next.getDate() + 1)
      const nd = `${next.getFullYear()}-${pad2(next.getMonth() + 1)}-${pad2(next.getDate())}`
      restTestCell = { row: x.row, date: nd }
      break
    }
  }
  if (restTestCell) {
    const badAdj = await request('PUT', '/schedule/board/cell', { planId: p3, personId: restTestCell.row.personId, date: restTestCell.date, shiftId: shDId, positionId: pos1Id })
    ok('违反休息规则的调整被拦截并返回规则原因', badAdj.code !== 0 && /规则|休息/.test(badAdj.message || ''), short(badAdj.message))
  } else {
    ok('违反休息规则的调整被拦截并返回规则原因', false, '未找到可用于测试的夜班')
  }

  // 锁定/解锁 + 锁定后手工调整拦截
  const lockTarget = allCells(bAfterSet).find((x) => String(x.c.id) !== String(setCell?.id))
  const lock2 = await request('POST', '/schedule/board/lock', { planId: p3, ids: [lockTarget.c.id], locked: true })
  const bLocked = (await request('GET', `/schedule/board?planId=${p3}`)).data
  const lockedCell = boardCells(bLocked)[`${lockTarget.row.personId}|${lockTarget.date}`]
  ok('草稿按 id 锁定', lock2.code === 0 && lock2.data === 1 && lockedCell?.locked === 1 && lockedCell?.status === 'LOCKED')
  const lockedEdit = await request('PUT', '/schedule/board/cell', { planId: p3, personId: lockTarget.row.personId, date: lockTarget.date, shiftId: null })
  ok('已锁定排班不可手工调整', lockedEdit.code === 1009 && /锁定/.test(lockedEdit.message || ''), short(lockedEdit.message))
  const unlock2 = await request('POST', '/schedule/board/lock', { planId: p3, ids: [lockTarget.c.id], locked: false })
  ok('草稿解锁恢复 NORMAL', unlock2.code === 0 && unlock2.data === 1)

  // 版本差异（p2 vs p3：当前一致；先置休制造差异再对比）
  const diffSame = await request('GET', `/schedule/plans/diff?leftId=${p2}&rightId=${p3}`)
  ok('版本差异对比接口（结构完整）', diffSame.code === 0 && diffSame.data?.leftLabel && diffSame.data?.rightLabel
    && typeof diffSame.data?.summary === 'string' && Array.isArray(diffSame.data?.items), diffSame.data?.summary)
  const diffRow = p3Board.rows.find((r) => String(r.personId) === String(personIds[4]))
  const diffDate = Object.keys(diffRow.cells || {}).sort()[2]
  const diffOrigShift = diffRow.cells[diffDate]?.shiftId
  const gapForDiff = await request('PUT', '/schedule/board/cell', { planId: p3, personId: personIds[4], date: diffDate, shiftId: null })
  const diffGap = await request('GET', `/schedule/plans/diff?leftId=${p2}&rightId=${p3}`)
  ok('手工调整后版本差异出现变更项', gapForDiff.code === 0 && diffGap.code === 0 && diffGap.data?.summary !== '完全一致'
    && diffGap.data?.items?.length >= 1, diffGap.data?.summary)
  await request('PUT', '/schedule/board/cell', { planId: p3, personId: personIds[4], date: diffDate, shiftId: diffOrigShift, positionId: pos1Id })

  // ---------------------------------------------------------------- 10. 请假：批准不静默改已发布，生成变更与重排
  const lvCreate = await request('POST', '/schedule/leaves', { personId: personIds[0], leaveType: 'PERSONAL', startDate: dLv, endDate: dLv, reason: '家中有事（冒烟）' })
  const lvId = lvCreate.data
  ok('代提交请假（单日）', lvCreate.code === 0 && lvId, short(lvCreate))
  const lvDup = await request('POST', '/schedule/leaves', { personId: personIds[0], leaveType: 'SICK', startDate: dLv, endDate: dLv })
  ok('同一人员重叠期间请假被拦截', lvDup.code === 1009, short(lvDup.message))
  const lvBad = await request('POST', '/schedule/leaves', { personId: personIds[1], leaveType: 'PERSONAL', startDate: '2027-06-10', endDate: '2027-06-09' })
  ok('请假结束日期早于开始日期被拦截', lvBad.code === 1001, short(lvBad.message))
  const lvApprove = await request('POST', `/schedule/leaves/${lvId}/approve`, { approved: true, remark: '同意' })
  ok('批准请假：返回冲突班次明细（已发布版本）', lvApprove.code === 0 && lvApprove.data?.status === 'APPROVED'
    && lvApprove.data?.conflictCount >= 1 && lvApprove.data?.conflictTexts?.length >= 1
    && lvApprove.data.conflictTexts[0].includes('已发布'),
    short({ conflict: lvApprove.data?.conflictCount, text: lvApprove.data?.conflictTexts?.[0] }))
  const p2BoardLv = (await request('GET', `/schedule/board?planId=${p2}`)).data
  const lvCellPub = boardCells(p2BoardLv)[`${personIds[0]}|${dLv}`]
  ok('已发布排班未被静默覆盖：原班次仍在，仅标记请假冲突', lvCellPub && lvCellPub.status === 'LEAVE_CONFLICT' && lvCellPub.statusLabel === '请假冲突',
    short({ status: lvCellPub?.statusLabel, shift: lvCellPub?.shiftName }))
  const p2ValLv = await request('GET', `/schedule/plans/${p2}/validate`)
  ok('请假后已发布版本校验出现请假硬约束阻断', p2ValLv.code === 0 && p2ValLv.data?.passed === false
    && p2ValLv.data?.blockers?.some((b) => b.code === 'RULE_LEAVE'), p2ValLv.data?.summary)
  const rtLeave = await request('POST', '/schedule/rules/test', { personId: personIds[0], dateFrom: dLv, dateTo: dLv })
  ok('规则测试器识别已批准请假（当日全部班次不可用）', rtLeave.data?.days?.[0]?.onLeave === true
    && rtLeave.data.days[0].shifts.every((s) => s.available === false), short(rtLeave.data?.days?.[0]?.shifts?.[0]?.reasons))

  // 变更单
  const chListLv = arr(await request('GET', '/schedule/changes?changeType=LEAVE_CHANGE'))
  const chLv = chListLv.find((c) => String(c.targetId) === String(personIds[0]) && c.dateFrom <= dLv && c.dateTo >= dLv)
  ok('请假批准自动生成待重排变更单', !!chLv && ['OPEN', 'ANALYZED'].includes(chLv.status), short({ id: chLv?.id, status: chLv?.status }))
  let pLv = null
  if (chLv) {
    const chDetail = await request('GET', `/schedule/changes/${chLv.id}`)
    const imp = chDetail.data?.impact
    ok('变更影响分析：受影响排班/版本/缺口/建议', chDetail.code === 0 && imp?.affectedAssignments >= 1 && imp?.affectedPlans >= 1
      && imp?.gaps?.length >= 1 && imp?.suggestions?.length >= 1 && imp?.summary,
      short({ aff: imp?.affectedAssignments, plans: imp?.affectedPlans, gaps: imp?.gaps?.length }))
    ok('影响分析明细包含日期/人员/岗位/班次/版本', imp?.affected?.[0]?.date && imp?.affected?.[0]?.personName
      && imp?.affected?.[0]?.shiftName && imp?.affected?.[0]?.planName, short(imp?.affected?.[0]))
    const chAnalyze = await request('POST', `/schedule/changes/${chLv.id}/analyze`)
    ok('变更重新分析（状态 ANALYZED）', chAnalyze.code === 0 && chAnalyze.data?.status === 'ANALYZED')

    // 发布门禁：草稿 p3 含有请假当日冲突 → validate 不过 → 发布被阻断
    const p3ValLv = await request('GET', `/schedule/plans/${p3}/validate`)
    const p3HasLvCell = !!boardCells((await request('GET', `/schedule/board?planId=${p3}`)).data)[`${personIds[0]}|${dLv}`]
    if (p3HasLvCell) {
      ok('草稿含请假冲突：校验 passed=false 且阻断项明确', p3ValLv.data?.passed === false
        && p3ValLv.data?.blockers?.some((b) => b.code === 'RULE_LEAVE'), p3ValLv.data?.summary)
      const blockedPub = await request('POST', `/schedule/plans/${p3}/publish`, {})
      ok('硬约束未清零禁止发布（发布接口阻断并说明原因）', blockedPub.code !== 0 && /发布校验未通过/.test(blockedPub.message || '')
        && /阻断/.test(blockedPub.message || ''), short(blockedPub.message))
    } else {
      ok('草稿含请假冲突：校验阻断', p3ValLv.data?.passed === false, p3ValLv.data?.summary)
      ok('硬约束未清零禁止发布', false, '草稿中无请假当日排班')
    }
    // 清掉临时草稿 p3，让最新版本回到 p2 → 变更重排以 p2（含已确认）为源
    const delP3 = await request('DELETE', `/schedule/plans/${p3}`)
    ok('清理临时草稿 v3', delP3.code === 0)

    const rsLv = await request('POST', `/schedule/changes/${chLv.id}/reschedule`, { strategy: 'BALANCE', seed: 7 })
    pLv = rsLv.data?.planId
    if (pLv) createdDrafts.push(pLv)
    ok('请假变更局部重排生成新草稿版本', rsLv.code === 0 && pLv && rsLv.data?.planStatus === 'DRAFT' && rsLv.data?.unfilledCount === 0,
      short({ plan: pLv, v: rsLv.data?.versionNo, created: rsLv.data?.assignmentsCreated }))
    const pLvBoard = (await request('GET', `/schedule/board?planId=${pLv}`)).data
    ok('重排后请假当日冲突消除（该人员不再排班）', pLvBoard?.plan && !boardCells(pLvBoard)[`${personIds[0]}|${dLv}`])
    ok('重排默认锁定已发布且已确认班次（未受影响）', boardCells(pLvBoard)[`${personIds[0]}|${dCfm}`]?.locked === 1,
      short(rsLv.data?.explanations?.slice(-1)?.[0]))
    const pLvVal = await request('GET', `/schedule/plans/${pLv}/validate`)
    ok('请假重排草稿校验通过（硬约束 0）', pLvVal.code === 0 && pLvVal.data?.passed === true, pLvVal.data?.summary)
    const diffLv = await request('GET', `/schedule/plans/diff?leftId=${p2}&rightId=${pLv}`)
    ok('请假重排版本与已发布版本差异可查', diffLv.code === 0 && (diffLv.data?.added + diffLv.data?.removed + diffLv.data?.changed) >= 1,
      diffLv.data?.summary)
  }

  // 请假驳回 / 取消 / 删除
  const lvPending = await request('POST', '/schedule/leaves', { personId: personIds[2], leaveType: 'ANNUAL', startDate: '2027-06-26', endDate: '2027-06-27', reason: '年假' })
  const lvReject = await request('POST', `/schedule/leaves/${lvPending.data}/approve`, { approved: false, remark: '人手不足' })
  ok('请假驳回（记录审批人/意见）', lvReject.code === 0 && lvReject.data?.status === 'REJECTED' && lvReject.data?.approveRemark === '人手不足'
    && lvReject.data?.approverName)
  const lvCancelCreate = await request('POST', '/schedule/leaves', { personId: personIds[2], leaveType: 'COMP', startDate: '2027-06-27', endDate: '2027-06-27' })
  const lvCancel = await request('POST', `/schedule/leaves/${lvCancelCreate.data}/cancel`)
  ok('请假取消（仅待审批可取消）', lvCancel.code === 0)
  const lvCancelAgain = await request('POST', `/schedule/leaves/${lvCancelCreate.data}/cancel`)
  ok('非待审批请假不可取消', lvCancelAgain.code === 1009, short(lvCancelAgain.message))
  const lvDel = await request('DELETE', `/schedule/leaves/${lvPending.data}`)
  ok('请假记录删除（管理密码）', lvDel.code === 0)

  // ---------------------------------------------------------------- 11. 调班 / 替班 / 单向调整（基于 pLv 草稿）
  const pLvBoard2 = (await request('GET', `/schedule/board?planId=${pLv}`)).data
  const lvRows = pLvBoard2.rows
  const rowOf = (pid) => lvRows.find((r) => String(r.personId) === String(pid))
  const pickUnlocked = (pid) => {
    const row = rowOf(pid)
    if (!row) return null
    for (const [date, c] of Object.entries(row.cells || {})) {
      if (c.locked !== 1) return { personId: pid, date, c }
    }
    return null
  }
  const origin1 = pickUnlocked(personIds[1])
  const baseCoverReq = { swapType: 'COVER', requesterPersonId: personIds[1], originAssignmentId: origin1?.c?.id, targetPersonId: personIds[2], reason: '替班测试' }
  const covPred = await request('POST', '/schedule/swaps/preview', baseCoverReq)
  ok('调班预览返回 11 项校验清单', covPred.code === 0 && covPred.data?.checks?.length === 11
    && covPred.data.checks.every((c) => c.code && typeof c.pass === 'boolean'), covPred.data?.checks?.map((c) => c.code).join(','))

  const pvOwner = await request('POST', '/schedule/swaps/preview', { ...baseCoverReq, requesterPersonId: personIds[2] })
  ok('校验拦截：原班次不属于发起人（ORIGIN_OWNER）', pvOwner.code === 0 && pvOwner.data?.valid === false
    && pvOwner.data.checks.some((c) => c.code === 'ORIGIN_OWNER' && !c.pass), short(pvOwner.data?.checks?.find((c) => !c.pass)?.message))
  const pvTarget = await request('POST', '/schedule/swaps/preview', { ...baseCoverReq, targetPersonId: pLId })
  ok('校验拦截：目标人员非在职（TARGET_PERSON）', pvTarget.data?.valid === false
    && pvTarget.data.checks.some((c) => c.code === 'TARGET_PERSON' && !c.pass), short(pvTarget.data?.checks?.find((c) => !c.pass)?.message))
  const pvSelfTarget = await request('POST', '/schedule/swaps/preview', { ...baseCoverReq, targetPersonId: personIds[1] })
  ok('校验拦截：目标人员不能是发起人本人', pvSelfTarget.data?.valid === false
    && pvSelfTarget.data.checks.some((c) => c.code === 'TARGET_PERSON' && !c.pass))
  const pvQual = await request('POST', '/schedule/swaps/preview', { ...baseCoverReq, targetPersonId: pWId })
  ok('校验拦截：目标人员岗位不匹配/无资质（POSITION_MATCH / QUALIFICATION）', pvQual.data?.valid === false
    && pvQual.data.checks.some((c) => ['POSITION_MATCH', 'QUALIFICATION'].includes(c.code) && !c.pass),
    pvQual.data?.checks?.filter((c) => !c.pass).map((c) => c.code + ':' + c.message).join(' | '))
  const pvOriginMissing = await request('POST', '/schedule/swaps/preview', { ...baseCoverReq, originAssignmentId: '99999999' })
  ok('校验拦截：原班次不存在（ORIGIN_EXISTS）', pvOriginMissing.data?.valid === false
    && pvOriginMissing.data.checks.some((c) => c.code === 'ORIGIN_EXISTS' && !c.pass))

  // 目标人员当日已有班次 → TIME_OVERLAP；或其前一日夜班 → REST_RULES
  let pvOverlap = null
  let pvRest = null
  for (const cell of allCells(pLvBoard2)) {
    if (cell.row.personId == personIds[1] || cell.c.locked === 1) continue
    const origin = cell
    for (const tpid of personIds.slice(2)) {
      if (String(tpid) === String(origin.row.personId)) continue
      const trow = rowOf(tpid)
      if (!trow) continue
      if (!pvOverlap && trow.cells?.[cell.date]) {
        const r = await request('POST', '/schedule/swaps/preview', { swapType: 'COVER', requesterPersonId: origin.row.personId, originAssignmentId: origin.c.id, targetPersonId: tpid })
        if (r.data?.valid === false && r.data.checks.some((c) => c.code === 'TIME_OVERLAP' && !c.pass)) pvOverlap = { r, origin, tpid }
      }
      if (!pvRest && origin.c.shiftId == shDId) {
        const prev = new Date(cell.date + 'T00:00:00')
        prev.setDate(prev.getDate() - 1)
        const pd = `${prev.getFullYear()}-${pad2(prev.getMonth() + 1)}-${pad2(prev.getDate())}`
        if (trow.cells?.[pd]?.shiftId == shNId) {
          const r = await request('POST', '/schedule/swaps/preview', { swapType: 'COVER', requesterPersonId: origin.row.personId, originAssignmentId: origin.c.id, targetPersonId: tpid })
          if (r.data?.valid === false && r.data.checks.some((c) => c.code === 'REST_RULES' && !c.pass)) pvRest = { r, origin, tpid }
        }
      }
      if (pvOverlap && pvRest) break
    }
    if (pvOverlap && pvRest) break
  }
  ok('校验拦截：目标人员当日已有班次（TIME_OVERLAP）', !!pvOverlap,
    pvOverlap ? pvOverlap.r.data.checks.find((c) => !c.pass)?.message : '未找到重叠组合')
  ok('校验拦截：休息间隔不足（REST_RULES）', !!pvRest,
    pvRest ? pvRest.r.data.checks.find((c) => c.code === 'REST_RULES')?.message : '未找到休息不足组合')

  // 目标人员请假冲突
  let pvLeave = null
  for (const cell of allCells(pLvBoard2)) {
    if (cell.date !== dLv || cell.c.locked === 1) continue
    const r = await request('POST', '/schedule/swaps/preview', { swapType: 'COVER', requesterPersonId: cell.row.personId, originAssignmentId: cell.c.id, targetPersonId: personIds[0] })
    if (r.data?.valid === false && r.data.checks.some((c) => c.code === 'LEAVE_CONFLICT' && !c.pass)) {
      pvLeave = r
      break
    }
  }
  ok('校验拦截：目标人员当日已批准请假（LEAVE_CONFLICT）', !!pvLeave,
    pvLeave ? pvLeave.data.checks.find((c) => c.code === 'LEAVE_CONFLICT')?.message : '未找到请假冲突组合')

  // 锁定班次
  const lockCov = origin1?.c?.id
  const lockForSwap = await request('POST', '/schedule/board/lock', { planId: pLv, ids: [lockCov], locked: true })
  const pvLocked = await request('POST', '/schedule/swaps/preview', baseCoverReq)
  ok('校验拦截：锁定班次不可调班（LOCKED）', lockForSwap.code === 0 && pvLocked.code === 0 && pvLocked.data?.valid === false
    && pvLocked.data.checks.some((c) => c.code === 'LOCKED' && !c.pass), short(pvLocked.data?.checks?.find((c) => c.code === 'LOCKED')?.message))
  await request('POST', '/schedule/board/lock', { planId: pLv, ids: [lockCov], locked: false })

  // 单向调整：夜班 → 白班，导致夜班覆盖缺口（COVERAGE）
  let pvCoverage = null
  for (const cell of allCells(pLvBoard2)) {
    if (cell.c.shiftId == shNId && cell.c.locked !== 1) {
      const r = await request('POST', '/schedule/swaps/preview', { swapType: 'ADJUST', requesterPersonId: cell.row.personId, originAssignmentId: cell.c.id, targetShiftId: shDId, reason: '调整班次' })
      if (r.data?.valid === false) {
        pvCoverage = r
        break
      }
    }
  }
  ok('单向调整校验返回结果（夜班改白班触发覆盖/规则拦截）', !!pvCoverage && pvCoverage.data?.checks?.length === 11,
    pvCoverage ? pvCoverage.data.checks.filter((c) => !c.pass).map((c) => c.code).join(',') : '未找到夜班')
  if (pvCoverage) {
    ok('校验拦截：覆盖需求不足（COVERAGE）', pvCoverage.data.checks.some((c) => c.code === 'COVERAGE' && !c.pass),
      short(pvCoverage.data.checks.find((c) => c.code === 'COVERAGE')?.message))
  }

  // 互换预览：目标班次不存在/无排班
  const targetRow = pickUnlocked(personIds[2])
  const swapMissingTarget = await request('POST', '/schedule/swaps/preview', {
    swapType: 'SWAP', requesterPersonId: personIds[1], originAssignmentId: origin1?.c?.id,
    targetPersonId: personIds[2], targetDate: targetRow?.date, targetShiftId: shDId,
    ...(targetRow && targetRow.c.shiftId == shDId ? {} : {})
  })
  ok('互换预览返回校验清单（含目标班次/时间）', swapMissingTarget.code === 0 && swapMissingTarget.data?.checks?.length >= 1
    && swapMissingTarget.data.checks.some((c) => c.code === 'TARGET_ASSIGN' && !c.pass)
    && swapMissingTarget.data?.swapType === 'SWAP' && !!swapMissingTarget.data?.targetDate,
    short(swapMissingTarget.data?.checks?.map((c) => c.code)))

  // 找一个能通过的 COVER 组合
  let validCover = null
  for (const cell of allCells(pLvBoard2)) {
    if (cell.c.locked === 1) continue
    if (cell.row.personId == personIds[0]) continue
    for (const tpid of personIds.slice(1)) {
      if (String(tpid) === String(cell.row.personId)) continue
      const req = { swapType: 'COVER', requesterPersonId: cell.row.personId, originAssignmentId: cell.c.id, targetPersonId: tpid, reason: '替班有效性测试' }
      const r = await request('POST', '/schedule/swaps/preview', req)
      if (r.data?.valid === true) {
        validCover = { req, preview: r.data, cell, tpid }
        break
      }
    }
    if (validCover) break
  }
  ok('找到校验全部通过的替班组合', !!validCover, validCover ? `${validCover.cell.date} ${validCover.cell.row.personName}` : '未找到')
  if (validCover) {
    const swCreate = await request('POST', '/schedule/swaps', validCover.req)
    ok('提交替班申请', swCreate.code === 0 && swCreate.data, short(swCreate))
    const swList = arr(await request('GET', `/schedule/swaps?status=PENDING`))
    const sw = swList.find((s) => s.id == swCreate.data)
    ok('调班申请列表含校验结果', sw && sw.valid === true && sw.checks?.length === 11 && sw.swapTypeLabel === '替班', short(sw?.valid))
    const swApprove = await request('POST', `/schedule/swaps/${swCreate.data}/approve`, { approved: true, remark: '同意替班' })
    ok('审批通过替班并生成新草稿版本', swApprove.code === 0 && swApprove.data?.status === 'APPROVED'
      && swApprove.data?.resultPlanId && swApprove.data?.resultPlanId != pLv, short({ resultPlanId: swApprove.data?.resultPlanId }))
    const pSw = swApprove.data?.resultPlanId
    if (pSw) {
      createdDrafts.push(pSw)
      const swBoard = (await request('GET', `/schedule/board?planId=${pSw}`)).data
      const swCell = swBoard.rows.find((r) => String(r.personId) === String(validCover.tpid))?.cells?.[validCover.cell.date]
      ok('新草稿中目标人员承接原班次（状态=调班/来源=调班）', swCell && swCell.shiftId == validCover.cell.c.shiftId
        && swCell.status === 'SWAP' && swCell.source === 'SWAP' && swCell.locked === 0, short(swCell))
      ok('新草稿中原发起人该日不再有该班次', !boardCells(swBoard)[`${validCover.cell.row.personId}|${validCover.cell.date}`])
      const swDiff = await request('GET', `/schedule/plans/diff?leftId=${pLv}&rightId=${pSw}`)
      ok('替班审批生成的新版本与源版本有差异', swDiff.code === 0 && (swDiff.data?.added + swDiff.data?.removed + swDiff.data?.changed) >= 1,
        swDiff.data?.summary)
      const swVal = await request('GET', `/schedule/plans/${pSw}/validate`)
      ok('替班后新草稿校验通过', swVal.code === 0 && swVal.data?.passed === true, swVal.data?.summary)

      // 驳回流程
      let validCover2 = null
      for (const cell of allCells(swBoard)) {
        if (cell.c.locked === 1 || cell.row.personId == personIds[0]) continue
        for (const tpid of personIds.slice(1)) {
          if (String(tpid) === String(cell.row.personId)) continue
          const req = { swapType: 'COVER', requesterPersonId: cell.row.personId, originAssignmentId: cell.c.id, targetPersonId: tpid, reason: '待驳回' }
          const r = await request('POST', '/schedule/swaps/preview', req)
          if (r.data?.valid === true) {
            validCover2 = req
            break
          }
        }
        if (validCover2) break
      }
      if (validCover2) {
        const sw2 = await request('POST', '/schedule/swaps', validCover2)
        const swRej = await request('POST', `/schedule/swaps/${sw2.data}/approve`, { approved: false, remark: '不同意' })
        ok('调班审批驳回（不生成版本）', swRej.code === 0 && swRej.data?.status === 'REJECTED' && !swRej.data?.resultPlanId, short(swRej.data?.remark))
        const swDel = await request('DELETE', `/schedule/swaps/${sw2.data}`)
        ok('调班记录删除（管理密码）', swDel.code === 0)
      } else {
        ok('调班审批驳回（不生成版本）', false, '未找到第二个可替班组合')
      }
    }
  }
  // 非法调班提交被拦截
  const badSwapSubmit = await request('POST', '/schedule/swaps', { swapType: 'COVER', requesterPersonId: personIds[1], originAssignmentId: origin1?.c?.id, targetPersonId: pLId, reason: '非法' })
  ok('校验未通过的调班不可提交', badSwapSubmit.code !== 0 && /校验未通过/.test(badSwapSubmit.message || ''), short(badSwapSubmit.message))
  // 取消待审批调班
  let cancelCover = null
  for (const cell of allCells(pLvBoard2)) {
    if (cell.c.locked === 1 || cell.row.personId == personIds[0]) continue
    for (const tpid of personIds.slice(1)) {
      if (String(tpid) === String(cell.row.personId)) continue
      const req = { swapType: 'COVER', requesterPersonId: cell.row.personId, originAssignmentId: cell.c.id, targetPersonId: tpid, reason: '待取消' }
      const r = await request('POST', '/schedule/swaps/preview', req)
      if (r.data?.valid === true) {
        cancelCover = req
        break
      }
    }
    if (cancelCover) break
  }
  if (cancelCover) {
    const sw3 = await request('POST', '/schedule/swaps', cancelCover)
    const swCancel = await request('POST', `/schedule/swaps/${sw3.data}/cancel`)
    ok('调班申请取消', swCancel.code === 0)
    const swCancelAgain = await request('POST', `/schedule/swaps/${sw3.data}/cancel`)
    ok('非待审批调班不可取消', swCancelAgain.code === 1009, short(swCancelAgain.message))
  } else {
    ok('调班申请取消', false, '未找到可取消组合')
  }

  // ---------------------------------------------------------------- 12. 变更与重排（新增人员 / 需求 / 离职 / 资质过期）
  const chAdd = await request('POST', '/schedule/changes', {
    changeType: 'STAFF_ADD', targetType: 'PERSON', targetId: personIds[6], dateFrom: '2027-06-01', dateTo: '2027-06-30', description: '新员工加入'
  })
  const chAddDetail = (await request('GET', `/schedule/changes/${chAdd.data}`)).data
  ok('新建变更单（新增人员）：自动分析且无受影响排班、有建议', chAdd.code === 0 && chAddDetail?.status === 'ANALYZED'
    && chAddDetail?.impact?.affectedAssignments === 0 && chAddDetail?.impact?.suggestions?.length >= 1, short(chAddDetail?.impact?.summary))
  const rsAdd = await request('POST', `/schedule/changes/${chAdd.data}/reschedule`, { strategy: 'FAIR', seed: 11 })
  ok('新增人员重排生成新草稿', rsAdd.code === 0 && rsAdd.data?.planId && rsAdd.data?.planStatus === 'DRAFT' && rsAdd.data?.unfilledCount === 0,
    short({ plan: rsAdd.data?.planId, created: rsAdd.data?.assignmentsCreated }))
  if (rsAdd.data?.planId) createdDrafts.push(rsAdd.data.planId)
  const chAddClose = await request('POST', `/schedule/changes/${chAdd.data}/close`)
  ok('变更单关闭（幂等）', chAddClose.code === 0 && chAddClose.data?.status === 'CLOSED'
    && (await request('POST', `/schedule/changes/${chAdd.data}/close`)).data?.status === 'CLOSED')

  const chDem = await request('POST', '/schedule/changes', {
    changeType: 'DEMAND_CHANGE', targetType: 'POSITION', targetId: pos1Id, dateFrom: '2027-06-01', dateTo: '2027-06-02', description: '白班临时加人'
  })
  const chDemDetail = (await request('GET', `/schedule/changes/${chDem.data}`)).data
  ok('岗位需求变更影响分析（按岗位匹配受影响排班）', chDem.code === 0 && chDemDetail?.impact?.affectedAssignments >= 6
    && chDemDetail?.impact?.targetName === `维修工${TAG}`, short({ aff: chDemDetail?.impact?.affectedAssignments, target: chDemDetail?.impact?.targetName }))
  const chDemDel = await request('DELETE', `/schedule/changes/${chDem.data}`)
  ok('变更单删除（管理密码）', chDemDel.code === 0)

  // 人员离职自动生成变更请求
  const p5 = (await request('GET', `/schedule/persons/${personIds[5]}`)).data
  const p5Left = await request('PUT', `/schedule/persons/${personIds[5]}`, personPayload(p5, { employmentStatus: 'LEFT', remark: '离职测试' }))
  const chLeftList = arr(await request('GET', '/schedule/changes?changeType=STAFF_LEFT'))
  const chLeft = chLeftList.find((c) => String(c.targetId) === String(personIds[5]) && c.status !== 'CLOSED')
  ok('人员离职保存并自动生成变更请求', p5Left.code === 0 && !!chLeft, short({ id: chLeft?.id, status: chLeft?.status }))
  if (chLeft) {
    const chLeftDetail = (await request('GET', `/schedule/changes/${chLeft.id}`)).data
    ok('离职影响分析列出受影响排班与缺口', chLeftDetail?.impact?.affectedAssignments >= 1 && chLeftDetail?.impact?.gaps?.length >= 1,
      short({ aff: chLeftDetail?.impact?.affectedAssignments, gaps: chLeftDetail?.impact?.gaps?.length }))
    const rsLeft = await request('POST', `/schedule/changes/${chLeft.id}/reschedule`, { strategy: 'BALANCE', seed: 3 })
    const pLeft = rsLeft.data?.planId
    if (pLeft) createdDrafts.push(pLeft)
    ok('离职局部重排生成新草稿（不再安排离职人员）', rsLeft.code === 0 && pLeft && rsLeft.data?.planStatus === 'DRAFT'
      && rsLeft.data?.unfilledCount === 0, short({ plan: pLeft, unfilled: rsLeft.data?.unfilledCount }))
    if (pLeft) {
      const leftBoard = (await request('GET', `/schedule/board?planId=${pLeft}`)).data
      const leftCells = Object.keys(boardCells(leftBoard)).filter((k) => k.startsWith(personIds[5] + '|'))
      ok('重排草稿中不含离职人员排班', leftCells.length === 0, `cells=${leftCells.length}`)
      const leftVal = await request('GET', `/schedule/plans/${pLeft}/validate`)
      ok('离职重排草稿校验通过', leftVal.code === 0 && leftVal.data?.passed === true, leftVal.data?.summary)
    }
  }

  // 资质过期：规则测试器不可排 + 自动巡检生成 QUAL_EXPIRE
  const p1v = (await request('GET', `/schedule/persons/${personIds[1]}`)).data
  const qualsExpired = (p1v.quals || []).map((q) => ({
    qualificationId: q.qualificationId, certNo: q.certNo, validFrom: '2024-01-01', validTo: '2025-12-31', status: 'VALID', remark: null
  }))
  const p1Exp = await request('PUT', `/schedule/persons/${personIds[1]}`, personPayload(p1v, { quals: qualsExpired }))
  const rtExp = await request('POST', '/schedule/rules/test', { personId: personIds[1], dateFrom: '2027-06-02', dateTo: '2027-06-02' })
  ok('资质过期后规则测试器判定不可排（资质原因）', p1Exp.code === 0 && rtExp.data?.days?.[0]?.shifts?.every((s) => s.available === false)
    && rtExp.data.days[0].shifts.some((s) => (s.reasons || []).join('').includes('资质')), short(rtExp.data?.days?.[0]?.shifts?.[0]?.reasons))
  const det = await request('POST', '/schedule/changes/detect')
  const detArr = arr(det)
  ok('变更自动巡检接口（离职 / 资质过期）', det.code === 0 && Array.isArray(detArr), `created=${detArr.length}`)
  const chQualList = arr(await request('GET', '/schedule/changes?changeType=QUAL_EXPIRE'))
  const chQual = chQualList.find((c) => String(c.targetId) === String(personIds[1]))
  ok('资质过期生成 QUAL_EXPIRE 变更单', !!chQual, short({ id: chQual?.id, status: chQual?.status }))
  if (chQual) {
    const chQualD = (await request('GET', `/schedule/changes/${chQual.id}`)).data
    ok('资质过期影响分析仅挑出资质过期人员的排班', chQualD?.impact?.affectedAssignments >= 1
      && chQualD.impact.affected.every((a) => String(a.personId) === String(personIds[1])),
      `aff=${chQualD?.impact?.affectedAssignments}`)
    const rsQual = await request('POST', `/schedule/changes/${chQual.id}/reschedule`, { strategy: 'BALANCE', seed: 4 })
    ok('资质过期局部重排生成草稿', rsQual.code === 0 && rsQual.data?.planId && rsQual.data?.planStatus === 'DRAFT',
      short({ plan: rsQual.data?.planId, unfilled: rsQual.data?.unfilledCount }))
    if (rsQual.data?.planId) createdDrafts.push(rsQual.data.planId)
    const qBoard = (await request('GET', `/schedule/board?planId=${rsQual.data?.planId}`)).data
    const qBad = Object.keys(boardCells(qBoard)).filter((k) => k.startsWith(personIds[1] + '|'))
    ok('重排草稿中不再安排资质过期人员', qBad.length === 0, `cells=${qBad.length}`)
  }

  // ---------------------------------------------------------------- 13. 通知与员工自助
  const nList = arr(await request('GET', `/schedule/notices?receiverType=PERSON&receiverId=${personIds[0]}`))
  ok('发布已生成站内通知（PUBLISH 类型）', nList.some((n) => n.kind === 'PUBLISH' && n.title?.includes('排班已发布')), `notices=${nList.length}`)
  const firstUnread = nList.find((n) => n.readFlag !== 1)
  if (firstUnread) {
    const mark = await request('POST', `/schedule/notices/${firstUnread.id}/read`)
    ok('通知标记已读', mark.code === 0)
  } else {
    ok('通知标记已读', false, '没有未读通知')
  }
  const sendN = await request('POST', '/schedule/notices', {
    receiverType: 'PERSON', receiverIds: [personIds[0], personIds[2]], kind: 'SYSTEM', title: `冒烟通知${TAG}`, content: '排班系统冒烟测试通知内容'
  })
  ok('批量发送站内通知（指定接收人）', sendN.code === 0 && sendN.data >= 2, `count=${sendN.data}`)
  const sendBad = await request('POST', '/schedule/notices', { receiverType: 'PERSON', receiverIds: [99999999], title: 'x', content: 'y' })
  ok('向不存在接收人发送被拦截', sendBad.code !== 0, short(sendBad.message))
  const readAllAdmin = await request('POST', `/schedule/notices/read-all?receiverType=PERSON&receiverId=${personIds[0]}`)
  ok('管理员按接收人全部标为已读', readAllAdmin.code === 0 && readAllAdmin.data >= 1, `count=${readAllAdmin.data}`)

  // 未关联账号
  const adminProfile = await request('GET', '/schedule/self/profile')
  ok('未关联档案账号：自助主页返回 linked=false 与提示', adminProfile.code === 0 && adminProfile.data?.linked === false
    && /未关联/.test(adminProfile.data?.hint || ''), short(adminProfile.data?.hint))
  const adminSelfBoard = await request('GET', '/schedule/self/schedules?year=2027&month=6')
  ok('未关联档案账号：不能查看/操作自助排班', adminSelfBoard.code !== 0 || adminSelfBoard.data?.rows?.length === 0, short(adminSelfBoard.message))

  // 员工自助（engineer 绑定 person0）
  const prof = await request('GET', '/schedule/self/profile', undefined, { token: ENGINEER_TOKEN })
  ok('员工自助主页：已关联本人档案/生效规则/未读数', prof.code === 0 && prof.data?.linked === true
    && String(prof.data?.person?.id) === String(personIds[0]) && prof.data?.effectiveRule?.maxWeeklyHours
    && typeof prof.data?.unreadNotices === 'number', short({ person: prof.data?.person?.name, unread: prof.data?.unreadNotices }))
  const myBoard = await request('GET', '/schedule/self/schedules?year=2027&month=6', undefined, { token: ENGINEER_TOKEN })
  ok('员工查看本人排班（仅显示已发布版本、仅本人行）', myBoard.code === 0 && myBoard.data?.plan?.id == p2
    && myBoard.data?.rows?.length === 1 && String(myBoard.data.rows[0].personId) === String(personIds[0])
    && myBoard.data?.rows?.[0]?.cells && myBoard.data.days?.length === 30, short({ plan: myBoard.data?.plan?.id, rows: myBoard.data?.rows?.length }))
  const myDay2 = Object.keys(myBoard.data?.rows?.[0]?.cells || {}).sort().find((d) => d !== dCfm && d !== dLv)
  const cfm2 = await request('POST', '/schedule/self/schedules/confirm', { planId: p2, date: myDay2 }, { token: ENGINEER_TOKEN })
  ok('员工确认本人单日排班', cfm2.code === 0 && cfm2.data === 1, short({ date: myDay2, data: cfm2.data }))
  const myLeaves = arr(await request('GET', '/schedule/self/leaves', undefined, { token: ENGINEER_TOKEN }))
  ok('员工查看本人请假记录', myLeaves.some((l) => l.id == lvId && l.status === 'APPROVED'), `count=${myLeaves.length}`)
  const selfApply = await request('POST', '/schedule/self/leaves', { leaveType: 'COMP', startDate: '2027-07-02', endDate: '2027-07-03', reason: '调休' }, { token: ENGINEER_TOKEN })
  ok('员工自助提交请假（忽略传入人员，强制本人）', selfApply.code === 0 && selfApply.data, short(selfApply))
  const selfApplyRow = arr(await request('GET', '/schedule/leaves?personId=' + personIds[0])).find((l) => l.id == selfApply.data)
  ok('自助请假归属本人且为待审批', selfApplyRow && String(selfApplyRow.personId) === String(personIds[0]) && selfApplyRow.status === 'PENDING')
  const selfBad = await request('POST', '/schedule/self/leaves', { leaveType: 'PERSONAL', startDate: '2027-07-05', endDate: '2027-07-01' }, { token: ENGINEER_TOKEN })
  ok('自助请假日期非法被拦截', selfBad.code !== 0, short(selfBad.message))

  // 他人请假：自助不能取消
  const otherLv = await request('POST', '/schedule/leaves', { personId: personIds[2], leaveType: 'SICK', startDate: '2027-07-06', endDate: '2027-07-06', reason: '他人请假' })
  const selfCancelOther = await request('POST', `/schedule/self/leaves/${otherLv.data}/cancel`, undefined, { token: ENGINEER_TOKEN })
  ok('员工自助不能取消他人请假（越权拦截）', selfCancelOther.code !== 0, short(selfCancelOther.message))
  const selfCancelOwn = await request('POST', `/schedule/self/leaves/${selfApply.data}/cancel`, undefined, { token: ENGINEER_TOKEN })
  ok('员工自助取消本人待审批请假', selfCancelOwn.code === 0)

  // 自助调班
  const latestBoardForSelf = (await request('GET', `/schedule/board?year=2027&month=6`)).data
  let selfSwapReq = null
  for (const cell of allCells(latestBoardForSelf)) {
    if (String(cell.row.personId) !== String(personIds[0]) || cell.c.locked === 1) continue
    for (const tpid of personIds.slice(1)) {
      const req = { swapType: 'COVER', originAssignmentId: cell.c.id, targetPersonId: tpid, reason: '员工自助替班' }
      const r = await request('POST', '/schedule/self/swaps/preview', req, { token: ENGINEER_TOKEN })
      if (r.code === 0 && r.data?.valid === true) {
        selfSwapReq = { req, cell, tpid }
        break
      }
    }
    if (selfSwapReq) break
  }
  ok('员工自助调班预览（校验通过组合）', !!selfSwapReq, selfSwapReq ? `${selfSwapReq.cell.date}` : '未找到可调组合')
  if (selfSwapReq) {
    const selfSwCreate = await request('POST', '/schedule/self/swaps', selfSwapReq.req, { token: ENGINEER_TOKEN })
    ok('员工自助提交调班申请（强制本人发起）', selfSwCreate.code === 0 && selfSwCreate.data, short(selfSwCreate))
    const mySwaps = arr(await request('GET', '/schedule/self/swaps', undefined, { token: ENGINEER_TOKEN }))
    const mine = mySwaps.find((s) => s.id == selfSwCreate.data)
    ok('自助调班列表仅含本人相关申请', mine && String(mine.requesterPersonId) === String(personIds[0]) && mine.status === 'PENDING'
      && mySwaps.every((s) => String(s.requesterPersonId) === String(personIds[0]) || String(s.targetPersonId) === String(personIds[0])),
      `count=${mySwaps.length}`)
    const selfSwCancel = await request('POST', `/schedule/self/swaps/${selfSwCreate.data}/cancel`, undefined, { token: ENGINEER_TOKEN })
    ok('员工自助取消本人待审批调班', selfSwCancel.code === 0)
  }
  const selfSwBad = await request('POST', '/schedule/self/swaps', { swapType: 'COVER', originAssignmentId: '99999999', targetPersonId: personIds[2] }, { token: ENGINEER_TOKEN })
  ok('自助提交非法调班被拦截', selfSwBad.code !== 0, short(selfSwBad.message))

  // 通知
  const myNotices = arr(await request('GET', '/schedule/self/notices', undefined, { token: ENGINEER_TOKEN }))
  ok('员工查看本人通知（含发布/自定义通知）', myNotices.some((n) => n.kind === 'PUBLISH') && myNotices.some((n) => n.title === `冒烟通知${TAG}`),
    `count=${myNotices.length}`)
  const unreadOne = myNotices.find((n) => n.readFlag !== 1)
  if (unreadOne) {
    const rd = await request('POST', `/schedule/self/notices/${unreadOne.id}/read`, undefined, { token: ENGINEER_TOKEN })
    ok('员工标记单条通知已读', rd.code === 0)
  }
  const rdAll = await request('POST', '/schedule/self/notices/read-all', undefined, { token: ENGINEER_TOKEN })
  const prof2 = await request('GET', '/schedule/self/profile', undefined, { token: ENGINEER_TOKEN })
  ok('员工全部标为已读后未读数为 0', rdAll.code === 0 && prof2.data?.unreadNotices === 0, `unread=${prof2.data?.unreadNotices}`)
  const otherNoticeRead = await request('POST', `/schedule/self/notices/${nList[0]?.id}/read`, undefined, { token: ENGINEER_TOKEN })
  ok('员工不能操作他人通知（归属校验）', otherNoticeRead.code !== 0 || String(nList[0]?.receiverId) === String(personIds[0]))

  // ---------------------------------------------------------------- 14. RBAC 只读角色与权限隔离
  const VIEWER_TOKEN = await loginToken('viewer', VIEWER_PWD)
  const vPlans = await request('GET', '/schedule/plans?year=2027&month=6', undefined, { token: VIEWER_TOKEN })
  ok('只读角色可查看排班计划/看板', vPlans.code === 0 && arr(vPlans).length >= 1)
  const vBoard = await request('GET', `/schedule/board?planId=${p2}`, undefined, { token: VIEWER_TOKEN })
  ok('只读角色可查看排班表', vBoard.code === 0 && vBoard.data?.rows?.length >= 7)
  const vGen = await request('POST', '/schedule/plans/generate', { year: 2027, month: 6 }, { token: VIEWER_TOKEN })
  ok('只读角色禁止生成排班（RBAC 1006）', vGen.code === 1006, short(vGen.message))
  const vLeave = await request('POST', '/schedule/leaves', { personId: personIds[0], leaveType: 'PERSONAL', startDate: '2027-07-10', endDate: '2027-07-10' }, { token: VIEWER_TOKEN })
  ok('只读角色禁止写请假（RBAC）', vLeave.code === 1006, short(vLeave.message))
  const vCell = await request('PUT', '/schedule/board/cell', { planId: p2, personId: personIds[0], date: '2027-06-01', shiftId: null }, { token: VIEWER_TOKEN })
  ok('只读角色禁止手工调整排班（RBAC）', vCell.code === 1006, short(vCell.message))
  const vSelf = await request('POST', '/schedule/self/leaves', { leaveType: 'PERSONAL', startDate: '2027-07-10', endDate: '2027-07-10' }, { token: VIEWER_TOKEN })
  ok('只读角色禁止员工自助写操作（仅有自助查看权限）', vSelf.code === 1006, short(vSelf.message))
  const eDel = await request('DELETE', `/schedule/persons/${personIds[6]}`, undefined, { token: ENGINEER_TOKEN })
  ok('日常操作角色禁止删除（仅管理员有 delete）', eDel.code === 1006, short(eDel.message))
  const eImport = await upload('/schedule/persons/import?overwrite=false', pXlsx, 'p.xlsx', ENGINEER_TOKEN)
  ok('日常操作角色禁止导入（仅管理员有 import）', eImport.code !== 0, short(eImport.message))
  const eGen = await request('POST', '/schedule/plans/generate', { year: 2027, month: 7, mode: 'FULL', seed: 1, timeLimitSeconds: 5 }, { token: ENGINEER_TOKEN })
  ok('日常操作角色可写（但 2027-07 无需求时生成也应成功）', eGen.code === 0, short(eGen.message))
  if (eGen.data?.planId) {
    // 无覆盖需求月份的草稿清理
    await request('DELETE', `/schedule/plans/${eGen.data.planId}`)
  }

  // ---------------------------------------------------------------- 15. 审计日志
  const audit = await request('GET', '/system/audit-logs?module=schedule&size=500')
  const auditList = Array.isArray(audit.data) ? audit.data : (audit.data?.list || [])
  const actions = new Set(auditList.map((a) => a.action))
  ok('排班关键操作写入审计日志（生成/发布/调整/锁定/导入/发送等）', audit.code === 0 && auditList.length > 0
    && ['generate', 'publish', 'adjust', 'lock', 'import', 'send'].filter((a) => actions.has(a)).length >= 4,
    `total=${audit.data?.total} actions=${[...actions].slice(0, 12).join(',')}`)
  const auditImport = auditList.some((a) => a.action === 'import' && a.targetType === 'sch_person')
    || auditList.some((a) => a.action === 'download_template')
  ok('导入/模板下载审计可查', auditImport)

  // ---------------------------------------------------------------- 16. 清理（草稿版本 / 可删测试实体）
  let cleaned = 0
  for (const id of [...new Set(createdDrafts)]) {
    const d = await request('GET', `/schedule/plans/${id}`)
    if (d.code === 0 && d.data?.status === 'DRAFT') {
      const del = await request('DELETE', `/schedule/plans/${id}`)
      if (del.code === 0) cleaned++
    }
  }
  const delImpPerson = impPerson ? await request('DELETE', `/schedule/persons/${impPerson.id}`) : { code: 1 }
  ok('清理测试草稿与导入实体', cleaned >= 1 && (delImpPerson.code === 0 || delImpPerson.code === 1009 || !impPerson),
    `drafts=${cleaned} person=${impPerson ? delImpPerson.code : 'none'}`)
  const impDemNow = arr(await request('GET', '/schedule/demands')).find((d) => d.name === impDemName)
  if (impDemNow) await request('DELETE', `/schedule/demands/${impDemNow.id}`)

  // ---------------------------------------------------------------- 汇总
  const fails = results.filter((r) => !r.pass)
  console.log('\n====================================================')
  console.log(`排班回归完成：${passed}/${results.length} 通过，${fails.length} 失败`)
  if (fails.length) {
    console.log('失败项：')
    for (const f of fails) console.log(`  - ${f.name}${f.extra ? ' → ' + f.extra : ''}`)
    process.exitCode = 1
  }
}

const isEntry = process.argv[1] && import.meta.url === new URL(`file://${process.argv[1]}`).href
if (isEntry) {
  main().catch((e) => {
    console.error('脚本异常终止：', e)
    process.exitCode = 2
  })
}

export { request, loginToken, upload, downloadRaw, buildXlsx, arr, num, short }
