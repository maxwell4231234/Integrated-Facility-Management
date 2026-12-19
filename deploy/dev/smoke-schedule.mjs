// 排班管理模块接口回归脚本（新规则版，195 项断言）
//
// 新口径：
//   · 需求人数 = sch_demand（岗位 × 班次 × 星期），不再由班次 required_count 决定
//   · 岗位自带休息规则：MONTH_REST 月休N天 / CYCLE 上X休Y / WEEKEND 固定星期休
//   · 请假只标缺口与待替岗，系统不自动找人顶班
//   · 人工 POST /schedule/schedules/substitute 指定替岗人后，缺口/待替岗自动重算
//   · 运行岗轮转优化：班次块轮转（白/中/夜均等 + 少倒班）、参考上月尾部排班（跨月连续）
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-schedule.mjs
// 可覆盖：PM_API / PM_USER / PM_PWD / PM_MANAGE_PWD
//         PM_SCH_MONTH（主场景月份，默认 2027-06）
//         PM_SCH_ROT_MONTH（轮转 A/B 首月，默认 2027-03，自动取下一个月做跨月验证）
//
// 脚本自带唯一后缀，可重复执行；自己创建的岗位/人员/班次/需求会在收尾时清理，
// 断言全部按「本次创建的 postId / shiftId」局部作用域计算，不受演示数据干扰。
// 轮转 A/B 在独立月份建立隔离场景（1 岗位 / 12 人 / 白中夜各 2 人每天），跑完自清。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
const [YEAR, MONTH] = (process.env.PM_SCH_MONTH || '2027-06').split('-').map(Number)
const DAY_COUNT = new Date(YEAR, MONTH, 0).getDate()
const isoWeekday = (d) => { const w = new Date(YEAR, MONTH - 1, d).getDay(); return w === 0 ? 7 : w }
const pad = (n) => String(n).padStart(2, '0')

let TOKEN = ''
const results = []
function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}
async function api(method, path, body, raw) {
  const headers = { Authorization: `Bearer ${TOKEN}` }
  let payload
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (raw) return { status: r.status, headers: r.headers, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
const jump = (o) => o?.data
async function apiAs(method, path, body, token) {
  const headers = { Authorization: `Bearer ${token}` }
  let payload
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  return r.json().catch(() => ({}))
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
const suffix = String(Date.now()).slice(-5)
const tag = `S${suffix}`
const own = (list, ids) => (list || []).filter((x) => ids.includes(x.postId))
const cellOf = (matrix, staffId, day) => {
  const r = (matrix.rows || []).find((x) => x.staffId === staffId)
  return r?.cells?.[day] || r?.cells?.[String(day)]
}

// 需求数组：索引 0=周一 … 6=周日
const D = {
  month:  { 白: [2, 2, 2, 2, 2, 1, 1] },
  cycle:  { 白: [1, 1, 1, 1, 1, 1, 1], 中: [1, 1, 1, 1, 1, 1, 1] },
  weekend:{ 白: [1, 1, 1, 1, 1, 0, 0] },
  leave:  { 白: [2, 2, 2, 2, 2, 0, 0] }
}
let shiftIds = {}
function demands(rows) {
  const out = []
  for (const [shift, counts] of Object.entries(rows)) {
    counts.forEach((c, i) => out.push({ shiftId: shiftIds[shift], weekday: i + 1, requiredCount: c }))
  }
  return out
}
/** 按「岗位 × 班次 × 星期」算出本月理论需求人天 */
function expectedNeed() {
  let total = 0
  for (const rows of Object.values(D)) {
    for (const counts of Object.values(rows)) {
      for (let d = 1; d <= DAY_COUNT; d++) total += counts[isoWeekday(d) - 1]
    }
  }
  return total
}

// ---------------------------------------------------------------- 登录 / 清场
const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
TOKEN = jump(login)?.token
ok('登录获取 token', !!TOKEN)
const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('管理密码验证', mv.code === 0)

// S4-08 入参边界：非法年月返回 1001（不是 500），缺省仍取当前年月
const badYear0 = await api('GET', '/schedule/schedules?year=0&month=1')
ok('matrix year=0 返回 1001', badYear0.code === 1001, `${badYear0.code} ${badYear0.message}`)
const badYearNeg = await api('GET', '/schedule/schedules?year=-1&month=1')
ok('matrix year=-1 返回 1001', badYearNeg.code === 1001, `${badYearNeg.code} ${badYearNeg.message}`)
const badMonth13 = await api('GET', '/schedule/schedules?year=2027&month=13')
ok('matrix month=13 返回 1001', badMonth13.code === 1001, `${badMonth13.code} ${badMonth13.message}`)
const badMonth0 = await api('GET', '/schedule/schedules?year=2027&month=0')
ok('matrix month=0 返回 1001', badMonth0.code === 1001, `${badMonth0.code} ${badMonth0.message}`)
const badVerYear = await api('GET', '/schedule/versions?year=0&month=1')
ok('版本列表 year=0 返回 1001', badVerYear.code === 1001, `${badVerYear.code} ${badVerYear.message}`)
const badGenMonth = await api('POST', '/schedule/schedules/generate', { year: 2027, month: 13 })
ok('generate month=13 返回 1001', badGenMonth.code === 1001, `${badGenMonth.code} ${badGenMonth.message}`)
const badResetYear = await api('DELETE', '/schedule/schedules?year=0&month=1')
ok('reset year=0 返回 1001', badResetYear.code === 1001, `${badResetYear.code} ${badResetYear.message}`)
const defaultMx = await api('GET', '/schedule/schedules')
ok('matrix 缺省年月仍取当前月', defaultMx.code === 0 && jump(defaultMx)?.month === new Date().getMonth() + 1, `${defaultMx.code} ${jump(defaultMx)?.year}-${jump(defaultMx)?.month}`)

const preReset = await api('DELETE', `/schedule/schedules?year=${YEAR}&month=${MONTH}`)
ok('清空回归月份（可重复执行）', preReset.code === 0 || /不需要清空/.test(preReset.message || ''), preReset.message)

// ---------------------------------------------------------------- 字典 / 标签
const labels = jump(await api('GET', '/schedule/meta/labels'))
ok('labels 暴露状态/动作/来源', labels.statuses?.length === 3 && labels.actions?.length === 4 && labels.sources?.length === 2)
ok('labels 动作含 CLEAR 清空', labels.actions?.some((a) => a.value === 'CLEAR' && a.label === '清空'), labels.actions?.map((a) => a.value).join(','))
ok('labels 暴露三种岗位休息规则', labels.ruleTypes?.length === 3 &&
  ['MONTH_REST', 'CYCLE', 'WEEKEND'].every((t) => labels.ruleTypes.some((r) => r.value === t)),
  labels.ruleTypes?.map((r) => r.value).join(','))
ok('labels 暴露周一~周日 7 项', labels.weekdays?.length === 7 && labels.weekdays[6].label === '周日')

const dictRule = jump(await api('GET', '/system/dict/sch_rule_type'))
const dictWeek = jump(await api('GET', '/system/dict/sch_weekday'))
ok('字典 sch_rule_type 已初始化', Array.isArray(dictRule) && dictRule.length === 3)
ok('字典 sch_weekday 已初始化', Array.isArray(dictWeek) && dictWeek.length === 7)

const meta = jump(await api('GET', '/schedule/meta'))
ok('meta 汇总岗位/人员/班次/默认约束',
  Array.isArray(meta.posts) && Array.isArray(meta.staffs) && Array.isArray(meta.shifts) && meta.colors?.length === 6,
  `${meta.posts?.length}/${meta.staffs?.length}/${meta.shifts?.length}`)
ok('默认约束 连续 6 天 / 每周休 1 天 / 一天一班',
  meta.defaults?.maxContinuous === 6 && meta.defaults?.weeklyRest === 1 && meta.defaults?.maxShiftPerDay === 1)

// ---------------------------------------------------------------- 班次
shiftIds.白 = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-白班`, shortName: '白', startTime: '08:00', endTime: '16:00',
  color: '#409eff', requiredCount: 2, sortNo: 1, active: 1
}))
shiftIds.中 = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-中班`, shortName: '中', startTime: '16:00', endTime: '00:00', crossDay: 1,
  color: '#e6a23c', requiredCount: 1, sortNo: 2, active: 1
}))
ok('新增白班/中班 2 个班次', !!(shiftIds.白 && shiftIds.中))
const shiftList = jump(await api('GET', '/schedule/shifts'))
ok('跨天班次时间标签带「次日」',
  shiftList.find((s) => s.id === shiftIds.中)?.timeLabel === '16:00-次日 00:00',
  shiftList.find((s) => s.id === shiftIds.中)?.timeLabel)
ok('班次的 required_count 只是默认人数，不再决定排班人数',
  shiftList.find((s) => s.id === shiftIds.白)?.requiredCount === 2)

// ---------------------------------------------------------------- 岗位 + 需求矩阵 + 休息规则
const postDefs = [
  { key: 'month', name: `${tag}-月休岗`, ruleType: 'MONTH_REST', monthRest: 4, staff: 4 },
  { key: 'cycle', name: `${tag}-轮转岗`, ruleType: 'CYCLE', cycleWork: 2, cycleRest: 1, staff: 4 },
  { key: 'weekend', name: `${tag}-周末休岗`, ruleType: 'WEEKEND', restWeekdays: '6,7', staff: 2 },
  { key: 'leave', name: `${tag}-请假岗`, ruleType: 'MONTH_REST', monthRest: 0, staff: 2 }
]
const postIds = {}
for (const p of postDefs) {
  postIds[p.key] = jump(await api('POST', '/schedule/posts', {
    name: p.name, requiredCount: p.staff, schedulable: 1, sortNo: 1, active: 1,
    ruleType: p.ruleType, cycleWork: p.cycleWork ?? 5, cycleRest: p.cycleRest ?? 2,
    monthRest: p.monthRest ?? 4, restWeekdays: p.restWeekdays ?? '6,7',
    demands: demands(D[p.key]), remark: '回归脚本创建'
  }))
}
ok('新增 4 个岗位（三种休息规则）并同时保存需求矩阵',
  Object.values(postIds).every(Boolean), Object.values(postIds).join(','))

