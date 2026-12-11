// 点检 S3 回归：断言 5（连跑 3 次任务数不变）、断言 6（分类计划正确展开，停用设备不生成）
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:8086/api node deploy/dev/smoke-inspection-s3.mjs
//
// 为什么要单独一个脚本：S2 脚本发布的版本是「次日生效」，生成今天的任务时取不到版本。
// 这里自建一个「昨天生效」的模板，数据全带 [S3SMK] 标记，不与 S2 数据纠缠。

const BASE = process.env.PM_API || 'http://127.0.0.1:8086/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
// 改设备状态（报废）要管理态，先过管理密码
const MGMT_PASSWORD = process.env.PM_MANAGE_PASSWORD || 'Manage@123'

let TOKEN = ''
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
const NAME = (x) => `[S3SMK]${x}-${stamp}`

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
  let json
  try { json = JSON.parse(text) } catch (e) { json = { raw: text } }
  return json
}

let lastError = null
async function api(method, path, body, opts) {
  const r = await request(method, path, body, opts)
  if (r.code === 0) { lastError = null; return r.data }
  lastError = { code: r.code, message: r.message }
  return null
}

/** H2 的 DATABASE_TO_LOWER=TRUE 会把列名变小写，MariaDB 不会 —— 取值时按忽略大小写找键 */
const val = (row, key) => {
  const k = Object.keys(row).find((x) => x.toLowerCase() === key)
  return k === undefined ? undefined : row[k]
}

async function login(u, p) {
  const r = await request('POST', '/system/auth/login', { username: u, password: p }, { auth: false })
  if (r.code !== 0) throw new Error(`登录失败 ${u}: ${r.message}`)
  return r.data.token
}

