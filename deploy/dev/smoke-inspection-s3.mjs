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