const postOff = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-不参与`, requiredCount: 1, schedulable: 0, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0, demands: []
}))
ok('新增不参与排班的岗位', !!postOff)

const dup = await api('POST', '/schedule/posts', { name: `${tag}-月休岗`, requiredCount: 1 })
ok('岗位重名被拒', dup.code !== 0 && /已存在/.test(dup.message || ''), `${dup.code} ${dup.message}`)

const badRule = await api('POST', '/schedule/posts', {
  name: `${tag}-非法规则`, requiredCount: 1, ruleType: 'NO_SUCH_RULE', demands: []
})
ok('未知休息规则被拒', badRule.code !== 0 && /未知/.test(badRule.message || ''), badRule.message)

const badWeekday = await api('POST', '/schedule/posts', {
  name: `${tag}-非法星期`, requiredCount: 1, ruleType: 'MONTH_REST',
  demands: [{ shiftId: shiftIds.白, weekday: 8, requiredCount: 1 }]
})
ok('需求星期 8 被参数校验拒绝', badWeekday.code !== 0, `${badWeekday.code} ${badWeekday.message}`)

const postsNow = jump(await api('GET', '/schedule/posts'))
const pMonth = postsNow.find((p) => p.id === postIds.month)
const pCycle = postsNow.find((p) => p.id === postIds.cycle)
const pWeekend = postsNow.find((p) => p.id === postIds.weekend)
const pLeave = postsNow.find((p) => p.id === postIds.leave)
ok('岗位列表回显休息规则类型', pMonth?.ruleType === 'MONTH_REST' && pCycle?.ruleType === 'CYCLE' && pWeekend?.ruleType === 'WEEKEND')
ok('规则中文摘要正确', pMonth?.ruleLabel === '月休 4 天' && pCycle?.ruleLabel === '上 2 休 1' &&
  pWeekend?.ruleLabel === '周六周日休', `${pMonth?.ruleLabel} / ${pCycle?.ruleLabel} / ${pWeekend?.ruleLabel}`)
ok('需求按班次 × 周一~周日回显 7 列', pMonth?.demandByWeekday?.length === 7 &&
  JSON.stringify(pMonth.demandByWeekday) === JSON.stringify(D.month.白),
  JSON.stringify(pMonth?.demandByWeekday))
ok('周末休岗位周末需求为 0', pWeekend?.demandByWeekday?.[5] === 0 && pWeekend?.demandByWeekday?.[6] === 0)
ok('岗位回显本月需求人天/可出勤人天/人手富余',
  Number.isInteger(pMonth?.monthNeedPersonDays) && Number.isInteger(pMonth?.monthCapacityPersonDays) &&
  Number.isInteger(pMonth?.balancePersonDays),
  `需${pMonth?.monthNeedPersonDays}/供${pMonth?.monthCapacityPersonDays}/余${pMonth?.balancePersonDays}`)
ok('需求行带班次信息（每个启用班次一行，7 列）',
  pCycle?.demands?.length >= 2 && pCycle.demands.every((r) => r.counts?.length === 7) &&
  [shiftIds.白, shiftIds.中].every((id) => pCycle.demands.some((r) => String(r.shiftId) === String(id))),
  `${pCycle?.demands?.length} 行`)

// 改需求 -> 旧行必须物理删除，否则会撞 (post_id, shift_id, weekday) 唯一键
const changed = demands({ 白: [3, 3, 3, 3, 3, 2, 2] })
const upd = await api('PUT', `/schedule/posts/${postIds.month}`, {
  name: `${tag}-月休岗`, requiredCount: 4, schedulable: 1, sortNo: 1, active: 1,
  ruleType: 'MONTH_REST', monthRest: 4, cycleWork: 5, cycleRest: 2, restWeekdays: '6,7',
  demands: changed
})
ok('整岗覆盖保存需求不报唯一键冲突', upd.code === 0, upd.message)
const pMonth2 = (jump(await api('GET', '/schedule/posts')) || []).find((p) => p.id === postIds.month)
ok('需求覆盖后数值已更新', JSON.stringify(pMonth2?.demandByWeekday) === JSON.stringify([3, 3, 3, 3, 3, 2, 2]),
  JSON.stringify(pMonth2?.demandByWeekday))
// 改回原值，保证后面 generate 的需求可预测
await api('PUT', `/schedule/posts/${postIds.month}`, {
  name: `${tag}-月休岗`, requiredCount: 4, schedulable: 1, sortNo: 1, active: 1,
  ruleType: 'MONTH_REST', monthRest: 4, cycleWork: 5, cycleRest: 2, restWeekdays: '6,7',
  demands: demands(D.month)
})

// ---------------------------------------------------------------- 人员
// 选一个工作日作为请假日（postLeave 该日需求 2 人，刚好 2 人编制，请假 1 人必缺 1 人）
let leaveDay = 1
while (leaveDay <= DAY_COUNT && isoWeekday(leaveDay) > 5) leaveDay++
const leaveDate = `${YEAR}-${pad(MONTH)}-${pad(leaveDay)}`
const staffIds = {}
const leaveStaffName = `${tag}假员`
for (const p of postDefs) {
  staffIds[p.key] = []
  for (let i = 1; i <= p.staff; i++) {
    const onLeave = p.key === 'leave' && i === 1
    const id = jump(await api('POST', '/schedule/staffs', {
      name: onLeave ? leaveStaffName : `${tag}${p.key}${i}`,
      postId: postIds[p.key], phone: `1380000${1000 + i}`,
      skills: '回归', leaveDates: onLeave ? leaveDate : '', sortNo: i, active: 1
    }))
    if (id) staffIds[p.key].push(id)
  }
}
const staffOff = jump(await api('POST', '/schedule/staffs', {
  name: `${tag}备员`, postId: postOff, skills: '机动', leaveDates: '', sortNo: 99, active: 1
}))
ok('新增 12 名在岗人员 + 1 名不参与排班备员',
  Object.values(staffIds).flat().length === 12 && !!staffOff, `${Object.values(staffIds).flat().length}+1`)
ok('按岗位筛人员', (jump(await api('GET', `/schedule/staffs?postId=${postIds.leave}`)) || []).length === 2)
const allStaff = jump(await api('GET', '/schedule/staffs')) || []
const leaveStaff = allStaff.find((s) => s.name === leaveStaffName)
ok('请假日期回显并计数', leaveStaff?.leaveCount === 1 && String(leaveStaff?.leaveDates).includes(leaveDate),
  `${leaveStaff?.leaveCount} 天 / ${leaveDate}（周${'一二三四五六日'[isoWeekday(leaveDay) - 1]}）`)
ok('人员姓名为空被拒', (await api('POST', '/schedule/staffs', { name: '', postId: postIds.month })).code !== 0)

// ---------------------------------------------------------------- 自动排班
const selPosts = [postIds.month, postIds.cycle, postIds.weekend, postIds.leave]
const selShifts = [shiftIds.白, shiftIds.中]
const selPostKeys = new Set(selPosts.map(String))
// 只统计本次创建的 4 个岗位的缺口，避免演示数据/其它月份配置干扰
const ourGapSum = (mx) => (mx.gaps || [])
  .filter((x) => selPostKeys.has(String(x.postId)))
  .reduce((a, x) => a + (x.gap || 0), 0)
const genBody = (overwrite) => ({
  year: YEAR, month: MONTH, postIds: selPosts, shiftIds: selShifts,
  maxContinuous: 0, weeklyRest: 0, respectLeave: true, overwrite
})
const before = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('清空后本月无排班格', (before.stats?.cellCount || 0) === 0, `cellCount=${before.stats?.cellCount}`)

const genFirst = await api('POST', '/schedule/schedules/generate', genBody(false))
ok('空月份首次生成不需要覆盖', genFirst.code === 0, jump(genFirst)?.message)
const genNoOverwrite = await api('POST', '/schedule/schedules/generate', genBody(false))
ok('已有排班且未勾选覆盖时拒绝重排',
  genNoOverwrite.code !== 0 && /覆盖/.test(genNoOverwrite.message || ''), genNoOverwrite.message)
const gen = await api('POST', '/schedule/schedules/generate', genBody(true))
const g = jump(gen)
ok('自动排班成功', gen.code === 0 && g.created > 0, `created=${g?.created}`)
ok('不参与排班的岗位人员被排除（12 人）', Number(g.staffCount) === 12, `staffCount=${g?.staffCount}`)
ok('生成只处理指定的 4 个岗位', g.postCount === 4, `postCount=${g?.postCount}`)
ok('需求人天按「岗位×班次×星期」逐日累加', g.needPersonDays === expectedNeed(),
  `实际 ${g?.needPersonDays} / 预期 ${expectedNeed()}`)

const m = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('矩阵天数正确', m.dayCount === DAY_COUNT, `${m.dayCount} 天`)
ok('矩阵包含全部人员行（含不参与排班的备员）', m.rows.length >= 13, `rows=${m.rows.length}`)
ok('矩阵带岗位需求行', m.posts?.length >= 4 && m.posts.some((p) => p.postId === postIds.leave))
ok('岗位行带规则中文与 7 项星期需求',
  m.posts.find((p) => p.postId === postIds.cycle)?.ruleLabel === '上 2 休 1' &&
  m.posts.find((p) => p.postId === postIds.cycle)?.demandByWeekday?.length === 7)
const onePerDay = m.rows.every((r) => Object.keys(r.cells || {}).length === (r.workDays || 0))
ok('一人一天最多一个班（格数 = 出勤天数）', onePerDay)
// S4-05 替岗班次必须与目标格一致
const cellWorker = m.rows.find((r) => cellOf(m, r.staffId, 1))
const srcCell = cellOf(m, cellWorker?.staffId, 1)
const otherShift = srcCell?.shiftId === shiftIds.白 ? shiftIds.中 : shiftIds.白
const wrongTargetSub = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: 1, staffId: cellWorker?.staffId,
  substituteStaffId: staffOff, shiftId: otherShift
})
ok('替岗班次与目标格不一致被拒', wrongTargetSub.code !== 0 && /一致/.test(wrongTargetSub.message || ''),
  `${wrongTargetSub.code} ${wrongTargetSub.message}`)
const ghostSub = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id,
  substituteStaffId: 99999999, shiftId: shiftIds.白
})
ok('替岗人不存在或已删被拒', ghostSub.code !== 0 && /不存在|已删除/.test(ghostSub.message || ''),
  `${ghostSub.code} ${ghostSub.message}`)

// 星期差异化需求：逐日核对该岗位在岗人数 == 当天需求（无请假/无规则强制休息的岗位）
const prLeave = m.posts.find((p) => p.postId === postIds.leave)
const prMonth = m.posts.find((p) => p.postId === postIds.month)
const weekdayDemandOk = [1, 2, 3, 4, 5].every((wd) => {
  const d = Array.from({ length: DAY_COUNT }, (_, i) => i + 1).find((x) => isoWeekday(x) === wd)
  return d === undefined || prLeave.needByDay[d] === D.leave.白[wd - 1]
})
ok('工作日按星期取需求人数（请假岗工作日 2 人）', weekdayDemandOk,
  `周一需求 ${prLeave?.needByDay?.[Array.from({length:DAY_COUNT},(_,i)=>i+1).find(x=>isoWeekday(x)===1)]}`)
ok('周末需求为 0 时不排班（请假岗）', [6, 7].every((wd) => {
  const ds = Array.from({ length: DAY_COUNT }, (_, i) => i + 1).filter((x) => isoWeekday(x) === wd)
  return ds.every((d) => prLeave.needByDay[d] === 0 && (prLeave.gotByDay[d] || 0) === 0)
}))
ok('月休岗周六/周日需求降为 1 人', [6, 7].every((wd) => {
  const d = Array.from({ length: DAY_COUNT }, (_, i) => i + 1).find((x) => isoWeekday(x) === wd)
  return d === undefined || prMonth.needByDay[d] === D.month.白[wd - 1]
}))

// 请假：只标缺口，不自动找人顶班
ok('请假当天该人不排班', !cellOf(m, leaveStaff.id, leaveDay), `${leaveDate} = ${cellOf(m, leaveStaff.id, leaveDay)?.shiftName || '休息'}`)
const leaveGaps = (m.gaps || []).filter((x) => x.postId === postIds.leave && x.day === leaveDay)
ok('请假产生缺口明细（带岗位/姓名/需求/在岗）',
  leaveGaps.length === 1 && leaveGaps[0].gap === 1 && /假员/.test(leaveGaps[0].leaveNames || ''),
  JSON.stringify(leaveGaps[0]))
const pending = (m.pendingSubstitutes || []).filter((x) => x.postId === postIds.leave)
ok('请假人员进入待替岗清单（不自动顶班）',
  pending.some((x) => x.day === leaveDay && x.staffId === leaveStaff.id) &&
  (m.stats.substituteCount || 0) === 0, `待替岗 ${m.stats?.pendingSubstitute} / 替岗 ${m.stats?.substituteCount}`)
ok('待替岗条目带当天缺口人数', pending.find((x) => x.day === leaveDay)?.gap === 1)
ok('本次 4 个岗位只有请假造成的 1 处缺口', ourGapSum(m) === 1, `缺口合计 ${ourGapSum(m)}`)

// ---------------------------------------------------------------- 替岗校验
const samePerson = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id,
  substituteStaffId: leaveStaff.id, shiftId: shiftIds.白
})
ok('被替人与替岗人相同被拒', samePerson.code !== 0 && /同一个人/.test(samePerson.message || ''), samePerson.message)
const leaveAsSub = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: staffIds.leave[1],
  substituteStaffId: leaveStaff.id, shiftId: shiftIds.白
})
ok('替岗人当天也请假被拒', leaveAsSub.code !== 0 && /也请假/.test(leaveAsSub.message || ''), leaveAsSub.message)
const badDaySub = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: 2, day: 31, staffId: leaveStaff.id,
  substituteStaffId: staffOff, shiftId: shiftIds.白
})
ok('替岗非法日期被拒', badDaySub.code !== 0 && /只有/.test(badDaySub.message || ''), badDaySub.message)

// 先给备员排一个中班，验证「一天只能上一个班」
await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: staffOff, shiftId: shiftIds.中
})
const shiftConflict = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id,
  substituteStaffId: staffOff, shiftId: shiftIds.白
})
ok('替岗人当天已有其他班次被拒', shiftConflict.code !== 0 && /一天只能上一个班/.test(shiftConflict.message || ''), shiftConflict.message)
await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: staffOff, shiftId: null
})

// ---------------- 人工替岗 → 自动重算 ----------------
const gapBefore = m.stats.gapPeople
const pendBefore = m.stats.pendingSubstitute
const subCountBefore = m.stats.substituteCount || 0
const subRet = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id,
  substituteStaffId: staffOff, shiftId: shiftIds.白
})
const sr = jump(subRet)
ok('人工替岗成功', subRet.code === 0 && /替/.test(sr?.message || ''), sr?.message)
ok('替岗返回跨岗位标记与被顶岗位 id', sr?.crossPost === true && String(sr?.postId) === String(postIds.leave),
  `crossPost=${sr?.crossPost} postId=${sr?.postId}`)
ok('替岗接口回带当天剩余缺口', sr?.gap === 0, `gap=${sr?.gap}`)
ok('替岗返回版本快照 id 与格子 id', jump(subRet)?.versionId > 0 && jump(subRet)?.cellId > 0,
  `v${jump(subRet)?.versionNo} cell=${jump(subRet)?.cellId}`)
const dupSub = await api('POST', '/schedule/schedules/substitute', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id,
  substituteStaffId: staffOff, shiftId: shiftIds.白
})
ok('已有替岗的目标格再次替岗被拒 1009', dupSub.code === 1009 && /已在替岗/.test(dupSub.message || ''),
  `${dupSub.code} ${dupSub.message}`)

const m2 = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('替岗后总缺口 -1（跨岗位也计入被顶岗位）', m2.stats.gapPeople === gapBefore - 1,
  `${gapBefore} → ${m2.stats.gapPeople}`)
ok('替岗后本次岗位缺口归零', ourGapSum(m2) === 0, `缺口合计 ${ourGapSum(m2)}`)
ok('替岗后待替岗 -1', m2.stats.pendingSubstitute === pendBefore - 1,
  `${pendBefore} → ${m2.stats.pendingSubstitute}`)
ok('替岗后替班次数 +1', m2.stats.substituteCount === subCountBefore + 1,
  `${subCountBefore} → ${m2.stats.substituteCount}`)
const subCell = cellOf(m2, staffOff, leaveDay)
ok('替岗格标记 isSubstitute / substituteFor / 被替人姓名',
  subCell?.isSubstitute === 1 && String(subCell?.substituteFor) === String(leaveStaff.id) &&
  subCell?.substituteForName === leaveStaffName && subCell?.source === 'MANUAL',
  JSON.stringify(subCell))
ok('替岗后该日该岗位缺口明细消失',
  (m2.gaps || []).filter((x) => x.postId === postIds.leave && x.day === leaveDay).length === 0)
ok('替岗后该日待替岗清单清空',
  (m2.pendingSubstitutes || []).filter((x) => x.postId === postIds.leave).length === 0)

// ---------------------------------------------------------------- 手工调整
const worker = staffIds.month[0]
const oldCell = cellOf(m2, worker, 1)
const newShift = oldCell?.shiftId === shiftIds.中 ? shiftIds.白 : shiftIds.中
const cellChange = await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: 1, staffId: worker, shiftId: newShift
})
ok('换班成功', cellChange.code === 0 && /已排/.test(jump(cellChange)?.message || ''), jump(cellChange)?.message)
const m3 = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('换班落库且来源标记 MANUAL', cellOf(m3, worker, 1)?.source === 'MANUAL')
ok('重复提交同班次返回「没有变化」',
  /没有变化/.test(jump(await api('PUT', '/schedule/schedules/cell', {
    year: YEAR, month: MONTH, day: 1, staffId: worker, shiftId: newShift
  }))?.message || ''))
const offCell = await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: 1, staffId: worker, shiftId: null
})
ok('置休清掉当天班次', offCell.code === 0 && /已置休/.test(jump(offCell)?.message || ''))
ok('重复置休提示「本来就没排班」',
  /本来就没排班/.test(jump(await api('PUT', '/schedule/schedules/cell', {
    year: YEAR, month: MONTH, day: 1, staffId: worker, shiftId: null
  }))?.message || ''))
ok('请假当天强排被拒', (await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: leaveStaff.id, shiftId: shiftIds.白
})).code !== 0)
ok('非法日期被拒', (await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: 2, day: 31, staffId: worker, shiftId: shiftIds.白
})).code !== 0)

// ---------------------------------------------------------------- 版本 / 回滚（保留替岗）
const confirm = await api('POST', `/schedule/schedules/confirm?year=${YEAR}&month=${MONTH}`)
ok('确认排班生成版本', confirm.code === 0 && jump(confirm)?.versionNo > 0, jump(confirm)?.message)
const versions = jump(await api('GET', `/schedule/versions?year=${YEAR}&month=${MONTH}`))
ok('版本列表按版本号倒序', Array.isArray(versions) && versions[0]?.action === 'CONFIRM', versions?.[0]?.actionLabel)
const saveVersions = versions.filter((v) => v.action === 'SAVE')
const saveVersion = saveVersions[0]
const cmp = jump(await api('GET', `/schedule/versions/compare?leftId=${saveVersion.id}&rightId=${versions[0].id}`))
ok('版本对比返回差异明细', Array.isArray(cmp.diffs) && cmp.diffs.length > 0, `${cmp?.diffs?.length} 处差异`)
let subCmp = null
for (const sv of saveVersions) {
  const c = jump(await api('GET', `/schedule/versions/compare?leftId=${sv.id}&rightId=${versions[0].id}`))
  if ((c?.diffs || []).some((d) => /（替.+）/.test(`${d.leftShift || ''}|${d.rightShift || ''}`))) {
    subCmp = c
    break
  }
}
ok('版本对比能看出替岗对象', !!subCmp,
  subCmp ? `${subCmp.diffs.length} 处差异` : `${saveVersions.length} 个 SAVE 版本均未找到含替岗差异`)
ok('版本列表不返回 snapshot_json 大字段',
  versions.every((v) => !Object.keys(v).some((k) => /snapshot/i.test(k))), Object.keys(versions[0] || {}).join(','))

// 把替岗格置休，再回滚，验证快照保留 substitute_for / is_substitute / postId
await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: staffOff, shiftId: null
})
const m4 = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('置休后替岗标记消失且缺口回升', (m4.stats.substituteCount || 0) === 0 && m4.stats.gapPeople === gapBefore,
  `缺口 ${m4.stats.gapPeople}`)
const versionsBeforeRollback = jump(await api('GET', `/schedule/versions?year=${YEAR}&month=${MONTH}`))
const rollback = await api('POST', `/schedule/versions/${versions[0].id}/rollback`)
ok('回滚恢复旧版本班次', rollback.code === 0 && jump(rollback)?.restored > 0, jump(rollback)?.message)
const m5 = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
const restoredCell = cellOf(m5, staffOff, leaveDay)
ok('回滚后替岗标记/被替人完整恢复', restoredCell?.isSubstitute === 1 &&
  String(restoredCell?.substituteFor) === String(leaveStaff.id), JSON.stringify(restoredCell))
ok('回滚后缺口重新算平（跨岗位 postId 没丢）', m5.stats.gapPeople === gapBefore - 1,
  `缺口 ${m5.stats.gapPeople}`)
const versions2 = jump(await api('GET', `/schedule/versions?year=${YEAR}&month=${MONTH}`))
ok('回滚后再记一个新版本（历史不覆盖）',
  versions2[0]?.action === 'ROLLBACK' && versions2.length === versionsBeforeRollback.length + 1,
  `v${versions2[0]?.versionNo} ${versions2[0]?.actionLabel} ${versionsBeforeRollback.length}→${versions2.length}`)

// ---------------------------------------------------------------- 导出与归档
const xlsx = await api('GET', `/schedule/schedules/export?year=${YEAR}&month=${MONTH}`, undefined, true)
ok('导出排班表为合法 xlsx', xlsx.buf.slice(0, 2).toString() === 'PK' && xlsx.buf.length > 4000, `${xlsx.buf.length} bytes`)
ok('导出文件名带年月', /排班/.test(decodeURIComponent(xlsx.headers.get('content-disposition') || '')),
  decodeURIComponent(xlsx.headers.get('content-disposition') || ''))
const archives = await api('GET', '/system/archives?module=schedule&page=1&size=5')
const archiveList = jump(archives)?.list || jump(archives)?.records || []
ok('导出后写入归档（模块 schedule）', archives.code === 0 && archiveList.length > 0, archiveList[0]?.fileName || '无')

// ---------------------------------------------------------------- 删除保护
const delPost = await api('DELETE', `/schedule/posts/${postIds.month}`)
ok('岗位下有人时不允许删除', delPost.code !== 0 && /人员/.test(delPost.message || ''), delPost.message)
const delShift = await api('DELETE', `/schedule/shifts/${shiftIds.白}`)
ok('班次已被排班使用时不允许删除', delShift.code !== 0 && /使用/.test(delShift.message || ''), delShift.message)

// ---------------------------------------------------------------- 运行岗轮转优化（隔离 A/B）
// 用户三项要求：① 白/中/夜每月尽量均等 ② 尽量减少每个人倒班次数 ③ 本月参考上月最后几天
// legacy 口径 = balanceShifts:false + carryOverDays:0；新口径 = 班次块轮转 + 跨月延续
// 独立月份 + 唯一后缀，隔离演示数据；跑完自清，可重复执行。
const [RY1, RM1] = (process.env.PM_SCH_ROT_MONTH || '2027-03').split('-').map(Number)
let RY2 = RY1, RM2 = RM1 + 1
if (RM2 > 12) { RM2 = 1; RY2++ }
const rotDays = (y, m) => new Date(y, m, 0).getDate()
const ROT_NAMES = ['轮白班', '轮中班', '轮夜班']
const rotPostName = `${tag}-轮运行岗`
for (const [y, m] of [[RY1, RM1], [RY2, RM2]]) {
  await api('DELETE', `/schedule/schedules?year=${y}&month=${m}`)
}
const rotShifts = {}
for (const [i, name] of ROT_NAMES.entries()) {
  rotShifts[name] = jump(await api('POST', '/schedule/shifts', {
    name: `${tag}-${name}`, shortName: name.slice(1, 2), startTime: '08:00', endTime: '16:00',
    color: '#409eff', requiredCount: 2, sortNo: i + 10, active: 1
  }))
}
const rotDemands = []
for (const sid of Object.values(rotShifts)) {
  for (let wd = 1; wd <= 7; wd++) rotDemands.push({ shiftId: sid, weekday: wd, requiredCount: 2 })
}
const rotPostId = jump(await api('POST', '/schedule/posts', {
  name: rotPostName, requiredCount: 12, schedulable: 1, sortNo: 9, active: 1,
  ruleType: 'CYCLE', cycleWork: 2, cycleRest: 1, monthRest: 4, restWeekdays: '6,7',
  demands: rotDemands, remark: '轮转 A/B 回归'
}))
const rotStaffIds = []
for (let i = 1; i <= 12; i++) {
  rotStaffIds.push(jump(await api('POST', '/schedule/staffs', {
    name: `${tag}轮员${pad(i)}`, postId: rotPostId, phone: `1390000${1000 + i}`,
    skills: '运行', leaveDates: '', sortNo: i, active: 1
  })))
}
ok('轮转隔离场景建立（1 岗位 / 12 人 / 白中夜 3 班，每班每天 2 人）',
  !!rotPostId && Object.values(rotShifts).every(Boolean) && rotStaffIds.filter(Boolean).length === 12,
  `${RY1}-${RM1} ${rotDays(RY1, RM1)} 天 → ${RY2}-${RM2} ${rotDays(RY2, RM2)} 天`)

const rotCells = (mx, staffId) => {
  const r = (mx.rows || []).find((x) => String(x.staffId) === String(staffId))
  if (!r) return []
  return Object.keys(r.cells || {}).map(Number).sort((a, b) => a - b)
    .map((d) => ({
      day: d,
      shiftName: String((r.cells[d] || r.cells[String(d)])?.shiftName || '').replace(`${tag}-`, '')
    }))
}
/** 逐人统计：相邻两个上班日班次变化 = 倒班次数；每人每班次数标准差 = 均衡度 */
function rotMeasure(mx) {
  const rows = (mx.rows || []).filter((r) => r.postName === rotPostName)
  const dist = {}; ROT_NAMES.forEach((n) => { dist[n] = 0 })
  const per = []
  let switches = 0
  for (const r of rows) {
    const seq = rotCells(mx, r.staffId)
    const cnt = {}; ROT_NAMES.forEach((n) => { cnt[n] = 0 })
    let sw = 0
    for (let i = 0; i < seq.length; i++) {
      const n = seq[i].shiftName
      if (cnt[n] !== undefined) { cnt[n]++; dist[n]++ }
      if (i > 0 && seq[i].day === seq[i - 1].day + 1 && seq[i].shiftName !== seq[i - 1].shiftName) sw++
    }
    switches += sw
    per.push({ days: seq.length, c: ROT_NAMES.map((n) => cnt[n]) })
  }
  const vals = per.flatMap((p) => p.c)
  const mean = vals.length ? vals.reduce((a, b) => a + b, 0) / vals.length : 0
  const sd = Math.sqrt(vals.length ? vals.reduce((a, b) => a + (b - mean) ** 2, 0) / vals.length : 0)
  const gaps = (mx.gaps || []).filter((g) => g.postName === rotPostName).reduce((a, g) => a + (g.gap || 0), 0)
  return {
    rows: rows.length, switches, sd: +sd.toFixed(2), dist, gaps,
    totalDays: per.reduce((a, p) => a + p.days, 0)
  }
}
async function rotGen(y, m, opts) {
  await api('DELETE', `/schedule/schedules?year=${y}&month=${m}`)
  const res = await api('POST', '/schedule/schedules/generate', {
    year: y, month: m, postIds: [rotPostId], shiftIds: Object.values(rotShifts),
    maxContinuous: 6, weeklyRest: 1, respectLeave: true, overwrite: true, ...opts
  })
  const mx = jump(await api('GET', `/schedule/schedules?year=${y}&month=${m}`))
  return { code: res.code, ret: jump(res), mx, met: rotMeasure(mx) }
}
function rotCross(a, b) {
  let both = 0, changed = 0
  for (const sid of rotStaffIds) {
    const x = rotCells(a, sid), y = rotCells(b, sid)
    const last = x[x.length - 1], first = y[0]
    if (!last || !first) continue
    if (last.day === rotDays(RY1, RM1) && first.day === 1) {
      both++
      if (last.shiftName !== first.shiftName) changed++
    }
  }
  return { both, changed }
}

const l3 = await rotGen(RY1, RM1, { balanceShifts: false, carryOverDays: 0 })
const n3 = await rotGen(RY1, RM1, { balanceShifts: true, carryOverDays: 0, shiftBlockSize: 5 })
const l4 = await rotGen(RY2, RM2, { balanceShifts: false, carryOverDays: 0 })
const n4 = await rotGen(RY2, RM2, { balanceShifts: true, carryOverDays: 7, shiftBlockSize: 5 })
const cm = rotCross(n3.mx, n4.mx)

ok('轮转 A/B 四次生成均成功（旧/新口径 × 两个月）', [l3, n3, l4, n4].every((g) => g.code === 0))
ok('关闭轮转优化时 rotation 回显 legacy 参数',
  l3.ret?.rotation?.balanceShifts === false && l3.ret?.rotation?.carryOverDays === 0,
  JSON.stringify({ balanceShifts: l3.ret?.rotation?.balanceShifts, carryOverDays: l3.ret?.rotation?.carryOverDays }))
ok('开启轮转优化时 rotation 回显班次块大小 5',
  n3.ret?.rotation?.balanceShifts === true && n3.ret?.rotation?.shiftBlockSize === 5,
  `block=${n3.ret?.rotation?.shiftBlockSize}`)
ok('① 白/中/夜每月均等：新口径班次标准差低于旧口径',
  n3.met.sd < l3.met.sd, `${l3.met.sd} → ${n3.met.sd}`)
ok('① 各班次总量接近（极差 ≤ 总格数 15%）',
  Math.max(...Object.values(n3.met.dist)) - Math.min(...Object.values(n3.met.dist))
    <= n3.met.totalDays * 0.15, JSON.stringify(n3.met.dist))
ok('② 新口径倒班次数显著下降（< 旧口径 50%）',
  n3.met.switches < l3.met.switches * 0.5, `${l3.met.switches} → ${n3.met.switches}`)
ok('② 生成接口 rotation 回带倒班 / 人均 / 标准差 / 班次分布',
  typeof n3.ret?.rotation?.switchCount === 'number' && typeof n3.ret?.rotation?.avgSwitch === 'number' &&
  typeof n3.ret?.rotation?.shiftStdDev === 'number' &&
  Object.keys(n3.ret?.rotation?.shiftDistribution || {}).length === 3,
  `倒班 ${n3.ret?.rotation?.switchCount} / sd ${n3.ret?.rotation?.shiftStdDev}`)
ok('轮转优化不增加本岗缺口', n3.met.gaps <= l3.met.gaps, `${l3.met.gaps} → ${n3.met.gaps}`)
ok('③ 次月生成确实参考了上月最后 7 天',
  n4.ret?.rotation?.carryOverApplied === true && n4.ret?.rotation?.carryOverCells > 0,
  `carryOverCells=${n4.ret?.rotation?.carryOverCells}`)
ok('③ 跨月连续上班样本有效（月末/月初都上班 ≥ 1 人）', cm.both > 0, `both=${cm.both}`)
ok('③ 跨月首日延续上月班次（换班 ≤ 连续上班人数一半）',
  cm.changed <= cm.both / 2, `${cm.changed}/${cm.both}`)
ok('③ 次月新口径倒班仍显著低于旧口径',
  n4.met.switches < l4.met.switches * 0.5, `${l4.met.switches} → ${n4.met.switches}`)
ok('matrix.stats 回带 switchCount / avgSwitch / shiftStdDev / shiftDistribution',
  typeof n4.mx?.stats?.switchCount === 'number' && typeof n4.mx?.stats?.avgSwitch === 'number' &&
  typeof n4.mx?.stats?.shiftStdDev === 'number' && !!n4.mx?.stats?.shiftDistribution,
  `switch=${n4.mx?.stats?.switchCount} sd=${n4.mx?.stats?.shiftStdDev}`)

for (const [y, m] of [[RY1, RM1], [RY2, RM2]]) {
  await api('DELETE', `/schedule/schedules?year=${y}&month=${m}`)
}
for (const id of rotStaffIds) await api('DELETE', `/schedule/staffs/${id}`)
const rotCleanPost = await api('DELETE', `/schedule/posts/${rotPostId}`)
ok('轮转隔离场景岗位清理成功', rotCleanPost.code === 0, rotCleanPost.message)
const rotCleanShifts = await Promise.all(Object.values(rotShifts).map((id) => api('DELETE', `/schedule/shifts/${id}`)))
ok('轮转隔离场景班次清理成功', rotCleanShifts.every((r) => r.code === 0))

// ---------------------------------------------------------------- 收尾
const reset = await api('DELETE', `/schedule/schedules?year=${YEAR}&month=${MONTH}`)
ok('清空回归月份排班', reset.code === 0 && jump(reset)?.deleted > 0, jump(reset)?.message)
const resetRet = jump(reset)
ok('清空先拍 CLEAR 版本并返回 versionId', resetRet?.versionId > 0 && resetRet?.versionNo > 0,
  `v${resetRet?.versionNo} cellCount=${resetRet?.deleted}`)
const resetVersionList = jump(await api('GET', `/schedule/versions?year=${YEAR}&month=${MONTH}`))
ok('清空版本 action=CLEAR 且 cellCount=删除格数',
  resetVersionList[0]?.action === 'CLEAR' && resetVersionList[0]?.cellCount === Number(resetRet?.deleted),
  `${resetVersionList[0]?.action}/${resetVersionList[0]?.cellCount} vs ${resetRet?.deleted}`)
const rbReset = await api('POST', `/schedule/versions/${resetRet.versionId}/rollback`)
const restoredMx = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('清空版本可回滚恢复全部排班格',
  rbReset.code === 0 && Number(jump(rbReset)?.restored) === Number(resetRet.deleted) &&
  Number(restoredMx.stats?.cellCount) === Number(resetRet.deleted),
  `restored=${jump(rbReset)?.restored} cellCount=${restoredMx?.stats?.cellCount}`)
const resetAgain = await api('DELETE', `/schedule/schedules?year=${YEAR}&month=${MONTH}`)
ok('回滚验证后再次清空回归月份', resetAgain.code === 0 && jump(resetAgain)?.deleted > 0, jump(resetAgain)?.message)

for (const id of [...Object.values(staffIds).flat(), staffOff]) await api('DELETE', `/schedule/staffs/${id}`)
const cleanPosts = await Promise.all([...Object.values(postIds), postOff].map((id) => api('DELETE', `/schedule/posts/${id}`)))
ok('人员删完后岗位可删除', cleanPosts.every((r) => r.code === 0))
const cleanShifts = await Promise.all(Object.values(shiftIds).map((id) => api('DELETE', `/schedule/shifts/${id}`)))
ok('排班清空后班次可删除', cleanShifts.every((r) => r.code === 0))

// 物理删除验证：同名岗位/班次可以立刻重建（逻辑删除会撞 name 唯一索引）
const rePost = await api('POST', '/schedule/posts', {
  name: `${tag}-月休岗`, requiredCount: 1, schedulable: 1, ruleType: 'MONTH_REST', monthRest: 0,
  demands: []
})
ok('删除后同名岗位可重建（物理删除生效）', rePost.code === 0, rePost.message)
if (rePost.code === 0) await api('DELETE', `/schedule/posts/${jump(rePost)}`)
const reShift = await api('POST', '/schedule/shifts', {
  name: `${tag}-白班`, shortName: '白', startTime: '08:00', endTime: '16:00', active: 1
})
ok('删除后同名班次可重建（物理删除生效）', reShift.code === 0, reShift.message)
if (reShift.code === 0) await api('DELETE', `/schedule/shifts/${jump(reShift)}`)

const after = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('人员删除后排班矩阵不再出现孤儿行',
  (after.rows || []).every((r) => ![...Object.values(staffIds).flat(), staffOff].includes(r.staffId)))
const finalVersions = jump(await api('GET', `/schedule/versions?year=${YEAR}&month=${MONTH}`))
ok('清空操作也留下版本（可回滚）', finalVersions.some((v) => /清空/.test(v.changeSummary || '')) &&
  finalVersions[0]?.action === 'CLEAR',
  `${finalVersions[0]?.action} ${finalVersions[0]?.changeSummary}`)

// ================================================================ S4 排班数据安全与一致性（隔离场景）
const S4Y = 2097, S4M = 5
const s4Days = new Date(S4Y, S4M, 0).getDate()
const s4FutY = 2099, s4FutM = 1, s4HistY = 2001, s4HistM = 1
for (const [y, m] of [[S4Y, S4M], [s4FutY, s4FutM], [s4HistY, s4HistM]]) {
  await api('DELETE', `/schedule/schedules?year=${y}&month=${m}`)
}
const s4All1 = [1, 1, 1, 1, 1, 1, 1]
const s4Dem = (pairs) => pairs.flatMap(([sid, counts]) => counts.map((c, i) => ({
  shiftId: sid, weekday: i + 1, requiredCount: c
})))
const s4Shifts = {}
for (const [key, label, shortName, sortNo, active] of [
  ['A', '白', 'S白', 41, 1], ['B', '中', 'S中', 42, 1], ['Off', '停用班', '停', 43, 0]
]) {
  s4Shifts[key] = jump(await api('POST', '/schedule/shifts', {
    name: `${tag}-S4${label}`, shortName, startTime: '08:00', endTime: '16:00',
    color: '#409eff', requiredCount: 1, sortNo, active
  }))
}
const s4PostA = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4岗A`, requiredCount: 3, schedulable: 1, sortNo: 41, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0,
  demands: s4Dem([[s4Shifts.A, s4All1], [s4Shifts.B, s4All1]])
}))
const s4PostB = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4岗B`, requiredCount: 2, schedulable: 1, sortNo: 42, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0,
  demands: s4Dem([[s4Shifts.A, s4All1]])
}))
const s4StaffA = []
for (let i = 1; i <= 3; i++) {
  s4StaffA.push(jump(await api('POST', '/schedule/staffs', {
    name: `${tag}S4A${i}`, postId: s4PostA, skills: 'S4', leaveDates: '', sortNo: i, active: 1
  })))
}
const s4StaffB = []
for (let i = 1; i <= 2; i++) {
  s4StaffB.push(jump(await api('POST', '/schedule/staffs', {
    name: `${tag}S4B${i}`, postId: s4PostB, skills: 'S4', leaveDates: '', sortNo: i, active: 1
  })))
}
const s4Inactive = jump(await api('POST', '/schedule/staffs', {
  name: `${tag}S4停用`, postId: s4PostB, skills: 'S4', leaveDates: '', sortNo: 9, active: 0
}))
ok('S4 隔离场景建立（2 岗 / 2 启用班次 + 1 停用班次 / 5 人 + 1 停用人员）',
  Object.values(s4Shifts).every(Boolean) && !!s4PostA && !!s4PostB &&
  s4StaffA.every(Boolean) && s4StaffB.every(Boolean) && !!s4Inactive)

const s4Cells = (mx, ids) => {
  const out = {}
  for (const sid of ids) {
    const row = (mx.rows || []).find((r) => String(r.staffId) === String(sid))
    out[sid] = {}
    for (const [d, c] of Object.entries(row?.cells || {})) out[sid][String(d)] = c.shiftId
  }
  return out
}
const s4AllCells = (mx, ids) => ids.flatMap((sid) => {
  const row = (mx.rows || []).find((r) => String(r.staffId) === String(sid))
  return Object.entries(row?.cells || {}).map(([d, c]) => ({
    staffId: sid, day: Number(d), shiftId: c.shiftId
  }))
}).sort((a, b) => a.staffId - b.staffId || a.day - b.day)
const s4GenBody = (overwrite, posts, shifts) => ({
  year: S4Y, month: S4M, postIds: posts, shiftIds: shifts,
  maxContinuous: 0, weeklyRest: 0, respectLeave: true, overwrite,
  balanceShifts: false, carryOverDays: 0
})

const s4Gen = await api('POST', '/schedule/schedules/generate',
  s4GenBody(true, [s4PostA, s4PostB], [s4Shifts.A, s4Shifts.B]))
const s4GenRet = jump(s4Gen)
ok('S4 初始生成成功且只排启用人员',
  s4Gen.code === 0 && Number(s4GenRet?.created) === s4Days * 3 && Number(s4GenRet?.staffCount) === 5 &&
  s4GenRet?.versionId > 0,
  `created=${s4GenRet?.created} staff=${s4GenRet?.staffCount} v=${s4GenRet?.versionNo}`)
const s4m0 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 停用人员不出现在矩阵人员行/统计',
  (s4m0.rows || []).every((r) => r.staffId !== s4Inactive) && (s4m0.stats?.cellCount || 0) === s4Days * 3,
  `cellCount=${s4m0.stats?.cellCount}`)
const s4SigB0 = JSON.stringify(s4Cells(s4m0, s4StaffB))
const s4SigA_B0 = s4AllCells(s4m0, s4StaffA).filter((c) => c.shiftId === s4Shifts.B)

// S4-02 范围删除：只重排岗位 A + 班次白，岗位 B 与岗位 A 的中班原样保留
const s4ScopeRefuse = await api('POST', '/schedule/schedules/generate',
  s4GenBody(false, [s4PostA], [s4Shifts.A]))
ok('S4 范围重排未勾选覆盖被拒（只统计所选岗位/班次已有格）',
  s4ScopeRefuse.code === 1009 && /所选岗位/.test(s4ScopeRefuse.message || '') &&
  /覆盖/.test(s4ScopeRefuse.message || ''),
  `${s4ScopeRefuse.code} ${s4ScopeRefuse.message}`)
const s4Scope = await api('POST', '/schedule/schedules/generate',
  s4GenBody(true, [s4PostA], [s4Shifts.A]))
const s4ScopeRet = jump(s4Scope)
ok('S4 范围重排（只选岗位 A + 班次白）成功',
  s4Scope.code === 0 && s4ScopeRet?.created === s4Days && s4ScopeRet?.replaced === s4Days,
  `created=${s4ScopeRet?.created} replaced=${s4ScopeRet?.replaced}`)
const s4m1 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
const s4Cells1 = s4AllCells(s4m1, s4StaffA)
const s4RetainedB = s4Cells1.filter((c) => c.shiftId === s4Shifts.B)
ok('S4 范围外岗位 B 排班原样保留',
  JSON.stringify(s4Cells(s4m1, s4StaffB)) === s4SigB0)
ok('S4 同岗位未选班次（岗位 A 中班）排班原样保留',
  JSON.stringify(s4RetainedB) === JSON.stringify(s4SigA_B0),
  `${s4SigA_B0.length} → ${s4RetainedB.length}`)
const s4NewA = s4Cells1.filter((c) => c.shiftId === s4Shifts.A)
ok('S4 所选岗位 A 白班每天恰好 1 格且不同日重叠',
  s4NewA.length === s4Days &&
  Array.from({ length: s4Days }, (_, i) => i + 1).every((d) => s4NewA.filter((c) => c.day === d).length === 1),
  `newA=${s4NewA.length}`)
ok('S4 同一人同日不会被排两个班',
  s4StaffA.concat(s4StaffB).every((sid) => {
    const row = (s4m1.rows || []).find((r) => String(r.staffId) === String(sid))
    const keys = Object.keys(row?.cells || {})
    return keys.length === new Set(keys).size
  }))

// S4-03 / S4-07 删除保护
const s4DelPostA = await api('DELETE', `/schedule/posts/${s4PostA}`)
ok('S4 岗位有人员/当月及以后排班时删除被拒 1009',
  s4DelPostA.code === 1009 && /人员/.test(s4DelPostA.message || '') &&
  /排班/.test(s4DelPostA.message || ''), `${s4DelPostA.code} ${s4DelPostA.message}`)
const s4DelStaffBusy = await api('DELETE', `/schedule/staffs/${s4StaffB[0]}`)
ok('S4 人员当月及以后仍有排班时删除被拒 1009',
  s4DelStaffBusy.code === 1009 && /仍有排班/.test(s4DelStaffBusy.message || ''),
  `${s4DelStaffBusy.code} ${s4DelStaffBusy.message}`)

// S4-05 手工改格 / 替岗校验
const s4SaveInactiveStaff = await api('PUT', '/schedule/schedules/cell', {
  year: S4Y, month: S4M, day: 1, staffId: s4Inactive, shiftId: s4Shifts.A
})
ok('S4 停用人员手工排班被拒 1001',
  s4SaveInactiveStaff.code === 1001 && /停用/.test(s4SaveInactiveStaff.message || ''),
  `${s4SaveInactiveStaff.code} ${s4SaveInactiveStaff.message}`)
const s4SaveGhost = await api('PUT', '/schedule/schedules/cell', {
  year: S4Y, month: S4M, day: 1, staffId: 99999999, shiftId: s4Shifts.A
})
ok('S4 不存在/已删人员手工排班被拒',
  s4SaveGhost.code !== 0 && /不存在|已删除/.test(s4SaveGhost.message || ''),
  `${s4SaveGhost.code} ${s4SaveGhost.message}`)
const s4SaveOffShift = await api('PUT', '/schedule/schedules/cell', {
  year: S4Y, month: S4M, day: 1, staffId: s4StaffA[0], shiftId: s4Shifts.Off
})
ok('S4 停用班次手工排班被拒 1001',
  s4SaveOffShift.code === 1001 && /停用/.test(s4SaveOffShift.message || ''),
  `${s4SaveOffShift.code} ${s4SaveOffShift.message}`)
const s4SubInactive = await api('POST', '/schedule/schedules/substitute', {
  year: S4Y, month: S4M, day: 1, staffId: s4StaffB[0], substituteStaffId: s4Inactive, shiftId: s4Shifts.A
})
ok('S4 停用人员作为替岗人被拒 1001',
  s4SubInactive.code === 1001 && /停用/.test(s4SubInactive.message || ''),
  `${s4SubInactive.code} ${s4SubInactive.message}`)
const s4SubGhost = await api('POST', '/schedule/schedules/substitute', {
  year: S4Y, month: S4M, day: 1, staffId: 99999999, substituteStaffId: s4StaffB[1], shiftId: s4Shifts.A
})
ok('S4 不存在/已删被替人被拒',
  s4SubGhost.code !== 0 && /不存在|已删除/.test(s4SubGhost.message || ''),
  `${s4SubGhost.code} ${s4SubGhost.message}`)
const s4FreeB = s4StaffB.find((sid) => !cellOf(s4m1, sid, 1))
const s4SubNoSlot = await api('POST', '/schedule/schedules/substitute', {
  year: S4Y, month: S4M, day: 1, staffId: s4FreeB, substituteStaffId: s4StaffA[0], shiftId: s4Shifts.B
})
ok('S4 目标格（岗位×班次×星期需求）不存在时替岗被拒 1001',
  s4SubNoSlot.code === 1001 && /目标格不存在/.test(s4SubNoSlot.message || ''),
  `${s4SubNoSlot.code} ${s4SubNoSlot.message}`)
const s4OnA = s4StaffA.find((sid) => cellOf(s4m1, sid, 1))
const s4OnAShift = cellOf(s4m1, s4OnA, 1).shiftId
const s4FreeA = s4StaffA.find((sid) => !cellOf(s4m1, sid, 1))
const s4BeforeSub = JSON.stringify(s4Cells(s4m1, s4StaffA))
const s4Sub = await api('POST', '/schedule/schedules/substitute', {
  year: S4Y, month: S4M, day: 1, staffId: s4OnA, substituteStaffId: s4FreeA, shiftId: s4OnAShift
})
const s4SubRet = jump(s4Sub)
ok('S4 有效替岗成功并返回版本/格子 id',
  s4Sub.code === 0 && s4SubRet?.versionId > 0 && s4SubRet?.cellId > 0,
  `v${s4SubRet?.versionNo} cell=${s4SubRet?.cellId}`)
const s4m2 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 替岗后被替人格子替换为带替岗标记的格子',
  !cellOf(s4m2, s4OnA, 1) && cellOf(s4m2, s4FreeA, 1)?.isSubstitute === 1 &&
  String(cellOf(s4m2, s4FreeA, 1)?.substituteFor) === String(s4OnA),
  JSON.stringify(cellOf(s4m2, s4FreeA, 1)))
const s4RbSub = await api('POST', `/schedule/versions/${s4SubRet.versionId}/rollback`)
const s4m3 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 替岗可回滚到操作前',
  s4RbSub.code === 0 && JSON.stringify(s4Cells(s4m3, s4StaffA)) === s4BeforeSub,
  `restored=${jump(s4RbSub)?.restored}`)
const s4CellBefore = JSON.stringify(s4Cells(s4m3, s4StaffA))
const s4OrigShift = cellOf(s4m3, s4OnA, 1).shiftId
const s4TargetShift = s4OrigShift === s4Shifts.A ? s4Shifts.B : s4Shifts.A
const s4Change = await api('PUT', '/schedule/schedules/cell', {
  year: S4Y, month: S4M, day: 1, staffId: s4OnA, shiftId: s4TargetShift
})
const s4ChangeRet = jump(s4Change)
ok('S4 手工换班返回版本/格子 id',
  s4Change.code === 0 && s4ChangeRet?.versionId > 0 && s4ChangeRet?.cellId > 0,
  `v${s4ChangeRet?.versionNo} cell=${s4ChangeRet?.cellId}`)
const s4m4 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 手工换班已落库', cellOf(s4m4, s4OnA, 1)?.shiftId === s4TargetShift)
const s4RbCell = await api('POST', `/schedule/versions/${s4ChangeRet.versionId}/rollback`)
const s4m5 = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 手工改格可回滚到操作前',
  s4RbCell.code === 0 && JSON.stringify(s4Cells(s4m5, s4StaffA)) === s4CellBefore,
  `restored=${jump(s4RbCell)?.restored}`)

// S4-07 删班次清需求、停用班次需求回显保留
const s4DemShift = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-S4清需求班`, shortName: '清需', startTime: '08:00', endTime: '16:00',
  color: '#67c23a', requiredCount: 1, sortNo: 44, active: 1
}))
const s4DemPost = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4清需求岗`, requiredCount: 1, schedulable: 1, sortNo: 43, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0,
  demands: s4Dem([[s4DemShift, s4All1]])
}))
const s4DelShift = await api('DELETE', `/schedule/shifts/${s4DemShift}`)
ok('S4 删除班次同时清理 sch_demand（无排班占用）', s4DelShift.code === 0, s4DelShift.message)
const s4DemPostAfter = (jump(await api('GET', '/schedule/posts')) || []).find((p) => p.id === s4DemPost)
ok('S4 删班次后岗位需求汇总归零', !!s4DemPostAfter &&
  (s4DemPostAfter.demandByWeekday || []).every((n) => n === 0),
  JSON.stringify(s4DemPostAfter?.demandByWeekday))
const s4DelDemPost = await api('DELETE', `/schedule/posts/${s4DemPost}`)
ok('S4 删除临时空岗位成功', s4DelDemPost.code === 0, s4DelDemPost.message)

const s4KeepShift = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-S4保留需求班`, shortName: '保留', startTime: '08:00', endTime: '16:00',
  color: '#8e6ee6', requiredCount: 1, sortNo: 45, active: 1
}))
const s4KeepCounts = [2, 2, 2, 2, 2, 1, 1]
const s4KeepPost = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4保留需求岗`, requiredCount: 2, schedulable: 1, sortNo: 44, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0,
  demands: s4Dem([[s4KeepShift, s4KeepCounts]])
}))
await api('PUT', `/schedule/shifts/${s4KeepShift}`, {
  name: `${tag}-S4保留需求班`, shortName: '保留', startTime: '08:00', endTime: '16:00',
  color: '#8e6ee6', requiredCount: 1, sortNo: 45, active: 0
})
const s4KeepVo = (jump(await api('GET', '/schedule/posts')) || []).find((p) => p.id === s4KeepPost)
const s4KeepRow = (s4KeepVo?.demands || []).find((r) => String(r.shiftId) === String(s4KeepShift))
ok('S4 编辑弹窗回显停用班次需求（active=0 且数值保留）',
  s4KeepRow?.active === 0 && JSON.stringify(s4KeepRow?.counts) === JSON.stringify(s4KeepCounts) &&
  (s4KeepVo?.demandByWeekday || []).every((n) => n === 0),
  JSON.stringify(s4KeepRow))
const s4KeepAllDemands = (s4KeepVo?.demands || []).flatMap((r) => (r.counts || []).map((c, i) => ({
  shiftId: r.shiftId, weekday: i + 1, requiredCount: Number(c || 0)
})))
const s4KeepSave = await api('PUT', `/schedule/posts/${s4KeepPost}`, {
  name: `${tag}-S4保留需求岗`, requiredCount: 2, schedulable: 1, sortNo: 44, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0, demands: s4KeepAllDemands
})
ok('S4 保存岗位需求不丢停用班次需求', s4KeepSave.code === 0, s4KeepSave.message)
await api('PUT', `/schedule/shifts/${s4KeepShift}`, {
  name: `${tag}-S4保留需求班`, shortName: '保留', startTime: '08:00', endTime: '16:00',
  color: '#8e6ee6', requiredCount: 1, sortNo: 45, active: 1
})
const s4KeepVo2 = (jump(await api('GET', '/schedule/posts')) || []).find((p) => p.id === s4KeepPost)
ok('S4 重新启用班次后原需求恢复', JSON.stringify(s4KeepVo2?.demandByWeekday) === JSON.stringify(s4KeepCounts),
  JSON.stringify(s4KeepVo2?.demandByWeekday))
const s4DelKeepPost = await api('DELETE', `/schedule/posts/${s4KeepPost}`)
const s4DelKeepShift = await api('DELETE', `/schedule/shifts/${s4KeepShift}`)
ok('S4 保留需求临时岗位/班次清理成功',
  s4DelKeepPost.code === 0 && s4DelKeepShift.code === 0,
  `${s4DelKeepPost.message}/${s4DelKeepShift.message}`)

// S4-08 cycleRest=0 / cycleWork=0 校验
const s4BadCycle = await api('POST', '/schedule/posts', {
  name: `${tag}-S4非法周期`, requiredCount: 1, schedulable: 1, active: 1,
  ruleType: 'CYCLE', cycleWork: 2, cycleRest: 0, demands: []
})
ok('S4 cycleRest=0 保存被拒 1001',
  s4BadCycle.code === 1001 && /休息天数/.test(s4BadCycle.message || ''),
  `${s4BadCycle.code} ${s4BadCycle.message}`)
const s4BadCycleWork = await api('POST', '/schedule/posts', {
  name: `${tag}-S4非法周期2`, requiredCount: 1, schedulable: 1, active: 1,
  ruleType: 'CYCLE', cycleWork: 0, cycleRest: 1, demands: []
})
ok('S4 cycleWork=0 保存被拒 1001',
  s4BadCycleWork.code === 1001 && /工作天数/.test(s4BadCycleWork.message || ''),
  `${s4BadCycleWork.code} ${s4BadCycleWork.message}`)

// S4-04 调岗同步：历史月份不变，当前及以后月份同步
const s4T1 = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4调岗A`, requiredCount: 1, schedulable: 1, sortNo: 46, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0, demands: []
}))
const s4T2 = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S4调岗B`, requiredCount: 1, schedulable: 1, sortNo: 47, active: 1,
  ruleType: 'MONTH_REST', monthRest: 0, demands: []
}))
const s4Move = jump(await api('POST', '/schedule/staffs', {
  name: `${tag}S4调岗员`, postId: s4T1, skills: 'S4', leaveDates: '', sortNo: 1, active: 1
}))
const s4HistSave = await api('PUT', '/schedule/schedules/cell', {
  year: s4HistY, month: s4HistM, day: 1, staffId: s4Move, shiftId: s4Shifts.A
})
const s4FutSave = await api('PUT', '/schedule/schedules/cell', {
  year: s4FutY, month: s4FutM, day: 1, staffId: s4Move, shiftId: s4Shifts.A
})
ok('S4 调岗场景建立（历史月与未来月各 1 格）',
  s4HistSave.code === 0 && s4FutSave.code === 0,
  `${s4HistSave.code}/${s4FutSave.code}`)
const s4MoveUpdate = await api('PUT', `/schedule/staffs/${s4Move}`, {
  name: `${tag}S4调岗员`, postId: s4T2, skills: 'S4', leaveDates: '', sortNo: 1, active: 1
})
ok('S4 人员调岗成功', s4MoveUpdate.code === 0, s4MoveUpdate.message)
const s4FutMx = jump(await api('GET', `/schedule/schedules?year=${s4FutY}&month=${s4FutM}`))
const s4FutRow = (s4FutMx.rows || []).find((r) => String(r.staffId) === String(s4Move))
const s4FutT1 = (s4FutMx.posts || []).find((p) => String(p.postId) === String(s4T1))
const s4FutT2 = (s4FutMx.posts || []).find((p) => String(p.postId) === String(s4T2))
ok('S4 调岗同步当前及以后月份排班岗位',
  String(s4FutRow?.postId) === String(s4T2) &&
  (s4FutT2?.gotByDay?.[1] || 0) === 1 && (s4FutT1?.gotByDay?.[1] || 0) === 0,
  `post=${s4FutRow?.postId} T1got=${s4FutT1?.gotByDay?.[1]} T2got=${s4FutT2?.gotByDay?.[1]}`)
const s4HistMx = jump(await api('GET', `/schedule/schedules?year=${s4HistY}&month=${s4HistM}`))
const s4HistT1 = (s4HistMx.posts || []).find((p) => String(p.postId) === String(s4T1))
const s4HistT2 = (s4HistMx.posts || []).find((p) => String(p.postId) === String(s4T2))
ok('S4 历史月份岗位归属保持不变',
  (s4HistT1?.gotByDay?.[1] || 0) === 1 && (s4HistT2?.gotByDay?.[1] || 0) === 0,
  `T1got=${s4HistT1?.gotByDay?.[1]} T2got=${s4HistT2?.gotByDay?.[1]}`)
const s4DelMoveBusy = await api('DELETE', `/schedule/staffs/${s4Move}`)
ok('S4 调岗后未来月有排班仍拒删 1009',
  s4DelMoveBusy.code === 1009 && /仍有排班/.test(s4DelMoveBusy.message || ''),
  `${s4DelMoveBusy.code} ${s4DelMoveBusy.message}`)

// S4-06 并发确认版本号 + S4-01 清空前快照 / 回滚恢复
const s4Conc = await Promise.all([1, 2, 3].map(() =>
  api('POST', `/schedule/schedules/confirm?year=${S4Y}&month=${S4M}`)))
const s4ConcNos = s4Conc.map((r) => jump(r)?.versionNo).filter((n) => n > 0).sort((a, b) => a - b)
ok('S4 并发确认 3 次全部成功且版本号唯一连续',
  s4Conc.every((r) => r.code === 0) && s4ConcNos.length === 3 &&
  s4ConcNos[1] === s4ConcNos[0] + 1 && s4ConcNos[2] === s4ConcNos[1] + 1,
  `${s4Conc.map((r) => r.code).join(',')} → ${s4ConcNos.join(',')}`)
const s4mBeforeReset = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
const s4BeforeResetCells = s4AllCells(s4mBeforeReset, s4StaffA.concat(s4StaffB))
const s4Reset = await api('DELETE', `/schedule/schedules?year=${S4Y}&month=${S4M}`)
const s4ResetRet = jump(s4Reset)
ok('S4 清空成功并返回 CLEAR 版本',
  s4Reset.code === 0 && Number(s4ResetRet?.deleted) === s4BeforeResetCells.length && Number(s4ResetRet?.versionId) > 0,
  `deleted=${s4ResetRet?.deleted} v=${s4ResetRet?.versionId}`)
const s4AfterResetMx = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
ok('S4 清空后当月无排班格', (s4AfterResetMx.stats?.cellCount || 0) === 0)
const s4VerList = jump(await api('GET', `/schedule/versions?year=${S4Y}&month=${S4M}`))
ok('S4 清空版本 action=CLEAR/cellCount 等于删除前格数且列表不含大字段',
  s4VerList[0]?.action === 'CLEAR' && Number(s4VerList[0]?.cellCount) === s4BeforeResetCells.length &&
  s4VerList.every((v) => !Object.keys(v).some((k) => /snapshot/i.test(k))),
  `${s4VerList[0]?.action}/${s4VerList[0]?.cellCount} vs ${s4BeforeResetCells.length}`)
const s4RbClear = await api('POST', `/schedule/versions/${s4ResetRet.versionId}/rollback`)
const s4RestoredMx = jump(await api('GET', `/schedule/schedules?year=${S4Y}&month=${S4M}`))
const s4RestoredCells = s4AllCells(s4RestoredMx, s4StaffA.concat(s4StaffB))
ok('S4 清空版本回滚逐格恢复（人员/日期/班次一致）',
  s4RbClear.code === 0 && Number(jump(s4RbClear)?.restored) === s4BeforeResetCells.length &&
  JSON.stringify(s4RestoredCells) === JSON.stringify(s4BeforeResetCells),
  `restored=${jump(s4RbClear)?.restored}/${s4BeforeResetCells.length}`)
const s4Reset2 = await api('DELETE', `/schedule/schedules?year=${S4Y}&month=${S4M}`)
ok('S4 回滚验证后再次清空', s4Reset2.code === 0 && jump(s4Reset2)?.deleted > 0, jump(s4Reset2)?.message)

// S4-09 审计 targetId 补齐
const s4AuditResp = await api('GET', '/system/audit-logs?module=schedule&page=1&size=500')
const s4AuditRows = (s4AuditResp.data?.list) || []
const s4HasAudit = (action, targetId) => s4AuditRows.some((a) =>
  a.action === action && Number(a.targetId) === Number(targetId))
ok('S4 排班写接口审计 targetId 补齐（generate/update/substitute/reset/confirm/export）',
  s4HasAudit('generate', s4ScopeRet?.versionId) &&
  s4HasAudit('update', s4ChangeRet?.cellId) &&
  s4HasAudit('substitute', s4SubRet?.cellId) &&
  s4HasAudit('reset', s4ResetRet?.versionId) &&
  s4HasAudit('confirm', jump(s4Conc[0])?.versionId) &&
  s4HasAudit('export', YEAR * 100 + MONTH),
  `auditRows=${s4AuditRows.length} code=${s4AuditResp.code}`)

// S4 隔离场景清理
for (const [y, m] of [[s4FutY, s4FutM], [s4HistY, s4HistM]]) {
  await api('DELETE', `/schedule/schedules?year=${y}&month=${m}`)
}
const s4CleanStaff = await Promise.all([...s4StaffA, ...s4StaffB, s4Inactive]
  .map((id) => api('DELETE', `/schedule/staffs/${id}`)))
ok('S4 隔离人员清理成功（排班已清空）', s4CleanStaff.every((r) => r.code === 0),
  s4CleanStaff.map((r) => `${r.code}`).join(','))
const s4CleanMove = await api('DELETE', `/schedule/staffs/${s4Move}`)
ok('S4 调岗人员清空排班后可删除', s4CleanMove.code === 0, s4CleanMove.message)
const s4CleanPosts = await Promise.all([s4PostA, s4PostB, s4T1, s4T2]
  .map((id) => api('DELETE', `/schedule/posts/${id}`)))
ok('S4 隔离岗位清理成功', s4CleanPosts.every((r) => r.code === 0),
  s4CleanPosts.map((r) => `${r.code}`).join(','))
const s4CleanShifts = await Promise.all([s4Shifts.A, s4Shifts.B, s4Shifts.Off]
  .map((id) => api('DELETE', `/schedule/shifts/${id}`)))
ok('S4 隔离班次清理成功', s4CleanShifts.every((r) => r.code === 0),
  s4CleanShifts.map((r) => `${r.code}`).join(','))

// ---------------------------------------------------------------- S5-01 乐观锁
const s5Shift = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-S5并发班`, shortName: '并发', startTime: '08:00', endTime: '16:00',
  color: '#409eff', requiredCount: 1, sortNo: 46, active: 1
}))
let s5Pair = []
let s5Round = 0
for (let i = 0; i < 20 && s5Pair.length === 0; i++) {
  const base = {
    name: `${tag}-S5并发班`, shortName: '并发', startTime: '08:00', endTime: '16:00',
    color: '#409eff', requiredCount: 1, sortNo: 46, active: 1
  }
  const bodyA = { ...base, remark: `s5-${i}-a` }
  const bodyB = { ...base, remark: `s5-${i}-b` }
  const rs = await Promise.all([
    api('PUT', `/schedule/shifts/${s5Shift}`, bodyA),
    api('PUT', `/schedule/shifts/${s5Shift}`, bodyB)
  ])
  s5Round = i + 1
  const codes = rs.map((r) => r.code).sort((a, b) => a - b)
  if (codes[0] === 0 && codes[1] === 1009) s5Pair = rs.map((r, idx) => ({ ...r, remark: idx === 0 ? bodyA.remark : bodyB.remark }))
}
const s5Win = s5Pair.find((r) => r.code === 0)
const s5Lose = s5Pair.find((r) => r.code === 1009)
const s5After = (jump(await api('GET', '/schedule/shifts')) || []).find((x) => String(x.id) === String(s5Shift))
ok('S5-01 班次并发更新仅一次成功、另一次 1009',
  !!s5Win && !!s5Lose && /已被他人修改/.test(s5Lose.message || ''),
  `round=${s5Round} codes=${s5Pair.map((r) => r.code).join('/')} msg=${s5Lose?.message || ''}`)