async function main() {
  console.log(`== 点检 S3 回归 · ${BASE} · 业务日 ${today} ==`)
  TOKEN = await login(USER, PWD)
  const me = await api('GET', '/system/auth/me')
  // /system/auth/me 的字段是 userId（字符串，避免前端 JS 精度问题），不是 id
  const meId = me && me.userId != null ? Number(me.userId) : null
  ok('拿到当前用户（做设备责任人用）', meId != null, me && `userId=${me.userId}`)

  // ---------------- 管理态：设备状态变更（报废）需要 ----------------
  const manage = await api('POST', '/system/manage-auth/verify', { password: MGMT_PASSWORD })
  ok('进入管理态（改设备状态用）', manage !== null, lastError && `code=${lastError.code} ${lastError && lastError.message}`)

  // ---------------- 位置（设备必须落位）：设备台账校验必填 ----------------
  const loc = await api('POST', '/equipment/locations', { code: `S3LOC-${stamp}`, name: NAME('测试楼层') })
  ok('建位置（设备落位用）', !!loc, lastError && `code=${lastError.code} ${lastError && lastError.message}`)

  // ---------------- 分类树：C1 → C2，另有独立分类 C9 ----------------
  const c1 = await api('POST', '/equipment/categories', { code: `S3C1-${stamp}`, name: NAME('空调系统') })
  const c2 = c1 ? await api('POST', '/equipment/categories',
    { code: `S3C2-${stamp}`, name: NAME('冷水机组'), parentId: c1 }) : null
  const c9 = await api('POST', '/equipment/categories', { code: `S3C9-${stamp}`, name: NAME('给排水') })
  ok('建分类树 C1 → C2 与独立分类 C9', !!c1 && !!c2 && !!c9, lastError && `code=${lastError.code}`)

  // ---------------- 设备：3 台在用 + 1 台停用 + 1 台 active=0 + 1 台别分类 ----------------
  // AssetSaveRequest 没有 active 字段，停用/报废只能靠 status 表达
  const mkAsset = (name, categoryId, extra = {}) => api('POST', '/equipment/assets',
    Object.assign({ name, categoryId, locationId: loc, status: 'IN_USE' }, extra))

  const a1 = await mkAsset(NAME('在用电检1'), c2, { keeperId: meId })
  const a2 = await mkAsset(NAME('在用电检2'), c2)
  const a3 = await mkAsset(NAME('在用电检3'), c2)
  const a4 = await mkAsset(NAME('停用设备'), c2, { status: 'STOPPED' })
  // 新建设备不能直接是报废状态，先建成在用再走状态变更（顺带覆盖 changeStatus）
  const a5raw = await mkAsset(NAME('报废设备'), c2)
  if (a5raw) {
    await api('PUT', `/equipment/assets/${a5raw}/status`, { status: 'SCRAPPED', reason: 'S3 回归造数' })
  }
  const a5 = a5raw
  const a6 = await mkAsset(NAME('别分类在用'), c9)
  ok('建 6 台设备（3 在用 / 1 停用 / 1 报废 / 1 别分类）',
    [a1, a2, a3, a4, a5, a6].every((x) => x != null),
    lastError && `code=${lastError.code} ${lastError && lastError.message}`)

  // ---------------- 模板：昨天生效的 v1 ----------------
  const itemId = await api('POST', '/inspection/items',
    { name: NAME('回风温度'), itemType: 'NUMBER', judgeType: 'RANGE', unit: '℃', numPrecision: 1, minVal: 16, maxVal: 28 })
  const tplId = itemId ? await api('POST', '/inspection/templates', { name: NAME('S3日检') }) : null
  ok('建项目 + 模板', !!itemId && !!tplId, lastError && `code=${lastError.code} ${lastError && lastError.message}`)
  const vers = tplId ? await api('GET', `/inspection/templates/${tplId}/versions`) : []
  const verId = vers && vers[0] ? vers[0].id : null
  if (verId) {
    await api('PUT', `/inspection/templates/versions/${verId}/items`,
      [{ srcItemId: itemId, itemName: '回风温度', itemType: 'NUMBER', judgeType: 'RANGE', unit: '℃', numPrecision: 1, minVal: 16, maxVal: 28, required: 1 }])
  }
  const pub = verId ? await api('POST', `/inspection/templates/versions/${verId}/publish`,
    { changeNote: 'S3 回归', effectiveFrom: yesterday0 }) : null
  ok('模板 v1 以「昨天 00:00」生效发布（今天要能取到版本）',
    pub !== null, lastError && `code=${lastError.code}`)

  // ---------------- 计划 P1（分类，KEEPER 无兜底）/ P2（单台，指定人） ----------------
  const planBase = {
    tplId,
    runTimes: '08:00',
    windowStart: '08:00',
    windowEnd: '10:00',
    crossDay: 0,
    advanceDays: 0,
    delayDays: 0,
    skipWeekend: 0,
    effectiveFrom: dayOffset(-1),
    active: 1
  }
  const p1 = await api('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('分类日检'), targetType: 'CATEGORY', targetId: c1,
    cycleType: 'DAY', assigneeType: 'KEEPER'
  }))
  ok('建计划 P1（分类 C1 + 每天 + 设备责任人）', !!p1, lastError && `code=${lastError.code} msg=${lastError && lastError.message}`)

  const p2 = await api('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('单台日检'), targetType: 'ASSET', targetId: a6,
    cycleType: 'DAY', assigneeType: 'USER', assigneeId: meId
  }))
  ok('建计划 P2（单台 A6 + 指定人）', !!p2, lastError && `code=${lastError.code} msg=${lastError && lastError.message}`)

  // ---------------- S3-03 重复校验 13012 ----------------
  const dup = await request('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('分类日检-重复'), targetType: 'CATEGORY', targetId: c1,
    cycleType: 'DAY', assigneeType: 'KEEPER'
  }))
  ok('S3-03 同目标同模板同周期同窗口被判重复（13012）', dup.code === 13012, `code=${dup.code}`)

  // ---------------- 断言 5：连跑 3 次，任务数不变 ----------------
  const gens = []
  for (let i = 0; i < 3; i++) {
    gens.push(await api('POST', `/inspection/tasks/generate?date=${today}`))
  }
  ok('断言5 三次生成都成功', gens.every((g) => g != null), gens.map((g) => g && g.existing).join(','))
  const first = gens[0] && Number(gens[0].existing)
  ok('断言5 第一次有新建', gens[0] && Number(gens[0].created) > 0, gens[0] && `created=${gens[0].created}`)
  ok('断言5 第二、三次 created=0（全部命中已有）',
    gens[1] && gens[2] && Number(gens[1].created) === 0 && Number(gens[2].created) === 0,
    gens.slice(1).map((g) => `created=${g && g.created}`).join(','))
  ok('断言5 三次跑完当日任务总数完全一致',
    gens.every((g) => g && Number(g.existing) === first), `existing=${gens.map((g) => g && g.existing).join(' / ')}`)

  // ---------------- 断言 6：分类展开只含在用设备 ----------------
  const rows = await api('GET', `/inspection/tasks/count-by-plan?date=${today}`)
  const targetsOf = (planId) => (rows || [])
    .filter((r) => Number(val(r, 'plan_id')) === Number(planId))
    .map((r) => Number(val(r, 'target_id')))

  const t1 = targetsOf(p1)
  ok('断言6 P1 展开到 3 台在用设备', t1.length === 3, `targets=${t1.join(',')}`)
  ok('断言6 P1 含子分类下的 3 台（A1/A2/A3）',
    [a1, a2, a3].every((id) => t1.includes(Number(id))), `expect=${[a1, a2, a3].join(',')}`)
  ok('断言6 停用设备 A4 未生成任务', !t1.includes(Number(a4)), `a4=${a4}`)
  ok('断言6 报废设备 A5 未生成任务', !t1.includes(Number(a5)), `a5=${a5}`)
  ok('断言6 其他分类的在用设备 A6 不在 P1 里', !t1.includes(Number(a6)), `a6=${a6}`)

  const t2 = targetsOf(p2)
  ok('断言6 P2 只对单台 A6 生成', t2.length === 1 && t2[0] === Number(a6), `targets=${t2.join(',')}`)

  // ---------------- S3-06 执行人解析 ----------------
  const tasks = await api('GET', `/inspection/tasks?bizDate=${today}&planId=${p1}&size=50`)
  const taskOf = (assetId) => (tasks && tasks.list || []).find((t) => Number(t.targetId) === Number(assetId))
  const tA1 = taskOf(a1)
  const tA2 = taskOf(a2)
  ok('S3-06 KEEPER 解析出设备责任人（A1 → 当前用户）',
    tA1 && Number(tA1.assigneeId) === Number(meId), tA1 && `assignee=${tA1.assigneeName}/${tA1.assigneeId}`)
  ok('S3-06 责任人缺失且无兜底 → 待认领（A2）',
    tA2 && tA2.unassigned === true, tA2 && `assignee=${tA2.assigneeName}/${tA2.assigneeId}`)

  // ---------------- S3-10 任务号（真库端到端） ----------------
  const all = await api('GET', `/inspection/tasks?bizDate=${today}&size=50`)
  const nos = (all && all.list || []).map((t) => t.taskNo)
  const dayCompact = today.replace(/-/g, '')
  ok('S3-10 任务号形如 DJ-yyyyMMdd-0001',
    nos.length > 0 && nos.every((n) => new RegExp(`^DJ-${dayCompact}-\\d{4,}$`).test(n)),
    nos.slice(0, 4).join(','))
  ok('S3-10 同日序号从 0001 起（空库首轮）',
    nos.includes(`DJ-${dayCompact}-0001`) && new Set(nos).size === nos.length,
    `count=${nos.length} uniq=${new Set(nos).size}`)

  // ---------------- S3-03 六种周期都能存下来并回显 ----------------
  const catIds = new Set([Number(c2), Number(c9)])
  const cycleCases = [
    { type: 'DAY', value: null, target: a1, expect: '每天' },
    { type: 'WEEK', value: '1,3,5', target: a2, expect: '每周周一、周三、周五' },
    { type: 'HALF_MONTH', value: null, target: a3, expect: '每月 1、16 号' },
    { type: 'MONTH', value: '15', target: a6, expect: '每月 15 号' },
    { type: 'QUARTER', value: '1,4,7,10@10', target: c2, expect: '每季首月（1/4/7/10 月）10 号' },
    { type: 'CUSTOM_DAYS', value: '5', target: c9, expect: '每 5 天' }
  ]
  const cycleSaved = []
  for (const c of cycleCases) {
    const id = await api('POST', '/inspection/plans', Object.assign({}, planBase, {
      name: NAME('周期-' + c.type),
      targetType: catIds.has(Number(c.target)) ? 'CATEGORY' : 'ASSET',
      targetId: c.target,
      cycleType: c.type,
      cycleValue: c.value,
      assigneeType: 'KEEPER'
    }))
    const row = id ? await api('GET', `/inspection/plans/${id}`) : null
    cycleSaved.push({ c, row })
  }
  ok('S3-03 六种周期都能保存并回显 cycleText',
    cycleSaved.every((s) => s.row && s.row.cycleText === s.c.expect),
    cycleSaved.map((s) => `${s.c.type}=${s.row ? s.row.cycleText : 'null'}`).join(' | '))

  // ---------------- S3-09 / S3-13：任务操作与操作轨迹（断言 8、14） ----------------
  const u2 = await api('POST', '/system/users', {
    username: `s3smk${stamp}`,
    realName: NAME('回归执行人'),
    password: 'Smoke@123456',
    status: 1
  })
  ok('S3-09 建第二个用户（转派目标）', !!u2, lastError && `code=${lastError.code} ${lastError.message}`)

  const taskOfAsset = async (assetId) => {
    const page = await api('GET', `/inspection/tasks?bizDate=${today}&targetId=${assetId}&size=5`)
    return page && page.list && page.list[0] ? page.list[0] : null
  }
  const logsOf = async (id) => {
    const d = await api('GET', `/inspection/tasks/${id}`)
    return (d && d.logs) || []
  }

  const nA1 = await taskOfAsset(a1)   // PENDING、责任人=我 → 转派、作废
  const nA2 = await taskOfAsset(a2)   // PENDING、待认领 → 留给断言 7 被设备巡检作废
  const nA3 = await taskOfAsset(a3)   // PENDING、待认领 → 认领 → 开始（执行中，断言 7 不该动它）
  ok('S3-09 取到 A1/A2/A3 三条任务', !!nA1 && !!nA2 && !!nA3,
    `${nA1 && nA1.taskNo} / ${nA2 && nA2.taskNo} / ${nA3 && nA3.taskNo}`)
  ok('断言8 生成时已写一条 CREATE 日志',
    (await logsOf(nA1.id)).some((l) => l.action === 'CREATE'),
    (await logsOf(nA1.id)).map((l) => l.action).join(','))

  // 断言 8：转派后日志多一条
  const before = (await logsOf(nA1.id)).length
  const tr = await request('POST', `/inspection/tasks/${nA1.id}/transfer?toUserId=${u2}`)
  const afterTr = await logsOf(nA1.id)
  ok('断言8 转派后日志多一条且动作是 TRANSFER',
    tr.code === 0 && afterTr.length === before + 1 && afterTr[afterTr.length - 1].action === 'TRANSFER',
    `logs ${before} → ${afterTr.length}，最后一条=${afterTr.length ? afterTr[afterTr.length - 1].action : 'null'}`)
  ok('断言8 转派日志记了「原执行人 → 新执行人」',
    afterTr.length > 0 && String(afterTr[afterTr.length - 1].note || '').includes('回归执行人'),
    afterTr.length ? afterTr[afterTr.length - 1].note : '')

  // 认领 + 开始（A3）
  const claim = await request('POST', `/inspection/tasks/${nA3.id}/claim`)
  const afterClaim = await logsOf(nA3.id)
  ok('S3-09 认领写 CLAIM 日志、执行人变成当前用户',
    claim.code === 0 && afterClaim[afterClaim.length - 1].action === 'CLAIM'
      && Number((await taskOfAsset(a3)).assigneeId) === Number(meId),
    claim.code === 0 ? afterClaim[afterClaim.length - 1].action : `code=${claim.code}`)

  const st = await request('POST', `/inspection/tasks/${nA3.id}/start`)
  const afterStart = await logsOf(nA3.id)
  const stAgain = await request('POST', `/inspection/tasks/${nA3.id}/start`)
  ok('S3-09 开始执行：PENDING → IN_PROGRESS，写 START 日志',
    st.code === 0 && (await taskOfAsset(a3)).status === 'IN_PROGRESS'
      && afterStart[afterStart.length - 1].action === 'START',
    `status=${(await taskOfAsset(a3)).status} last=${afterStart[afterStart.length - 1].action}`)
  ok('S3-09 重复开始幂等：不报错、不重复写日志',
    stAgain.code === 0 && (await logsOf(nA3.id)).length === afterStart.length,
    `code=${stAgain.code} logs=${(await logsOf(nA3.id)).length}`)

  // 断言 14 口径：非 PENDING 一律 13005（DONE 在 S4 才有提交接口，走的是同一分支）
  const trDoing = await request('POST', `/inspection/tasks/${nA3.id}/transfer?toUserId=${u2}`)
  ok('断言14 执行中的任务转派被拒（13005）', trDoing.code === 13005, `code=${trDoing.code} ${trDoing.message}`)

  // 作废（需管理态，脚本开头已进入）→ 作废后再转派仍是 13005
  const voidRes = await request('POST', `/inspection/tasks/${nA1.id}/void?reason=${encodeURIComponent('S3 回归人工作废')}`)
  const afterVoid = await logsOf(nA1.id)
  ok('S3-09 作废写 VOID 日志、状态变已作废',
    voidRes.code === 0 && (await taskOfAsset(a1)).status === 'VOID'
      && afterVoid[afterVoid.length - 1].action === 'VOID',
    `code=${voidRes.code} status=${(await taskOfAsset(a1)).status}`)
  const trVoid = await request('POST', `/inspection/tasks/${nA1.id}/transfer?toUserId=${u2}`)
  ok('断言14 已作废的任务转派被拒（13005）', trVoid.code === 13005, `code=${trVoid.code} ${trVoid.message}`)

  // ---------------- 断言 7 / S3-08：设备报废后未执行任务作废，执行中的不动 ----------------
  await api('PUT', `/equipment/assets/${a2}/status`, { status: 'SCRAPPED', reason: '断言7 造数' })
  await api('PUT', `/equipment/assets/${a3}/status`, { status: 'SCRAPPED', reason: '断言7 造数' })
  const sweep = await api('POST', '/inspection/jobs/device-sweep/run')
  const tA2after = await taskOfAsset(a2)
  const tA3after = await taskOfAsset(a3)
  ok('断言7 报废设备的未执行任务变 VOID，原因 DEVICE_STATUS',
    tA2after && tA2after.status === 'VOID' && tA2after.voidReason === 'DEVICE_STATUS',
    tA2after && `status=${tA2after.status} reason=${tA2after.voidReason}`)
  ok('S3-08 执行中的任务不被设备巡检作废',
    tA3after && tA3after.status === 'IN_PROGRESS',
    tA3after && `status=${tA3after.status}`)
  ok('S3-08 巡检同时写了 VOID 日志（可追溯为什么被作废）',
    (await logsOf(a2 ? nA2.id : 0)).some((l) => l.action === 'VOID'),
    nA2 && (await logsOf(nA2.id)).map((l) => l.action).join(','))
  ok('S3-08 巡检返回作废条数 >= 1', sweep && Number(sweep.voided) >= 1, sweep && `voided=${sweep.voided}`)

  // ---------------- 断言 20 / S3-11 / S3-12：二维码签名与重生成 ----------------
  const qr = await api('GET', `/inspection/qr/asset/${a1}`)
  ok('S3-11 取码格式 IFM1|A|{assetId}|{16 位 hex}',
    qr && new RegExp(`^IFM1\\|A\\|${a1}\\|[0-9a-f]{16}$`).test(qr.code), qr && qr.code)

  const scanned = qr ? await api('GET', `/inspection/qr/scan?code=${encodeURIComponent(qr.code)}`) : null
  ok('断言20 签名标签能扫出设备（via=SIGNED）',
    scanned && Number(scanned.assetId) === Number(a1) && scanned.via === 'SIGNED',
    scanned && `asset=${scanned.assetId} via=${scanned.via}`)

  const last = qr ? qr.code.slice(-1) : '0'
  const tampered = qr ? qr.code.slice(0, -1) + (last === '0' ? '1' : '0') : 'x'
  const bad = await request('GET', `/inspection/qr/scan?code=${encodeURIComponent(tampered)}`)
  ok('断言20 签名改 1 位被拒（13010）', bad.code === 13010, `code=${bad.code} ${bad.message}`)

  const a1Detail = await api('GET', `/equipment/assets/${a1}`)
  const legacy = a1Detail && a1Detail.eqpNo
    ? await api('GET', `/inspection/qr/scan?code=${encodeURIComponent(a1Detail.eqpNo)}`) : null
  ok('断言20 旧标签（纯 eqp_no）也能扫出设备',
    legacy && Number(legacy.assetId) === Number(a1) && legacy.via === 'EQP_NO',
    legacy ? `eqpNo=${a1Detail.eqpNo} via=${legacy.via}` : `eqpNo=${a1Detail && a1Detail.eqpNo}`)

  const regen = await api('POST', `/inspection/qr/asset/${a1}/regenerate`)
  const oldAfter = qr ? await request('GET', `/inspection/qr/scan?code=${encodeURIComponent(qr.code)}`) : { code: -1 }
  ok('S3-12 重生成后 qr_ver +1，旧标签立即失效（13010）',
    regen && qr && Number(regen.qrVer) === Number(qr.qrVer) + 1 && oldAfter.code === 13010,
    `qrVer ${qr && qr.qrVer} → ${regen && regen.qrVer}，旧码 code=${oldAfter.code}`)

  const qr2 = await api('GET', `/inspection/qr/asset/${a1}`)
  const scanned2 = qr2 ? await api('GET', `/inspection/qr/scan?code=${encodeURIComponent(qr2.code)}`) : null
  ok('S3-12 新标签可正常扫码', scanned2 && Number(scanned2.assetId) === Number(a1), qr2 && qr2.code)

  const batch = await api('POST', '/inspection/qr/batch', [a1, a2])
  ok('S3-11 批量取码跳过不可用设备（a2 已报废）',
    Array.isArray(batch) && batch.length === 1 && Number(batch[0].assetId) === Number(a1),
    `返回 ${Array.isArray(batch) ? batch.length : 'null'} 条`)

  const notInUse = await request('GET', `/inspection/qr/asset/${a2}`)
  ok('S3-11 报废设备单台取码被拒（存 13003）', notInUse.code === 13003, `code=${notInUse.code} ${notInUse.message}`)

  // ---------------- 断言 4：当天任务仍用 v1，次日任务用 v2 ----------------
  const verId2 = await api('POST', `/inspection/templates/${tplId}/versions`)
  const pub2 = verId2
    ? await api('POST', `/inspection/templates/versions/${verId2}/publish`, { changeNote: 'S3 断言4 造 v2' })
    : null
  ok('断言4 基于 v1 另存 v2 并发布（不传 effective_from，默认次日 00:00）',
    !!verId2 && pub2 !== null, lastError && `code=${lastError.code} ${lastError.message}`)

  const tomorrow = dayOffset(1)
  await api('POST', `/inspection/tasks/generate?date=${tomorrow}`)
  const a6Today = await api('GET', `/inspection/tasks?bizDate=${today}&targetId=${a6}&size=5`)
  const a6Tomorrow = await api('GET', `/inspection/tasks?bizDate=${tomorrow}&targetId=${a6}&size=5`)
  const todayVer = a6Today && a6Today.list[0] && a6Today.list[0].tplVerId
  const tomorrowVer = a6Tomorrow && a6Tomorrow.list[0] && a6Tomorrow.list[0].tplVerId
  ok('断言4 业务日当天的任务仍指向 v1',
    Number(todayVer) === Number(verId), `today.tplVerId=${todayVer} v1=${verId}`)
  ok('断言4 业务日次日的任务指向 v2',
    Number(tomorrowVer) === Number(verId2), `tomorrow.tplVerId=${tomorrowVer} v2=${verId2}`)

  // ---------------- 汇总 ----------------
  const pass = results.filter((r) => r.pass).length
  const fail = results.length - pass
  console.log(`\n== ${pass} PASS / ${fail} FAIL ==`)
  if (fail > 0) process.exitCode = 1
}

main().catch((e) => {
  console.error('脚本异常：', e)
  process.exitCode = 1
})
