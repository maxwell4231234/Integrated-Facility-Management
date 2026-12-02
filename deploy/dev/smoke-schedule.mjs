// 排班管理模块接口回归脚本（新规则版）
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

const preReset = await api('DELETE', `/schedule/schedules?year=${YEAR}&month=${MONTH}`)
ok('清空回归月份（可重复执行）', preReset.code === 0 || /不需要清空/.test(preReset.message || ''), preReset.message)

// ---------------------------------------------------------------- 字典 / 标签
const labels = jump(await api('GET', '/schedule/meta/labels'))
ok('labels 暴露状态/动作/来源', labels.statuses?.length === 3 && labels.actions?.length === 3 && labels.sources?.length === 2)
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
const saveVersion = versions.find((v) => v.action === 'SAVE')
const cmp = jump(await api('GET', `/schedule/versions/compare?leftId=${saveVersion.id}&rightId=${versions[0].id}`))
ok('版本对比返回差异明细', Array.isArray(cmp.diffs) && cmp.diffs.length > 0, `${cmp?.diffs?.length} 处差异`)
ok('版本对比能看出替岗对象',
  cmp.diffs.some((d) => /（替.+）/.test(`${d.leftShift || ''}|${d.rightShift || ''}`)),
  JSON.stringify(cmp.diffs.find((d) => /（替/.test(JSON.stringify(d)))))

// 把替岗格置休，再回滚，验证快照保留 substitute_for / is_substitute / postId
await api('PUT', '/schedule/schedules/cell', {
  year: YEAR, month: MONTH, day: leaveDay, staffId: staffOff, shiftId: null
})
const m4 = jump(await api('GET', `/schedule/schedules?year=${YEAR}&month=${MONTH}`))
ok('置休后替岗标记消失且缺口回升', (m4.stats.substituteCount || 0) === 0 && m4.stats.gapPeople === gapBefore,
  `缺口 ${m4.stats.gapPeople}`)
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
  versions2[0]?.action === 'ROLLBACK' && versions2.length === versions.length + 1,
  `v${versions2[0]?.versionNo} ${versions2[0]?.actionLabel}`)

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
ok('清空操作也留下版本（可回滚）', finalVersions.some((v) => /清空/.test(v.changeSummary || '')),
  finalVersions[0]?.changeSummary)

// ---------------------------------------------------------------- 汇总
const failed = results.filter((r) => !r.pass)
console.log(`\n==== ${results.length - failed.length}/${results.length} 通过 ====`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(` - ${f.name} ${f.extra}`))
  process.exit(1)
}