ok('S5-01 班次并发更新后库内为成功方提交值',
  !!s5Win && s5After?.remark === s5Win.remark, `db=${s5After?.remark} win=${s5Win?.remark}`)
const s5Del = await api('DELETE', `/schedule/shifts/${s5Shift}`)
ok('S5 并发班次清理成功', s5Del.code === 0, s5Del.message)

// ---------------------------------------------------------------- S6-07 权限门禁 / 需求保存不丢停用班次
const s6ShiftOff = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-S6停用班`, shortName: '停', startTime: '00:00', endTime: '08:00',
  color: '#909399', requiredCount: 1, sortNo: 48, active: 0
}))
const s6ShiftOn = jump(await api('POST', '/schedule/shifts', {
  name: `${tag}-S6启用班`, shortName: '启', startTime: '08:00', endTime: '16:00',
  color: '#409eff', requiredCount: 1, sortNo: 49, active: 1
}))
const s6Demands = [
  ...Array.from({ length: 7 }, (_, i) => ({ shiftId: s6ShiftOff, weekday: i + 1, requiredCount: 2 })),
  ...Array.from({ length: 7 }, (_, i) => ({ shiftId: s6ShiftOn, weekday: i + 1, requiredCount: 1 }))
]
const s6Post = jump(await api('POST', '/schedule/posts', {
  name: `${tag}-S6需求岗位`, requiredCount: 3, schedulable: 1, active: 1, sortNo: 48,
  ruleType: 'MONTH_REST', monthRest: 2, restWeekdays: '6,7', demands: s6Demands
}))
ok('S6 前置：创建停用/启用班次与带停用班次需求的岗位',
  !!s6ShiftOff && !!s6ShiftOn && !!s6Post,
  `shiftOff=${s6ShiftOff} shiftOn=${s6ShiftOn} post=${s6Post}`)
const s6PostOne = (jump(await api('GET', '/schedule/posts')) || []).find((p) => String(p.id) === String(s6Post))
const s6RowOff = (s6PostOne?.demands || []).find((d) => String(d.shiftId) === String(s6ShiftOff))
const s6RowOn = (s6PostOne?.demands || []).find((d) => String(d.shiftId) === String(s6ShiftOn))
ok('S6 岗位接口回显全部班次（含停用班次已保存需求）',
  !!s6RowOff && s6RowOff.active === 0 && (s6RowOff.counts || []).every((c) => Number(c) === 2)
  && !!s6RowOn && (s6RowOn.counts || []).every((c) => Number(c) === 1),
  `rows=${(s6PostOne?.demands || []).length} off=${JSON.stringify(s6RowOff?.counts)} on=${JSON.stringify(s6RowOn?.counts)}`)
ok('S6 岗位需求汇总只算启用班次（停用班次不进人天）',
  (s6PostOne?.demandByWeekday || []).every((c) => Number(c) === 1),
  JSON.stringify(s6PostOne?.demandByWeekday))
// 模拟需求弹窗再次保存（含停用班次的新数值）：停用班次需求不能被清掉
const s6UpdateDemands = [
  ...Array.from({ length: 7 }, (_, i) => ({ shiftId: s6ShiftOff, weekday: i + 1, requiredCount: 3 })),
  ...Array.from({ length: 7 }, (_, i) => ({ shiftId: s6ShiftOn, weekday: i + 1, requiredCount: 1 }))
]
const s6Upd = await api('PUT', `/schedule/posts/${s6Post}`, {
  name: `${tag}-S6需求岗位`, requiredCount: 3, schedulable: 1, active: 1, sortNo: 48,
  ruleType: 'MONTH_REST', monthRest: 2, restWeekdays: '6,7', demands: s6UpdateDemands
})
const s6PostTwo = (jump(await api('GET', '/schedule/posts')) || []).find((p) => String(p.id) === String(s6Post))
const s6RowOff2 = (s6PostTwo?.demands || []).find((d) => String(d.shiftId) === String(s6ShiftOff))
ok('S6 需求弹窗保存不丢停用班次（新需求已落库）',
  s6Upd.code === 0 && !!s6RowOff2 && (s6RowOff2.counts || []).every((c) => Number(c) === 3),
  `upd=${s6Upd.code} off=${JSON.stringify(s6RowOff2?.counts)}`)

// 只读角色（仅 view）直接调写接口一律 1006，读接口正常；前端按钮按权限隐藏（代码核对）
const s6Digits = String(Date.now()).slice(-5)
const s6RoleId = Number(jump(await api('POST', '/system/roles', {
  code: `SCHRO${s6Digits}`, name: `${tag}-排班只读角色`, remark: tag
})))
const s6Perm = await api('PUT', `/system/roles/${s6RoleId}/perms`, {
  perms: [
    'schedule.schedules:view', 'schedule.posts:view', 'schedule.shifts:view',
    'schedule.staffs:view', 'schedule.versions:view'
  ],
  dataScope: 'ALL'
})
const s6Username = `schro_${s6Digits}`
const s6RealName = `${tag}-排班只读用户`
const s6UserCreate = await api('POST', '/system/users', {
  username: s6Username, realName: s6RealName, post: '验收', password: 'Test@123', status: 1, roleIds: [s6RoleId]
})
const s6Uid = Number(jump(s6UserCreate))
const s6Token = s6UserCreate.code === 0 ? await loginAs(s6Username, 'Test@123') : ''
ok('S6 只读角色创建/授权/登录成功', s6RoleId > 0 && s6Perm.code === 0 && !!s6Token,
  `role=${s6RoleId} perm=${s6Perm.code} user=${s6UserCreate.code} ${s6Perm.message || ''}`)

const s6ReadMx = await apiAs('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`, undefined, s6Token)
ok('S6 只读用户可查看月度排班矩阵', s6ReadMx.code === 0 && !!s6ReadMx.data,
  `${s6ReadMx.code} ${s6ReadMx.message || ''}`)
