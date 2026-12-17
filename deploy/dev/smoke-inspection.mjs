// 点检模块验收回归脚本（20 条验收断言，一条一个 ok()）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-inspection.mjs
// 可用环境变量覆盖：
//   PM_API              默认 http://127.0.0.1:18183/api
//   PM_USER / PM_PWD    默认 admin / Admin@123
//   PM_MANAGE_PWD       默认 Manage@123（修订记录、作废任务要管理态）
//   PM_INSPECTOR / PM_INSPECTOR_PWD   默认 inspector / Inspector@123（只有 view+execute）
//
// 自建数据（全带 [SMK] 标记与时间戳后缀，重复跑互不干扰）：
//   位置 1 个、分类树 C1 → C2 与独立分类 C9；
//   3 台在用设备 + 1 台停用设备（都在 C2 下），另 1 台日检单设备在 C9；
//   3 个项目（NUMBER / CHECK 必拍照 / SINGLE）与 1 套模板；
//   3 条计划：日检（单设备 A5）、周检（分类 C1）、每 3 天（自定义，单设备 A2）；
//   3 张不同尺寸照片（1x1 / 40x30 / 160x120）。
//
// 覆盖范围：docs/点检模块-实施方案.md §8 的 20 条验收断言（断言 1 ~ 断言 20）。
// 脚本作为验收证据时只输出 20 行 PASS/FAIL，其余造数/清理动作不占用 ok()。

import zlib from 'node:zlib'

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || process.env.PM_MANAGE_PASSWORD || 'Manage@123'
const INSPECTOR = process.env.PM_INSPECTOR || 'inspector'
const INSPECTOR_PWD = process.env.PM_INSPECTOR_PWD || 'Inspector@123'

let TOKEN = ''
let INSPECTOR_TOKEN = ''
const results = []

const ok = (name, cond, extra = '') => {
  results.push({ name, pass: !!cond })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

const pad = (n) => String(n).padStart(2, '0')
const now = new Date()
const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
const dayOffset = (n) => {
  const d = new Date(now)
  d.setDate(d.getDate() + n)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
const yesterday0 = `${dayOffset(-1)} 00:00:00`
const tomorrow = dayOffset(1)
const NAME = (x) => `[SMK]${x}-${stamp}`
// Java DayOfWeek.getValue(): 周一=1 … 周日=7；JS getDay(): 周日=0
const weekdayNo = now.getDay() === 0 ? 7 : now.getDay()

// ---------------------------------------------------------------- HTTP 基础

async function request(method, path, body, opts = {}) {
  const headers = {}
  if (opts.auth !== false) headers.Authorization = `Bearer ${opts.token || TOKEN}`
  let payload
  if (body !== undefined && body !== null) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  const text = await r.text()
  try {
    return JSON.parse(text)
  } catch (e) {
    return { raw: text }
  }
}

let lastError = null

/** 取 data；业务失败返回 null 并把 code/message 记在 lastError（断言里要查 code 的场景用 request） */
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
    throw new Error(`${method} ${path} 失败：code=${r.code} ${r.message}`)
  }
  return r.data === undefined ? true : r.data
}

/** multipart 上传（boundary 由 fetch 自己生成，不能走 JSON 化的 request） */
async function upload(path, field, fileName, buffer, mime, extra = {}) {
  const form = new FormData()
  form.append(field, new Blob([buffer], { type: mime }), fileName)
  for (const [k, v] of Object.entries(extra)) form.append(k, v)
  const r = await fetch(BASE + path, {
    method: 'POST',
    headers: { Authorization: `Bearer ${TOKEN}` },
    body: form
  })
  const text = await r.text()
  try {
    return JSON.parse(text)
  } catch (e) {
    return { raw: text }
  }
}

async function login(u, p) {
  const r = await request('POST', '/system/auth/login', { username: u, password: p }, { auth: false })
  if (r.code !== 0) throw new Error(`登录失败 ${u}: ${r.message}`)
  return r.data.token
}

/** H2 的 DATABASE_TO_LOWER=TRUE 会把列名变小写，MariaDB 不会 —— 按忽略大小写取键 */
const val = (row, key) => {
  const k = Object.keys(row).find((x) => x.toLowerCase() === key)
  return k === undefined ? undefined : row[k]
}

// ---------------------------------------------------------------- 测试图片（PNG 编码）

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
  let c = 0xffffffff
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}

const pngChunk = (type, data) => {
  const len = Buffer.alloc(4)
  len.writeUInt32BE(data.length)
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data])
  const crc = Buffer.alloc(4)
  crc.writeUInt32BE(crc32(body))
  return Buffer.concat([len, body, crc])
}