const s6ReadPosts = await apiAs('GET', '/schedule/posts', undefined, s6Token)
const s6ReadShifts = await apiAs('GET', '/schedule/shifts', undefined, s6Token)
const s6ReadStaffs = await apiAs('GET', '/schedule/staffs', undefined, s6Token)
ok('S6 只读用户可查看基础资料（岗位/班次/人员）',
  s6ReadPosts.code === 0 && s6ReadShifts.code === 0 && s6ReadStaffs.code === 0,
  `${s6ReadPosts.code}/${s6ReadShifts.code}/${s6ReadStaffs.code}`)

// 写接口逐个探：权限注解在参数解析前拦截，非法入参也应先得到 1006
const s6Cell = await apiAs('PUT', '/schedule/schedules/cell',
  { year: YEAR, month: MONTH, day: 1, staffId: 1, shiftId: 1 }, s6Token)
ok('S6 只读用户换班被拒 1006', s6Cell.code === 1006, `${s6Cell.code} ${s6Cell.message || ''}`)
const s6Confirm = await apiAs('POST', `/schedule/schedules/confirm?year=${YEAR}&month=${MONTH}`, undefined, s6Token)
ok('S6 只读用户确认排班被拒 1006', s6Confirm.code === 1006, `${s6Confirm.code}`)
const s6PostCreate = await apiAs('POST', '/schedule/posts', { name: `${tag}-越权岗`, requiredCount: 1 }, s6Token)
ok('S6 只读用户新增岗位被拒 1006', s6PostCreate.code === 1006, `${s6PostCreate.code}`)
const s6ShiftCreate = await apiAs('POST', '/schedule/shifts', { name: `${tag}-越权班` }, s6Token)
ok('S6 只读用户新增班次被拒 1006', s6ShiftCreate.code === 1006, `${s6ShiftCreate.code}`)
const s6StaffCreate = await apiAs('POST', '/schedule/staffs', { name: `${tag}-越权人`, postId: 1 }, s6Token)
ok('S6 只读用户新增人员被拒 1006', s6StaffCreate.code === 1006, `${s6StaffCreate.code}`)
const s6Rollback = await apiAs('POST', '/schedule/versions/1/rollback', undefined, s6Token)
ok('S6 只读用户回滚版本被拒 1006', s6Rollback.code === 1006, `${s6Rollback.code}`)
const s6Export = await rawTextAs(`/schedule/schedules/export?year=${YEAR}&month=${MONTH}`, s6Token)
let s6ExportCode = null
try { s6ExportCode = JSON.parse(s6Export.text).code } catch (e) { s6ExportCode = 'non-json' }
ok('S6 只读用户导出排班表被拒 1006', s6ExportCode === 1006, `status=${s6Export.status} code=${s6ExportCode}`)
// 自动排班/清空走 delete 权限 + 管理密码：先通过管理密码校验，再验证权限拦截为 1006
const s6Mp = await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, s6Token)
const s6Gen = await apiAs('POST', '/schedule/schedules/generate',
  { year: YEAR, month: MONTH, postIds: [], shiftIds: [] }, s6Token)