/** 生成合法 RGB PNG（带 8 字节文件头，过服务端文件头校验） */
function makePng(width, height) {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(width, 0)
  ihdr.writeUInt32BE(height, 4)
  ihdr[8] = 8 // bit depth
  ihdr[9] = 2 // color type: RGB
  const raw = Buffer.alloc((width * 3 + 1) * height)
  for (let y = 0; y < height; y++) {
    const off = y * (width * 3 + 1)
    raw[off] = 0 // filter: none
    for (let x = 0; x < width; x++) {
      const p = off + 1 + x * 3
      raw[p] = (x * 37 + y * 11) & 0xff
      raw[p + 1] = (x * 17 + 80) & 0xff
      raw[p + 2] = (y * 29 + 140) & 0xff
    }
  }
  return Buffer.concat([
    sig,
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', zlib.deflateSync(raw)),
    pngChunk('IEND', Buffer.alloc(0))
  ])
}

// ---------------------------------------------------------------- 主流程

async function main() {
  console.log(`== 点检模块验收回归 · ${BASE} · 业务日 ${today} ==`)

  // ================= 共享造数 =================
  TOKEN = await login(USER, PWD)
  const me = await call('GET', '/system/auth/me')
  const adminId = Number(me.userId)
  await call('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  INSPECTOR_TOKEN = await login(INSPECTOR, INSPECTOR_PWD)

  const userPage = await call('GET', `/system/users?keyword=${encodeURIComponent(INSPECTOR)}&page=1&size=20`)
  const inspectorRow = (userPage.list || []).find((u) => u.username === INSPECTOR)
  if (!inspectorRow) throw new Error(`找不到点检员账号 ${INSPECTOR}`)
  const inspectorId = Number(inspectorRow.id)

  // 管理员预留管理态可能已过期的情况：每个需要管理态的步骤前再确认一次（幂等）
  const ensureManage = async () => {
    const st = await call('GET', '/system/manage-auth/status')
    if (!st || st.verified !== true) {
      await call('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
    }
  }

  const loc = Number(await call('POST', '/equipment/locations',
    { code: `SMKLOC-${stamp}`, name: NAME('验收楼层') }))
  const c1 = Number(await call('POST', '/equipment/categories',
    { code: `SMKC1-${stamp}`, name: NAME('空调系统') }))
  const c2 = Number(await call('POST', '/equipment/categories',
    { code: `SMKC2-${stamp}`, name: NAME('冷水机组'), parentId: c1 }))
  const c9 = Number(await call('POST', '/equipment/categories',
    { code: `SMKC9-${stamp}`, name: NAME('给排水') }))

  const mkAsset = async (name, categoryId, extra = {}) =>
    Number(await call('POST', '/equipment/assets',
      Object.assign({ name, categoryId, locationId: loc, status: 'IN_USE' }, extra)))
  const a1 = await mkAsset(NAME('在用电检1'), c2)
  const a2 = await mkAsset(NAME('在用电检2'), c2)
  const a3 = await mkAsset(NAME('在用电检3'), c2)
  const a4 = await mkAsset(NAME('停用设备'), c2, { status: 'STOPPED' })
  const a5 = await mkAsset(NAME('日检设备'), c9)

  const itNum = Number(await call('POST', '/inspection/items', {
    name: NAME('回风温度'), itemType: 'NUMBER', judgeType: 'RANGE', unit: '℃',
    numPrecision: 1, minVal: 16, maxVal: 28, required: 1, photoRequired: 0
  }))
  const itCheck = Number(await call('POST', '/inspection/items', {
    name: NAME('机身清洁'), itemType: 'CHECK', judgeType: 'NORMAL', required: 1, photoRequired: 1
  }))
  const itSingle = Number(await call('POST', '/inspection/items', {
    name: NAME('运行状态'), itemType: 'SINGLE', judgeType: 'OPTION',
    options: [{ v: '正常', ok: true }, { v: '异响', ok: false }], required: 1, photoRequired: 0
  }))

  const tplId = Number(await call('POST', '/inspection/templates', { name: NAME('验收点检模板') }))
  const vers0 = await call('GET', `/inspection/templates/${tplId}/versions`)
  const ver1 = (vers0 || []).find((v) => Number(v.verNo) === 1)
  if (!ver1) throw new Error('模板没有自动生成 v1 草稿')
  const ver1Id = Number(ver1.id)

  await call('PUT', `/inspection/templates/versions/${ver1Id}/items`, [
    { srcItemId: itNum, itemName: NAME('回风温度'), itemType: 'NUMBER', judgeType: 'RANGE',
      unit: '℃', numPrecision: 1, minVal: 16, maxVal: 28, required: 1, photoRequired: 0 },
    { srcItemId: itCheck, itemName: NAME('机身清洁'), itemType: 'CHECK', judgeType: 'NORMAL',
      required: 1, photoRequired: 1 },
    { srcItemId: itSingle, itemName: NAME('运行状态'), itemType: 'SINGLE', judgeType: 'OPTION',
      options: [{ v: '正常', ok: true }, { v: '异响', ok: false }], required: 1, photoRequired: 0 }
  ])

  const tplItems = await call('GET', `/inspection/templates/versions/${ver1Id}/items`)
  const tplOrdered = [...tplItems].sort((a, b) => Number(a.sortNo) - Number(b.sortNo))
  if (tplOrdered.length !== 3) throw new Error(`模板项数量不对：${tplOrdered.length}`)

  /** 按模板项顺序拼提交明细（值 + 可选照片/异常说明） */
  const answers = ({ num = 24, check = 'OK', single = '正常', photoIds = null, remark = null } = {}) =>
    tplOrdered.map((it) => {
      const row = { tplItemId: Number(it.id) }
      if (it.itemType === 'NUMBER') {
        row.valueNum = num
        if (remark) row.remark = remark
      } else if (it.itemType === 'CHECK') {
        row.valueText = check
        if (photoIds) row.photoIds = photoIds
      } else if (it.itemType === 'SINGLE') {
        row.valueJson = JSON.stringify([single])
      }
      return row
    })

  // 3 张不同尺寸的照片（S8-02 测试数据约定）
  const PNG_SIZES = [[1, 1], [40, 30], [160, 120]]
  const photos = []
  for (let i = 0; i < PNG_SIZES.length; i++) {
    const [w, h] = PNG_SIZES[i]
    const up = await upload('/inspection/photos', 'file', `${NAME('验收照')}-${w}x${h}.png`,
      makePng(w, h), 'image/png', { takenAt: `${today} 09:${pad(10 + i)}:00` })
    if (up.code !== 0) throw new Error(`上传照片 ${w}x${h} 失败：code=${up.code} ${up.message}`)
    photos.push(up.data)
  }
  if (new Set(photos.map((p) => Number(p.fileSize))).size !== 3) {
    throw new Error('3 张测试照片的文件大小应各不相同')
  }
  const [p1, p2, p3] = photos

  // ================= 断言 1：发布 v1，ver_no=1 =================
  const pub1 = await request('POST', `/inspection/templates/versions/${ver1Id}/publish`,
    { changeNote: '验收：首次发布（昨天生效，今天任务可用）', effectiveFrom: yesterday0 })
  const versAfter1 = await api('GET', `/inspection/templates/${tplId}/versions`)
  const v1row = (versAfter1 || []).find((v) => Number(v.verNo) === 1)
  ok('断言1 新建项目→建模板→发布 v1，返回 ver_no=1',
    pub1.code === 0 && v1row && Number(v1row.verNo) === 1 && v1row.status === 'PUBLISHED'
      && Number(v1row.itemCount) === 3,
    v1row && `verNo=${v1row.verNo} status=${v1row.status} items=${v1row.itemCount}`)

  // ================= 断言 2：改已发布版本 13001 =================
  const editPub = await request('PUT', `/inspection/templates/versions/${ver1Id}/items`, [
    { itemName: '偷改已发布版本', itemType: 'CHECK', judgeType: 'NORMAL' }
  ])
  ok('断言2 修改已发布版本返回 13001', editPub.code === 13001,
    `code=${editPub.code} ${editPub.message}`)

  // ================= 造数：3 条计划 + 生成今天任务 =================
  const planBase = {
    tplId, runTimes: '08:00', windowStart: '08:00', windowEnd: '23:00',
    crossDay: 0, advanceDays: 0, delayDays: 0, skipWeekend: 0, skipHoliday: 0, active: 1
  }
  const pDayId = Number(await call('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('日检计划'), targetType: 'ASSET', targetId: a5, cycleType: 'DAY',
    effectiveFrom: dayOffset(-1), assigneeType: 'USER', assigneeId: adminId
  })))
  const pWeekId = Number(await call('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('周检计划'), targetType: 'CATEGORY', targetId: c1, cycleType: 'WEEK',
    cycleValue: String(weekdayNo), effectiveFrom: dayOffset(-1), assigneeType: 'KEEPER'
  })))
  const pCustomId = Number(await call('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('三日检计划'), targetType: 'ASSET', targetId: a2, cycleType: 'CUSTOM_DAYS',
    cycleValue: '3', effectiveFrom: today, assigneeType: 'KEEPER'
  })))

  await call('POST', `/inspection/tasks/generate?date=${today}`)

  const tasksOfPlan = async (planId, date = today) => {
    const page = await call('GET', `/inspection/tasks?planId=${planId}&bizDate=${date}&page=1&size=200`)
    return page.list || []
  }
  const dayTasks = await tasksOfPlan(pDayId)
  const tDay = dayTasks.find((t) => Number(t.targetId) === a5)
  if (!tDay) throw new Error('日检计划没有生成 A5 的当天任务')
  const weekTasks = await tasksOfPlan(pWeekId)
  const customTasks = await tasksOfPlan(pCustomId)
  const tCustom = customTasks.find((t) => Number(t.targetId) === a2)
  if (!tCustom) throw new Error('每 3 天计划没有生成 A2 的当天任务')
  const a1WeekTask = weekTasks.find((t) => Number(t.targetId) === a1)
  const a3WeekTask = weekTasks.find((t) => Number(t.targetId) === a3)
  if (!a1WeekTask || !a3WeekTask) throw new Error('周检（分类）计划没有覆盖 A1/A3')

  // ================= 断言 3：另存 v2，effective_from 次日 00:00 =================
  const ver2Id = Number(await call('POST', `/inspection/templates/${tplId}/versions`))
  const versDraft2 = await api('GET', `/inspection/templates/${tplId}/versions`)
  const v2draft = (versDraft2 || []).find((v) => Number(v.id) === ver2Id)
  const pub2 = await request('POST', `/inspection/templates/versions/${ver2Id}/publish`,
    { changeNote: '验收：基于 v1 另存 v2' })
  const versAfter3 = await api('GET', `/inspection/templates/${tplId}/versions`)
  const v2row = (versAfter3 || []).find((v) => Number(v.verNo) === 2)
  const v2eff = String((v2row && v2row.effectiveFrom) || '').replace('T', ' ')
  ok('断言3 基于 v1 另存 v2，effective_from 为次日 00:00',
    v2draft && v2draft.status === 'DRAFT' && !v2draft.effectiveFrom && Number(v2draft.itemCount) === 3
      && pub2.code === 0 && v2row && v2row.status === 'PUBLISHED'
      && v2eff.startsWith(`${tomorrow} 00:00`),
    v2row && `draftItems=${v2draft && v2draft.itemCount} effectiveFrom=${v2row.effectiveFrom}`)

  // ================= 断言 4：当天任务用 v1，次日任务用 v2 =================
  const genTomorrow = await api('POST', `/inspection/tasks/generate?date=${tomorrow}`)
  const dayTasksTomorrow = await tasksOfPlan(pDayId, tomorrow)
  const tDayTomorrow = dayTasksTomorrow.find((t) => Number(t.targetId) === a5)
  ok('断言4 当天任务仍用 v1；次日生成的任务用 v2',
    genTomorrow !== null && tDay && tDayTomorrow
      && Number(tDay.tplVerId) === ver1Id && Number(tDayTomorrow.tplVerId) === ver2Id,
    `today.tplVerId=${tDay && tDay.tplVerId}(v1=${ver1Id}) tomorrow.tplVerId=${tDayTomorrow && tDayTomorrow.tplVerId}(v2=${ver2Id})`)

  // ================= 断言 5：同一计划连跑 3 次，任务数不变 =================
  const countBefore = { day: (await tasksOfPlan(pDayId)).length, week: (await tasksOfPlan(pWeekId)).length, custom: (await tasksOfPlan(pCustomId)).length }
  const gens = []
  for (let i = 0; i < 3; i++) {
    gens.push(await api('POST', `/inspection/tasks/generate?date=${today}`))
  }
  const countAfter = { day: (await tasksOfPlan(pDayId)).length, week: (await tasksOfPlan(pWeekId)).length, custom: (await tasksOfPlan(pCustomId)).length }
  const sameCounts = countBefore.day === countAfter.day && countBefore.week === countAfter.week && countBefore.custom === countAfter.custom
  ok('断言5 同一计划连续生成 3 次，任务数不变',
    gens.every((g) => g !== null && Number(g.created) === 0)
      && gens.every((g) => Number(g.existing) === Number(gens[0].existing))
      && sameCounts,
    `created=${gens.map((g) => g && g.created).join('/')} existing=${gens.map((g) => g && g.existing).join('/')} tasks=${countBefore.day}/${countBefore.week}/${countBefore.custom}→${countAfter.day}/${countAfter.week}/${countAfter.custom}`)

  // ================= 断言 6：分类计划覆盖 3 台在用设备，停用设备不生成 =================
  const countRows = await api('GET', `/inspection/tasks/count-by-plan?date=${today}`)
  const weekTargets = (countRows || [])
    .filter((r) => Number(val(r, 'plan_id')) === pWeekId)
    .map((r) => Number(val(r, 'target_id')))
    .sort((x, y) => x - y)
  const expectTargets = [a1, a2, a3].sort((x, y) => x - y)
  ok('断言6 分类计划覆盖 3 台在用设备，停用设备不生成',
    weekTargets.length === 3 && expectTargets.every((x, i) => x === weekTargets[i])
      && !weekTargets.includes(a4) && !weekTargets.includes(a5),
    `targets=${weekTargets.join(',')} stopped=${a4}`)

  // ================= 断言 7：设备报废后未执行任务变 VOID，原因 DEVICE_STATUS =================
  await ensureManage()
  await call('PUT', `/equipment/assets/${a3}/status`, { status: 'SCRAPPED', reason: '验收断言7：设备报废' })
  const sweep = await api('POST', '/inspection/jobs/device-sweep/run')
  const a3TaskAfter = await api('GET', `/inspection/tasks/${a3WeekTask.id}`)
  ok('断言7 设备报废后，未执行任务变 VOID，原因为 DEVICE_STATUS',
    sweep !== null && a3TaskAfter && a3TaskAfter.status === 'VOID' && a3TaskAfter.voidReason === 'DEVICE_STATUS',
    a3TaskAfter && `voided=${sweep && sweep.voided} status=${a3TaskAfter.status} reason=${a3TaskAfter.voidReason}`)

  // ================= 造数：一条已完成手工任务（供断言 8 / 履历 CHECK 用） =================
  const tDone = Number(await call('POST', '/inspection/tasks',
    { targetId: a1, tplId, bizDate: today, windowStart: '08:00', windowEnd: '23:00' }))
  await call('POST', '/inspection/records', {
    taskId: tDone, clientRecordId: NAME('CLI-setup-done'),
    startedAt: `${today} 09:00:00`, items: answers({ photoIds: [p1.id] })
  })

  // A5 在断言 10 提交前没有点检履历（断言 17 比较基线）
  const a5DetailBefore = await api('GET', `/equipment/assets/${a5}`)
  const a5CheckBefore = ((a5DetailBefore && a5DetailBefore.logs) || []).filter((l) => l.type === 'CHECK').length

  // ================= 断言 8：转派多一条日志；DONE 任务转派 13005 =================
  const beforeLogs = ((await api('GET', `/inspection/tasks/${a1WeekTask.id}`))?.logs || []).length
  await call('POST', `/inspection/tasks/${a1WeekTask.id}/transfer?toUserId=${inspectorId}&note=${encodeURIComponent('验收断言8：转派给点检员')}`)
  const taskAfterTransfer = await api('GET', `/inspection/tasks/${a1WeekTask.id}`)
  const afterLogs = (taskAfterTransfer && taskAfterTransfer.logs) || []
  const trDone = await request('POST', `/inspection/tasks/${tDone}/transfer?toUserId=${inspectorId}`)
  ok('断言8 任务转派后 ins_task_log 多一条；DONE 任务转派返回 13005',
    afterLogs.length === beforeLogs + 1
      && afterLogs[afterLogs.length - 1].action === 'TRANSFER'
      && Number(taskAfterTransfer.assigneeId) === inspectorId
      && trDone.code === 13005,
    `logs ${beforeLogs}→${afterLogs.length} last=${afterLogs[afterLogs.length - 1] && afterLogs[afterLogs.length - 1].action} doneCode=${trDone.code}`)

  // ================= 断言 9：扫码返回设备信息、模板版本与项目列表 =================
  const qrA5 = await api('GET', `/inspection/qr/asset/${a5}`)
  const scan = qrA5 ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qrA5.code)}`) : null
  const scannedTmpl = (scan && scan.template) || {}
  const scannedItems = scannedTmpl.items || []
  ok('断言9 扫码返回设备信息、模板版本与项目列表',
    scan && scan.branch === 'TASK' && Number(scan.assetId) === a5
      && !!scan.eqpNo && !!scan.name && !!scan.categoryName && !!scan.locationName
      && scan.task && scan.task.id != null
      && Number(scannedTmpl.verId) === ver1Id && Number(scannedTmpl.verNo) === 1
      && scannedItems.length === 3
      && Number(scannedItems[0].sortNo) < Number(scannedItems[1].sortNo)
      && Number(scannedItems[1].sortNo) < Number(scannedItems[2].sortNo),
    scan && `branch=${scan.branch} asset=${scan.assetId} v${scannedTmpl.verNo} items=${scannedItems.length}`)
  if (!scan || !scan.task) throw new Error('扫码没有返回可执行任务')
  const tA5 = Number(scan.task.id)

  // ================= 断言 10：数值超上限 NG，并自动建异常单 =================
  await call('POST', `/inspection/tasks/${tA5}/start`)
  const cli10 = NAME('CLI-ng')
  const ngBody = {
    taskId: tA5, clientRecordId: cli10,
    startedAt: `${today} 09:00:00`, clientTime: `${today} 09:05:00`,
    latitude: 31.2304, longitude: 121.4737, accuracy: 12.5, deviceInfo: 'smoke-inspection',
    remark: '验收断言10：数值超上限',
    items: answers({ num: 35, photoIds: [p2.id], remark: '回风温度 35℃，超过上限 28℃' })
  }
  const rec1 = await api('POST', '/inspection/records', ngBody)
  const issuesOfTask = rec1 ? await api('GET', `/inspection/issues?taskId=${tA5}&source=RECORD&page=1&size=20`) : null
  const issue1 = ((issuesOfTask && issuesOfTask.list) || []).find((i) => i.status === 'OPEN') || null
  const ngItem = rec1 && (rec1.items || []).find((i) => i.judge === 'NG')
  ok('断言10 数值超上限判 NG，并自动建异常单',
    rec1 && rec1.result === 'ABNORMAL' && Number(rec1.abnormalCount) === 1
      && ngItem && Number(ngItem.valueNum) === 35
      && issuesOfTask && Number(issuesOfTask.total) === 1
      && issue1 && Number(issue1.targetId) === a5 && issue1.source === 'RECORD',
    rec1 && `result=${rec1.result} abnormal=${rec1.abnormalCount} issue=${issue1 && issue1.issueNo} status=${issue1 && issue1.status}`)
  if (!rec1 || !issue1) throw new Error('断言10 前置数据缺失，后续断言无法继续')

  // ================= 断言 11：photo_required 未拍照提交返回参数错误 =================
  const noPhoto = await request('POST', '/inspection/records', {
    taskId: Number(tCustom.id), clientRecordId: NAME('CLI-nophoto'),
    startedAt: `${today} 09:00:00`, items: answers({ num: 24 })
  })
  ok('断言11 photo_required 未拍照提交返回参数错误',
    noPhoto.code === 13014 && String(noPhoto.message || '').includes('要求拍照'),
    `code=${noPhoto.code} ${noPhoto.message}`)

  // ================= 断言 12：同一 clientRecordId 提交两次，记录只有一条 =================
  const rec1Replay = await request('POST', '/inspection/records', ngBody)
  const recList = await api('GET', `/inspection/records?taskId=${tA5}&page=1&size=20`)
  ok('断言12 同一 clientRecordId 提交两次，记录只有一条',
    rec1Replay.code === 0 && rec1Replay.data && Number(rec1Replay.data.id) === Number(rec1.id)
      && rec1Replay.data.recordNo === rec1.recordNo
      && recList && Number(recList.total) === 1 && Number(recList.list[0].id) === Number(rec1.id),
    rec1Replay.data && `replayId=${rec1Replay.data.id} total=${recList && recList.total}`)

  // ================= 断言 13：他人已完成的任务再提交返回 13005 =================
  const otherSubmit = await request('POST', '/inspection/records', {
    taskId: tA5, clientRecordId: NAME('CLI-other-done'),
    startedAt: `${today} 09:10:00`, items: answers({ num: 24 })
  }, { token: INSPECTOR_TOKEN })
  ok('断言13 他人已完成的任务再提交返回 13005',
    otherSubmit.code === 13005, `code=${otherSubmit.code} ${otherSubmit.message}`)

  // ================= 断言 14：作废任务提交返回 13006 =================
  const tVoid = Number(await call('POST', '/inspection/tasks',
    { targetId: a2, tplId, bizDate: today, windowStart: '08:00', windowEnd: '23:00' }))
  await ensureManage()
  await call('POST', `/inspection/tasks/${tVoid}/void?reason=${encodeURIComponent('验收断言14：作废任务')}`)
  const voidSubmit = await request('POST', '/inspection/records', {
    taskId: tVoid, clientRecordId: NAME('CLI-void'),
    startedAt: `${today} 09:00:00`, items: answers({ num: 24 })
  })
  ok('断言14 作废任务提交返回 13006',
    voidSubmit.code === 13006, `code=${voidSubmit.code} ${voidSubmit.message}`)

  // ================= 断言 15：异常单全链路 + 非法迁移 13011 =================
  const issueId1 = Number(issue1.id)
  const illegal = await request('POST', `/inspection/issues/${issueId1}/start`, {})
  const iAck = await request('POST', `/inspection/issues/${issueId1}/ack`, {})
  const iStart = await request('POST', `/inspection/issues/${issueId1}/start`, {})
  const iResolve = await request('POST', `/inspection/issues/${issueId1}/resolve`,
    { note: '已调整风阀并复测，回风温度 24℃ 正常' })
  const iClose = await request('POST', `/inspection/issues/${issueId1}/close`,
    { note: '复测确认合格，同意关闭' })
  const issueAfter = await api('GET', `/inspection/issues/${issueId1}`)
  const issueActions = ((issueAfter && issueAfter.logs) || []).map((l) => l.action)
  ok('断言15 异常单 OPEN→ACK→PROCESSING→RESOLVED→CLOSED 全通；非法迁移 13011',
    illegal.code === 13011 && iAck.code === 0 && iStart.code === 0
      && iResolve.code === 0 && iClose.code === 0
      && issueAfter && issueAfter.status === 'CLOSED'
      && ['CREATE', 'ACK', 'START', 'RESOLVE', 'CLOSE'].every((x) => issueActions.includes(x)),
    `illegal=${illegal.code} final=${issueAfter && issueAfter.status} logs=${issueActions.join(',')}`)

  // ================= 断言 16：关闭异常无 audit 权限返回 1006 =================
  const manualIssue = await api('POST', '/inspection/issues', {
    targetType: 'ASSET', targetId: a5, title: NAME('人工上报异常'),
    description: '验收断言16：验证关闭异常需要 audit 权限', level: 'HIGH'
  })
  if (!manualIssue) throw new Error('人工上报异常单失败')
  const issueId2 = Number(manualIssue.id)
  await call('POST', `/inspection/issues/${issueId2}/ack`, {})
  await call('POST', `/inspection/issues/${issueId2}/start`, {})
  await call('POST', `/inspection/issues/${issueId2}/resolve`, { note: '现场已处理完毕' })
  const closeByInspector = await request('POST', `/inspection/issues/${issueId2}/close`,
    { note: '点检员尝试关闭' }, { token: INSPECTOR_TOKEN })
  const closeByAdmin = await request('POST', `/inspection/issues/${issueId2}/close`,
    { note: '管理员确认关闭' })
  ok('断言16 关闭异常无 audit 权限返回 1006',
    closeByInspector.code === 1006 && closeByAdmin.code === 0,
    `inspector=${closeByInspector.code} ${closeByInspector.message} / admin=${closeByAdmin.code}`)

  // ================= 断言 17：记录提交后设备履历多一条 CHECK =================
  const a5DetailAfter = await api('GET', `/equipment/assets/${a5}`)
  const a5CheckLogs = ((a5DetailAfter && a5DetailAfter.logs) || []).filter((l) => l.type === 'CHECK')
  const checkHit = a5CheckLogs.find((l) => String(l.reason || '').includes(rec1.recordNo))
  ok('断言17 记录提交后设备履历多一条 CHECK',
    a5CheckLogs.length === a5CheckBefore + 1 && !!checkHit,
    `CHECK ${a5CheckBefore}→${a5CheckLogs.length} hit=${checkHit && checkHit.reason}`)

  // ================= 断言 18：修订后 revision=2，报表只算最新一条 =================
  await ensureManage()
  const fix = await api('POST', `/inspection/records/${rec1.id}/revise`, {
    reason: '验收断言18：读数抄错，35 应为 24，更正',
    items: answers({ num: 24 })
  })
  const oldRec = fix ? await api('GET', `/inspection/records/${rec1.id}`) : null
  const abnReport = await api('GET', `/inspection/reports/abnormal?dateFrom=${today}&dateTo=${today}`)
  const a5Name = (a5DetailAfter && a5DetailAfter.name) || NAME('日检设备')
  const abnRow = ((abnReport && abnReport.rows) || []).find((r) => r.targetName === a5Name)
  ok('断言18 修订后 revision=2，报表只算最新一条',
    fix && Number(fix.revision) === 2 && fix.result === 'NORMAL'
      && oldRec && Number(oldRec.superseded) === 1 && Number(oldRec.supersededBy) === Number(fix.id)
      && abnRow && Number(abnRow.records) === 1 && Number(abnRow.abnormalRecords) === 0
      && Number(abnRow.ngItems) === 0 && Number(abnRow.items) === 3,
    fix && `revision=${fix.revision} result=${fix.result} row=${abnRow ? `${abnRow.records}/${abnRow.abnormalRecords}/${abnRow.ngItems}` : 'missing'}`)

  // ================= 断言 19：报表完成率与任务列表 DONE/有效任务一致 =================
  const completionReport = await api('GET', `/inspection/reports/completion?dateFrom=${today}&dateTo=${today}`)
  const allTasksToday = []
  for (let page = 1; page <= 50; page++) {
    const p = await call('GET', `/inspection/tasks?bizDate=${today}&page=${page}&size=500`)
    const list = p.list || []
    allTasksToday.push(...list)
    if (list.length === 0 || allTasksToday.length >= Number(p.total)) break
  }
  const effectiveTasks = allTasksToday.filter((t) => t.status !== 'VOID')
  const doneCnt = effectiveTasks.filter((t) => t.status === 'DONE').length
  const shouldCnt = effectiveTasks.length
  const rateOf = (done, should) => (should === 0 ? '—' : `${(done * 100 / should).toFixed(1)}%`)
  const expRate = rateOf(doneCnt, shouldCnt)
  const summary19 = (completionReport && completionReport.summary) || {}
  const reportRowByName = new Map(((completionReport && completionReport.rows) || []).map((r) => [r.planName, r]))
  const planNames = [[pDayId, NAME('日检计划')], [pWeekId, NAME('周检计划')], [pCustomId, NAME('三日检计划')]]
  const planChecks = planNames.map(([pid, pname]) => {
    const ts = effectiveTasks.filter((t) => Number(t.planId) === pid)
    const d = ts.filter((t) => t.status === 'DONE').length
    const row = reportRowByName.get(pname)
    return {
      pname,
      should: ts.length,
      done: d,
      rate: rateOf(d, ts.length),
      row,
      match: !!row && Number(row.should) === ts.length && Number(row.done) === d && String(row.doneRate) === rateOf(d, ts.length)
    }
  })
  ok('断言19 报表完成率与任务列表 DONE/有效任务一致',
    completionReport && Number(summary19['应检任务']) === shouldCnt
      && Number(summary19['实检任务']) === doneCnt
      && String(summary19['完成率']) === expRate
      && planChecks.every((c) => c.match),
    `report=${summary19['实检任务']}/${summary19['应检任务']}(${summary19['完成率']}) list=${doneCnt}/${shouldCnt}(${expRate}) plans=${planChecks.map((c) => `${c.match ? 'OK' : 'MISMATCH'}`).join(',')}`)

  // ================= 断言 20：二维码篡改 1 位被拒；旧纯 eqp_no 可扫 =================
  const qr20 = await api('GET', `/inspection/qr/asset/${a5}`)
  const code20 = (qr20 && qr20.code) || ''
  const lastCh = code20.slice(-1)
  const tampered = code20.slice(0, -1) + (lastCh === '0' ? '1' : '0')
  const badScan = await request('GET', `/inspection/qr/scan?code=${encodeURIComponent(tampered)}`)
  const a5Info = await api('GET', `/equipment/assets/${a5}`)
  const legacyScan = a5Info && a5Info.eqpNo
    ? await request('GET', `/inspection/qr/scan?code=${encodeURIComponent(a5Info.eqpNo)}`)
    : { code: -1 }
  ok('断言20 二维码篡改 1 位被拒；旧纯 eqp_no 可扫',
    badScan.code === 13010 && legacyScan.code === 0 && legacyScan.data
      && Number(legacyScan.data.assetId) === a5 && legacyScan.data.via === 'EQP_NO',
    `tampered=${badScan.code} legacy=${legacyScan.data && legacyScan.data.via}`)

  // ================= 汇总 =================
  const pass = results.filter((r) => r.pass).length
  const fail = results.length - pass
  console.log(`\n== ${pass} PASS / ${fail} FAIL ==`)
  if (fail > 0 || results.length !== 20) process.exitCode = 1
}

main().catch((e) => {
  console.error('脚本异常：', e.message)
  process.exitCode = 1
})