ok('S6 只读用户自动排班被拒 1006（非 1002）', s6Mp.code === 0 && s6Gen.code === 1006,
  `mp=${s6Mp.code} gen=${s6Gen.code} ${s6Gen.message || ''}`)
const s6Reset = await apiAs('DELETE', `/schedule/schedules?year=${YEAR}&month=${MONTH}`, undefined, s6Token)
ok('S6 只读用户清空本月被拒 1006', s6Reset.code === 1006, `${s6Reset.code} ${s6Reset.message || ''}`)

// 清理 S6 临时数据
const s6Clean = []
s6Clean.push((await api('DELETE', `/schedule/posts/${s6Post}`)).code)
s6Clean.push((await api('DELETE', `/schedule/shifts/${s6ShiftOff}`)).code)
s6Clean.push((await api('DELETE', `/schedule/shifts/${s6ShiftOn}`)).code)
ok('S6 临时岗位/班次清理成功', s6Clean.every((c) => c === 0), s6Clean.join(','))
const s6Unbind = await api('PUT', `/system/users/${s6Uid}`, {
  username: s6Username, realName: s6RealName, post: '验收', status: 0, roleIds: []
})
const s6DelRole = await api('DELETE', `/system/roles/${s6RoleId}`)
ok('S6 临时只读用户解绑、角色删除成功', s6Unbind.code === 0 && s6DelRole.code === 0,
  `${s6Unbind.code}/${s6DelRole.code}`)

// ---------------------------------------------------------------- 汇总
const failed = results.filter((r) => !r.pass)
console.log(`\n==== ${results.length - failed.length}/${results.length} 通过 ====`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(` - ${f.name} ${f.extra}`))
  process.exit(1)
}
