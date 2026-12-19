// 合同管理模块接口回归脚本（143 项断言）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-contract.mjs
// 可用环境变量覆盖：
//   PM_API         默认 http://127.0.0.1:18183/api  —— 脚本会建合同、改合同、传附件，别指向正式库
//   PM_USER / PM_PWD        默认 admin / Admin@123
//   PM_MANAGE_PWD           默认 Manage@123
//
// 自建自清：所有测试合同名都以「[SMK]」开头，脚本结束按 id + 名称双校验后删除；
// 关联测试用自建的两个临时维保项目（reschedule:false，不触发排程），结束时连同合同一起删除，
// 因此可重复运行，也不会踩到演示数据里「项目已被某份合同占用」的互斥校验。
//
// 注意：接口开启了 default-property-inclusion: non_null，null 字段不会出现在 JSON 里，
// 所以断言统一用 `== null`（同时覆盖 null 与 undefined），不要用 `=== null`。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
const TAG = '[SMK]'
let TOKEN = ''
const results = []
const createdIds = []
let itemX = 0, itemY = 0, itemZ = 0
const createdRoles = []
const createdUsers = []
const extraItems = []
const num = (v) => Number(v)
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}
const pad = (n) => String(n).padStart(2, '0')
function d(offset = 0) {
  const t = new Date()
  t.setDate(t.getDate() + offset)
  return `${t.getFullYear()}-${pad(t.getMonth() + 1)}-${pad(t.getDate())}`
}
const ymd = d().replace(/-/g, '')
// 自定义编号带时分秒，避免上一轮软删的编号仍占唯一键导致本轮撞号
const stamp = `${pad(new Date().getHours())}${pad(new Date().getMinutes())}${pad(new Date().getSeconds())}`
const CUSTOM_NO = `HT-SMK-${ymd}-${stamp}`

async function api(method, path, body) {
  const headers = { Authorization: `Bearer ${TOKEN}` }
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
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
async function loginAs(username, password) {
  const r = await fetch(BASE + '/system/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password })
  })
  const j = await r.json().catch(() => ({}))
  if (j.code !== 0) throw new Error(`临时用户登录失败 ${username}: ${j.code} ${j.message || ''}`)
  return j.data.token
}
async function raw(method, path, body, auth = true, token = null) {
  const headers = {}
  if (auth) headers.Authorization = `Bearer ${token || TOKEN}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  const buf = Buffer.from(await r.arrayBuffer())
  return { status: r.status, headers: r.headers, buf }
}
/** 导出归档是「先回响应再写归档」，偶发几十毫秒竞态，轮询等待 */
async function archivesOf(trigger, tries = 8) {
  for (let i = 0; i < tries; i++) {
    const r = await api('GET', '/system/archives?module=contract&objectType=ctr_contract&page=1&size=200')
    const list = r.data?.list || []
    if (!trigger || list.some((a) => a.triggerType === trigger)) {
      return list
    }
    await sleep(120)
  }
  return []
}

// 1x1 红色 PNG，用作扫描件
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8AAAwAB/gGiAgAAAABJRU5ErkJggg==',
  'base64'
)

// ---------- 登录与权限 ----------
const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
TOKEN = login?.data?.token
ok('登录获取 token', !!TOKEN)
const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('管理密码验证通过', mv.code === 0, mv.data?.expireAt)

try {
// 临时维保项目：关联用例专用（X 反写/重挂、Y 终止、Z 互斥），
// reschedule=false 不生成任何排程，跑完随合同一起删除
async function mkItem(suffix) {
  const r = await api('POST', '/maintenance/items', {
    name: `${TAG} 合同关联测试项目${suffix}-${stamp}`, system: 'OTHER', mode: 'OUT', cycle: 'YEAR',
    content: '接口回归脚本临时项目，跑完即删', owner: '工程部',
    startMonth: 1, anchorDay: 5, active: 1, reschedule: false
  })
  if (r.code !== 0) throw new Error('创建临时维保项目失败：' + r.message)
  return r.data
}
itemX = await mkItem('A')
itemY = await mkItem('B')
itemZ = await mkItem('C')
ok('准备 3 个临时维保项目（reschedule=false，不触发排程）',
  !!itemX && !!itemY && !!itemZ, `X=${itemX} Y=${itemY} Z=${itemZ}`)

// ---------- 字典 ----------
const meta = await api('GET', '/contract/meta')
const md = meta.data || {}
ok('字典：3 种合同类型', md.types?.length === 3, md.types?.map((t) => t.label).join('/'))
ok('字典：3 种状态', md.statuses?.length === 3, md.statuses?.map((t) => t.label).join('/'))
ok('字典：6 种付款方式', md.payMethods?.length === 6, `${md.payMethods?.length} 项`)
ok('字典：到期档位 90/30/7',
  JSON.stringify(md.expiryBuckets?.map((b) => b.days)) === '[90,30,7]',
  md.expiryBuckets?.map((b) => b.label).join('/'))
ok('字典：默认到期提醒 90 天、默认类型服务类',
  md.defaults?.expiryDays === 90 && md.defaults?.type === 'SERVICE')
ok('编号提示语是静态文案（打开弹窗不消耗序列）',
  typeof md.nextContractNo === 'string' && md.nextContractNo.includes('自动生成'), md.nextContractNo)

const dash0 = await api('GET', '/contract/dashboard')
ok('概览接口可用（5 个计数 + 3 档 + 类型分布）',
  dash0.code === 0 && num(dash0.data.total) >= 0 &&
  dash0.data.buckets.length === 3 && Array.isArray(dash0.data.byType),
  `total=${dash0.data?.total} active=${dash0.data?.active}`)

// ---------- 新增：留空自动编号 ----------
const c1 = await api('POST', '/contract/contracts', {
  name: `${TAG} 电梯系统委外维保合同`,
  partyB: '通力电梯（中国）有限公司',
  type: 'SERVICE',
  signDate: d(-30),
  effectiveStart: d(-30),
  effectiveEnd: null,
  amount: 128000,
  payMethod: 'YEAR',
  contact: '张伟',
  phone: '13800001111',
  remark: '长期有效，按年续签'
})
const id1 = c1.data
createdIds.push(id1)
ok('新增合同（编号留空 → 自动生成）', c1.code === 0 && !!id1, `id=${id1}`)

const v1 = (await api('GET', `/contract/contracts/${id1}`)).data
ok('自动编号格式 HT-年-三位序号', /^HT-\d{4}-\d{3}$/.test(v1.contractNo), v1.contractNo)
ok('长期合同：无到期日 → 剩余天数不下发、区间显示「长期」',
  v1.daysLeft == null && v1.effectiveLabel.endsWith('长期'), v1.effectiveLabel)
ok('展示状态为生效中且类型/付款方式已翻译',
  v1.status === 'ACTIVE' && v1.typeLabel === '服务类' && v1.payMethodLabel === '按年支付',
  `${v1.statusLabel} / ${v1.typeLabel} / ${v1.payMethodLabel}`)
ok('新增未关联项目、未带附件', !v1.itemCount && v1.hasFile === false && !v1.fileName)

const c2 = await api('POST', '/contract/contracts', {
  name: `${TAG} 消防设施年度检测服务合同`,
  partyB: '中安消防技术服务有限公司',
  type: 'ENGINEERING',
  effectiveStart: d(-300),
  effectiveEnd: d(20),
  amount: 56000,
  payMethod: 'PROGRESS',
  contact: '李强'
})
const id2 = c2.data
createdIds.push(id2)
const v2 = (await api('GET', `/contract/contracts/${id2}`)).data
ok('第二份自动编号按年递增（不跨日重置）',
  num(v2.contractNo.split('-')[2]) === num(v1.contractNo.split('-')[2]) + 1,
  `${v1.contractNo} → ${v2.contractNo}`)
ok('20 天后到期：剩余 20 天且在 90 天提醒内',
  num(v2.daysLeft) === 20 && v2.expiring === true, `daysLeft=${v2.daysLeft} expiring=${v2.expiring}`)

// ---------- 编号唯一 / 自定义编号 ----------
const dup = await api('POST', '/contract/contracts', {
  contractNo: v1.contractNo, name: `${TAG} 重号测试`, type: 'SERVICE'
})
ok('合同编号重复被拒（1009 冲突）', dup.code === 1009, dup.message)

const custom = await api('POST', '/contract/contracts', {
  contractNo: CUSTOM_NO, name: `${TAG} 自定义编号合同`, type: 'PURCHASE', amount: 3200
})
const id3 = custom.data
createdIds.push(id3)
ok('自定义编号可用', custom.code === 0 &&
  (await api('GET', `/contract/contracts/${id3}`)).data.contractNo === CUSTOM_NO)

// ---------- 参数校验 ----------
const e1 = await api('POST', '/contract/contracts', {
  name: `${TAG} 区间颠倒`, effectiveStart: d(10), effectiveEnd: d(1)
})
ok('生效日期晚于到期日期被拒', e1.code !== 0, e1.message)
const e2 = await api('POST', '/contract/contracts', { name: `${TAG} 负金额`, amount: -1 })
ok('金额为负被拒', e2.code !== 0, e2.message)
const e3 = await api('POST', '/contract/contracts', { name: `${TAG} 未知类型`, type: 'ABC' })
ok('未知合同类型被拒', e3.code !== 0, e3.message)
const e4 = await api('POST', '/contract/contracts', { name: `${TAG} 未知付款方式`, payMethod: 'XYZ' })
ok('未知付款方式被拒', e4.code !== 0, e4.message)
const e5 = await api('POST', '/contract/contracts', { name: '   ' })
ok('合同名称为空被拒', e5.code !== 0, e5.message)
ok('校验失败未产生脏数据（仍为 3 份测试合同）',
  num((await api('GET', `/contract/contracts?page=1&size=100&keyword=${encodeURIComponent(TAG)}`)).data.total) === 3)

// ---------- 展示状态实时计算 ----------
const c3 = await api('POST', '/contract/contracts', {
  name: `${TAG} 已过期采购合同`,
  partyB: '华信机电设备有限公司',
  type: 'PURCHASE',
  effectiveStart: d(-400),
  effectiveEnd: d(-10),
  amount: 8600,
  payMethod: 'ONCE'
})
const id3b = c3.data
createdIds.push(id3b)
const v3 = (await api('GET', `/contract/contracts/${id3b}`)).data
ok('到期日已过 → 展示状态实时算为已到期',
  v3.status === 'EXPIRED' && num(v3.daysLeft) === -10 && v3.expiring === false,
  `${v3.statusLabel} / daysLeft=${v3.daysLeft}`)

const c4 = await api('POST', '/contract/contracts', {
  name: `${TAG} 待终止的保洁服务合同`,
  partyB: '洁美物业服务有限公司',
  type: 'SERVICE',
  effectiveStart: d(-60),
  effectiveEnd: d(300),
  amount: 42000,
  payMethod: 'QUARTER',
  itemIds: [itemY]
})
const id4 = c4.data
createdIds.push(id4)
const v4 = (await api('GET', `/contract/contracts/${id4}`)).data
ok('300 天后到期：不在 90 天提醒内', v4.status === 'ACTIVE' && v4.expiring === false, `daysLeft=${v4.daysLeft}`)
ok('新增时带项目 → 关联数与项目名正确',
  num(v4.itemCount) === 1 && v4.itemNames[0] === `${TAG} 合同关联测试项目B-${stamp}`, v4.itemNames.join('、'))

// ---------- 列表筛选 ----------
const kw = await api('GET', `/contract/contracts?page=1&size=100&keyword=${encodeURIComponent(TAG)}`)
ok('关键字筛选（名称前缀命中 5 份测试合同）', num(kw.data.total) === 5, `total=${kw.data.total}`)
const byNo = await api('GET', `/contract/contracts?page=1&size=10&keyword=${v1.contractNo}`)
ok('关键字筛选（合同号精确命中 1 份）', num(byNo.data.total) === 1, `total=${byNo.data.total}`)
const byParty = await api('GET', `/contract/contracts?page=1&size=10&keyword=${encodeURIComponent('通力电梯')}`)
ok('关键字筛选（乙方命中）', num(byParty.data.total) >= 1, `total=${byParty.data.total}`)

const byType = await api('GET', '/contract/contracts?page=1&size=100&type=PURCHASE')
ok('类型筛选：返回项全为采购类',
  byType.data.list.length > 0 && byType.data.list.every((r) => r.type === 'PURCHASE'),
  `total=${byType.data.total}`)

const byExpired = await api('GET', '/contract/contracts?page=1&size=100&status=EXPIRED')
ok('状态筛选「已到期」：按展示状态过滤且不含已终止',
  byExpired.data.list.every((r) => r.status === 'EXPIRED' && num(r.daysLeft) < 0) &&
  byExpired.data.list.some((r) => r.id === id3b),
  `total=${byExpired.data.total}`)
const byActive = await api('GET', '/contract/contracts?page=1&size=100&status=ACTIVE')
ok('状态筛选「生效中」：不含已过期合同',
  byActive.data.list.every((r) => r.status === 'ACTIVE') &&
  !byActive.data.list.some((r) => r.id === id3b),
  `total=${byActive.data.total}`)

const exp30 = await api('GET', '/contract/contracts?page=1&size=100&expiringDays=30')
ok('到期档位筛选 30 天：命中 20 天后到期的合同、排除已过期',
  exp30.data.list.some((r) => r.id === id2) && !exp30.data.list.some((r) => r.id === id3b),
  `total=${exp30.data.total}`)
const exp7 = await api('GET', '/contract/contracts?page=1&size=100&expiringDays=7')
ok('到期档位筛选 7 天：不含 20 天后到期的合同', !exp7.data.list.some((r) => r.id === id2), `total=${exp7.data.total}`)

const rangeQ = await api('GET', `/contract/contracts?page=1&size=100&endFrom=${d(1)}&endTo=${d(30)}`)
ok('到期区间筛选（1~30 天内）命中 20 天合同',
  rangeQ.data.list.some((r) => r.id === id2) && !rangeQ.data.list.some((r) => r.id === id3b),
  `total=${rangeQ.data.total}`)

const sorted = await api('GET', '/contract/contracts?page=1&size=100')
const ends = sorted.data.list.map((r) => r.effectiveEnd).filter((v) => !!v)
ok('列表按到期日升序，长期有效（无到期日）排最后',
  ends.every((v, i) => i === 0 || ends[i - 1] <= v) &&
  sorted.data.list[sorted.data.list.length - 1].effectiveEnd == null,
  `${sorted.data.list.length} 条，末条 ${sorted.data.list[sorted.data.list.length - 1].contractNo}`)

// ---------- refresh-status：落库 + 可恢复 + 幂等 ----------
const rs1 = await api('POST', '/contract/contracts/refresh-status')
ok('批量刷新返回变更统计', rs1.code === 0 && typeof rs1.data.expired !== 'undefined' && rs1.data.message,
  rs1.data.message)
ok('刷新把已过期合同的库内状态置为 EXPIRED',
  (await api('GET', `/contract/contracts/${id3b}`)).data.status === 'EXPIRED')
const rs2 = await api('POST', '/contract/contracts/refresh-status')
ok('刷新幂等：再刷一次变更数为 0', num(rs2.data.changed) === 0,
  `expired=${rs2.data.expired} revived=${rs2.data.revived}`)

// 到期日改回将来 → 展示立刻恢复 ACTIVE，同时库内状态被 update 归一
const backToFuture = await api('PUT', `/contract/contracts/${id3b}`, {
  name: `${TAG} 已过期采购合同`, partyB: '华信机电设备有限公司',
  type: 'PURCHASE', effectiveStart: d(-400), effectiveEnd: d(45), amount: 8600, payMethod: 'ONCE'
})
ok('编辑时编号留空则保留原编号',
  backToFuture.code === 0 &&
  (await api('GET', `/contract/contracts/${id3b}`)).data.contractNo === v3.contractNo,
  v3.contractNo)
const revivedVo = (await api('GET', `/contract/contracts/${id3b}`)).data
ok('到期日改回将来 → 展示状态立刻恢复生效中', revivedVo.status === 'ACTIVE', revivedVo.statusLabel)
const rs3 = await api('POST', '/contract/contracts/refresh-status')
ok('编辑已把库内状态归一为 ACTIVE，刷新无需再恢复（revived=0）',
  num(rs3.data.revived) === 0 && (await api('GET', `/contract/contracts/${id3b}`)).data.status === 'ACTIVE',
  `revived=${rs3.data.revived}`)
const rs4 = await api('POST', '/contract/contracts/refresh-status')
ok('恢复后再刷新同样幂等', num(rs4.data.changed) === 0, `changed=${rs4.data.changed}`)

// ---------- expiring 接口 ----------
const expApi = await api('GET', '/contract/contracts/expiring?days=60')
ok('即将到期清单（60 天）按到期日升序且含 20 天合同',
  expApi.code === 0 && expApi.data.some((r) => r.id === id2) &&
  expApi.data.every((r, i) => i === 0 || expApi.data[i - 1].effectiveEnd <= r.effectiveEnd),
  `${expApi.data.length} 条`)
const expApi90 = await api('GET', '/contract/contracts/expiring')
ok('即将到期清单默认 90 天', expApi90.code === 0 && expApi90.data.some((r) => r.id === id2), `${expApi90.data.length} 条`)

// ---------- 关联：反写 / 物理删除可重挂 / 明细 ----------
const rel1 = await api('PUT', `/contract/contracts/${id1}/items`, { itemIds: [itemX] })
ok('整单重挂关联（1 个项目）', rel1.code === 0 && num(rel1.data.itemCount) === 1,
  `before=${num(rel1.data?.before)} after=${num(rel1.data?.itemCount)}`)
const itemBack = (await api('GET', `/maintenance/items/${itemX}`)).data
ok('关联后反向维护维保项目的合同号与区间',
  itemBack.contractNo === v1.contractNo && itemBack.contractStart === d(-30) && itemBack.contractEnd == null,
  `${itemBack.contractNo} / ${itemBack.contractStart} ~ ${itemBack.contractEnd ?? '长期'}`)

const rel2 = await api('PUT', `/contract/contracts/${id1}/items`, { itemIds: [itemX] })
ok('同一集合重复保存不撞 (contract_id,item_id) 唯一键（关联表物理删除）',
  rel2.code === 0 && num(rel2.data.before) === 1 && num(rel2.data.itemCount) === 1,
  `before=${num(rel2.data?.before)} after=${num(rel2.data?.itemCount)}`)

const rel3 = await api('PUT', `/contract/contracts/${id1}/items`, { itemIds: [] })
ok('解除关联', rel3.code === 0 && num(rel3.data.itemCount) === 0)
const itemBack2 = (await api('GET', `/maintenance/items/${itemX}`)).data
ok('解除关联后反写被清空（只清本合同持有的值）',
  !itemBack2.contractNo && !itemBack2.contractStart, itemBack2.contractNo ?? 'null')
const rel4 = await api('PUT', `/contract/contracts/${id1}/items`, { itemIds: [itemX] })
ok('解除后可再次关联', rel4.code === 0 && num(rel4.data.itemCount) === 1)
const relDetail = await api('GET', `/contract/contracts/${id1}/items`)
ok('关联明细返回项目名（不是裸 id）',
  relDetail.code === 0 && relDetail.data[0]?.itemName === `${TAG} 合同关联测试项目A-${stamp}`,
  JSON.stringify(relDetail.data[0]))

// ---------- 互斥：一个项目同一时间只允许一份有效合同 ----------
const c6 = await api('POST', '/contract/contracts', {
  name: `${TAG} 配电房巡检合同（2026 年度）`,
  type: 'SERVICE', effectiveStart: d(-10), effectiveEnd: d(120), amount: 15000
})
const id6 = c6.data
createdIds.push(id6)
const rel6 = await api('PUT', `/contract/contracts/${id6}/items`, { itemIds: [itemZ] })
ok('首份合同可关联项目', rel6.code === 0 && num(rel6.data.itemCount) === 1)

const c7 = await api('POST', '/contract/contracts', {
  name: `${TAG} 配电房巡检合同（同期，应被拒）`,
  type: 'SERVICE', effectiveStart: d(60), effectiveEnd: d(300), amount: 18000
})
const id7 = c7.data
createdIds.push(id7)
const conflict = await api('PUT', `/contract/contracts/${id7}/items`, { itemIds: [itemZ] })
ok('同项目同期重叠 → 拒绝关联（1009）',
  conflict.code === 1009 && /一份有效合同/.test(conflict.message || ''), conflict.message)
ok('冲突后未写入半条关联（项目仍只挂在首份合同）',
  num((await api('GET', `/contract/contracts/${id7}`)).data.itemCount || 0) === 0)

await api('PUT', `/contract/contracts/${id7}`, {
  name: `${TAG} 配电房巡检合同（接续下一年度）`, type: 'SERVICE',
  effectiveStart: d(365), effectiveEnd: d(730), amount: 18000
})
const crossOk = await api('PUT', `/contract/contracts/${id7}/items`, { itemIds: [itemZ] })
ok('区间不重叠（接续下一年度）允许关联同一项目',
  crossOk.code === 0 && num(crossOk.data.itemCount) === 1, `itemCount=${num(crossOk.data?.itemCount)}`)
const itemBoth = (await api('GET', `/maintenance/items/${itemZ}`)).data
const v7 = (await api('GET', `/contract/contracts/${id7}`)).data
ok('同一项目被两份不重叠合同关联时，反写取最新一份',
  itemBoth.contractNo === v7.contractNo && itemBoth.contractStart === d(365) && itemBoth.contractEnd === d(730),
  `${itemBoth.contractNo} ${itemBoth.contractStart}~${itemBoth.contractEnd}`)

// S3-09：更新合同（不传 itemIds）改区间/合同号时，仍要重跑互斥并刷新项目反写
const upd7 = await api('PUT', `/contract/contracts/${id7}`, {
  name: `${TAG} 配电房巡检合同（接续下一年度）`, type: 'SERVICE',
  effectiveStart: d(400), effectiveEnd: d(700), amount: 18000
})
const itemAfterUpd7 = (await api('GET', `/maintenance/items/${itemZ}`)).data
ok('PUT 只改区间不传 itemIds → 项目反写同步新区间',
  upd7.code === 0 && itemAfterUpd7.contractStart === d(400) && itemAfterUpd7.contractEnd === d(700),
  `${upd7.code} ${itemAfterUpd7.contractStart}~${itemAfterUpd7.contractEnd}`)
const upd7Conflict = await api('PUT', `/contract/contracts/${id7}`, {
  name: `${TAG} 配电房巡检合同（接续下一年度）`, type: 'SERVICE',
  effectiveStart: d(-5), effectiveEnd: d(100), amount: 18000
})
ok('PUT 只改区间不传 itemIds 撞互斥 → 1009', upd7Conflict.code === 1009, `${upd7Conflict.code} ${upd7Conflict.message}`)
const v7AfterConflict = (await api('GET', `/contract/contracts/${id7}`)).data
ok('互斥冲突后合同日期未被改动', v7AfterConflict.effectiveStart === d(400), v7AfterConflict.effectiveStart)

// ---------- 终止 ----------
const termEmpty = await api('POST', `/contract/contracts/${id4}/terminate`, { reason: '  ' })
ok('终止原因为空被拒', termEmpty.code !== 0, termEmpty.message)
const termFuture = await api('POST', `/contract/contracts/${id4}/terminate`, {
  reason: '终止日期填到未来', terminateDate: d(1)
})
ok('终止日期晚于今天被拒（1001）', termFuture.code === 1001, `${termFuture.code} ${termFuture.message}`)
const termEarly = await api('POST', `/contract/contracts/${id4}/terminate`, {
  reason: '终止日期早于生效', terminateDate: d(-90)
})
ok('终止日期早于合同生效日被拒（1001）', termEarly.code === 1001, `${termEarly.code} ${termEarly.message}`)

const term = await api('POST', `/contract/contracts/${id4}/terminate`, {
  reason: '对方连续两月未按约到场，协商解除', terminateDate: d()
})
ok('终止成功并返回归档文件名',
  term.code === 0 && term.data.status === 'TERMINATED' &&
  /^合同管理_.+_\d{8}_\d{2,}\.xlsx$/.test(term.data.archived || ''),
  term.data?.archived)

const v4b = (await api('GET', `/contract/contracts/${id4}`)).data
ok('终止后状态/原因/日期已落库',
  v4b.status === 'TERMINATED' && v4b.terminateDate === d() &&
  v4b.terminateReason.includes('协商解除'),
  `${v4b.statusLabel} / ${v4b.terminateDate}`)
const itemAfterTerm = (await api('GET', `/maintenance/items/${itemY}`)).data
ok('终止后关联项目的合同反写被清空', !itemAfterTerm.contractNo, itemAfterTerm.contractNo ?? 'null')
const termFileFd = new FormData()
termFileFd.append('file', new Blob([PNG], { type: 'image/png' }), 'term-scan.png')
const upTermFile = await api('POST', `/contract/contracts/${id4}/file`, termFileFd)
ok('已终止合同不能上传扫描件（1009）', upTermFile.code === 1009, `${upTermFile.code} ${upTermFile.message}`)
const delTermFile = await api('DELETE', `/contract/contracts/${id4}/file`)
ok('已终止合同不能删除扫描件（1009）', delTermFile.code === 1009, `${delTermFile.code} ${delTermFile.message}`)

const termTwice = await api('POST', `/contract/contracts/${id4}/terminate`, { reason: '再终止一次' })
ok('重复终止被拒（1009）', termTwice.code === 1009, termTwice.message)
const editTerm = await api('PUT', `/contract/contracts/${id4}`, {
  name: `${TAG} 已终止再编辑`, type: 'SERVICE'
})
ok('已终止合同不允许编辑', editTerm.code === 1009, editTerm.message)
const relTerm = await api('PUT', `/contract/contracts/${id4}/items`, { itemIds: [itemY] })
ok('已终止合同不允许再关联项目', relTerm.code === 1009, relTerm.message)
await api('POST', '/contract/contracts/refresh-status')
ok('刷新不会把已终止合同改回生效中',
  (await api('GET', `/contract/contracts/${id4}`)).data.status === 'TERMINATED')
const expApiTerm = await api('GET', '/contract/contracts/expiring?days=365')
ok('已终止合同不出现在即将到期清单',
  !expApiTerm.data.some((r) => r.id === id4), `${expApiTerm.data.length} 条`)

// ---------- 扫描件 ----------
const fd = new FormData()
fd.append('file', new Blob([PNG], { type: 'image/png' }), '电梯维保合同扫描件.png')
const up = await api('POST', `/contract/contracts/${id1}/file`, fd)
ok('上传扫描件', up.code === 0 && up.data.hasFile === true && up.data.fileName.endsWith('.png'),
  up.data?.fileName)

const dl = await raw('GET', `/contract/contracts/${id1}/file`)
ok('下载扫描件字节一致且带原文件名',
  dl.status === 200 && dl.buf.equals(PNG) &&
  decodeURIComponent(dl.headers.get('content-disposition') || '').includes('电梯维保合同扫描件'),
  `${dl.buf.length}B / ${dl.headers.get('content-type')}`)
const pv = await raw('GET', `/contract/contracts/${id1}/file/preview`)
ok('图片预览内联返回 image/png',
  pv.status === 200 && (pv.headers.get('content-type') || '').includes('image/png') && pv.buf.equals(PNG),
  pv.headers.get('content-type'))

// 同内容重新上传（S1）：store 返回同一 MD5 路径，修复前会紧接着把刚返回的文件物理删掉
const fdSame = new FormData()
fdSame.append('file', new Blob([PNG], { type: 'image/png' }), '同内容替换.png')
const upSame = await api('POST', `/contract/contracts/${id1}/file`, fdSame)
const dlSame = await raw('GET', `/contract/contracts/${id1}/file`)
ok('同内容重新上传扫描件后仍可下载（不物理删共享文件）',
  upSame.code === 0 && dlSame.status === 200 && dlSame.buf.equals(PNG),
  `up=${upSame.code} dl=${dlSame.status} ${dlSame.buf?.length}B`)

// 两份合同共享同一扫描件：删 id2 的扫描件后，id1 仍可下载（修复前会误删同 MD5 物理文件）
const fd2 = new FormData()
fd2.append('file', new Blob([PNG], { type: 'image/png' }), '另一份合同同一扫描件.png')
const up2 = await api('POST', `/contract/contracts/${id2}/file`, fd2)
ok('第二份合同上传同内容扫描件', up2.code === 0, up2.message)
const delShared = await api('DELETE', `/contract/contracts/${id2}/file`)
ok('删除第二份合同的扫描件', delShared.code === 0, delShared.message)
const dlShared = await raw('GET', `/contract/contracts/${id1}/file`)
ok('共享扫描件删一份后另一份仍可下载',
  dlShared.status === 200 && dlShared.buf.equals(PNG),
  `dl=${dlShared.status} ${dlShared.buf?.length}B`)

const delFile = await api('DELETE', `/contract/contracts/${id1}/file`)
ok('删除扫描件', delFile.code === 0 &&
  (await api('GET', `/contract/contracts/${id1}`)).data.hasFile === false)
const noFile = await api('GET', `/contract/contracts/${id1}/file`)
ok('无附件时下载返回 1008', noFile.code === 1008, noFile.message)
const fdX = new FormData()
fdX.append('file', new Blob([PNG], { type: 'image/png' }), 'x.png')
const upX = await api('POST', '/contract/contracts/99999999/file', fdX)
ok('给不存在的合同上传附件返回 1008', upX.code === 1008, upX.message)

// ---------- 导出与归档 ----------
const exp = await raw('GET', `/contract/contracts/export?keyword=${encodeURIComponent(TAG)}`)
ok('导出台账返回 xlsx（zip 头 PK）',
  exp.status === 200 && exp.buf.length > 2000 && exp.buf[0] === 0x50 && exp.buf[1] === 0x4b,
  `${exp.buf.length}B / ${exp.headers.get('content-type')}`)

ok('S6 合同导出未超上限不带截断头', !exp.headers.get('x-export-truncated'),
  String(exp.headers.get('x-export-truncated')))

const arcs = await archivesOf()
const arcNames = arcs.map((a) => a.fileName)
const arcTriggers = new Set(arcs.map((a) => a.triggerType))
ok('生效/变更/终止三动作各生成归档',
  ['create', 'update', 'terminate'].every((t) => arcTriggers.has(t)),
  [...arcTriggers].join(','))
ok('归档文件名符合 合同管理_编号_名称_日期_序号.xlsx',
  arcNames.some((n) => /^合同管理_HT-.+_\d{8}_\d{2,}\.xlsx$/.test(n)), arcNames[0])
ok('关联变更与导出也各留一次归档',
  arcTriggers.has('relate') && arcTriggers.has('export'),
  [...arcTriggers].join(','))
const oneArc = arcs.find((a) => a.triggerType === 'create')
if (oneArc) {
  const arcDl = await raw('GET', `/system/archives/${oneArc.id}/download`)
  ok('归档文件可下载且为 xlsx', arcDl.status === 200 && arcDl.buf[0] === 0x50, `${arcDl.buf.length}B`)
}

// S7-03 归档 objectId / versionNo：按合同 id 精确归属、版本从 1 连续递增、失败请求不落归档
const arcOf = async (oid) => {
  const r = await api('GET', `/system/archives?module=contract&objectType=ctr_contract&objectId=${oid}&page=1&size=100`)
  return (r.data?.list || []).slice().sort((a, b) => num(a.id) - num(b.id))
}
const arc1 = await arcOf(id1)
ok('S7 归档 objectId=合同 id（id1）且 versionNo 从 1 连续递增 1~5',
  arc1.length === 5 && arc1.every((a) => String(a.objectId) === String(id1))
  && arc1.map((a) => num(a.versionNo)).join(',') === '1,2,3,4,5',
  `count=${arc1.length} versions=${arc1.map((a) => a.versionNo).join(',')}`)
ok('S7 id1 归档触发序列 create→relate×4 且文件名含合同号（失败/附件操作不额外归档）',
  arc1.map((a) => a.triggerType).join(',') === 'create,relate,relate,relate,relate'
  && arc1.every((a) => (a.fileName || '').startsWith('合同管理_') && String(a.fileName).includes(v1.contractNo)),
  arc1.map((a) => a.triggerType).join(','))
const arc4 = await arcOf(id4)
ok('S7 id4 归档 create→terminate 版本 1,2（终止归档递增）',
  arc4.length === 2 && arc4.every((a) => String(a.objectId) === String(id4))
  && arc4.map((a) => `${a.triggerType}:${a.versionNo}`).join(',') === 'create:1,terminate:2',
  arc4.map((a) => `${a.triggerType}:${a.versionNo}`).join(','))
const arc7 = await arcOf(id7)
ok('S7 id7 归档 create→update→relate→update 版本 1~4（互斥冲突请求不落归档）',
  arc7.length === 4 && arc7.every((a) => String(a.objectId) === String(id7))
  && arc7.map((a) => `${a.triggerType}:${a.versionNo}`).join(',') === 'create:1,update:2,relate:3,update:4',
  arc7.map((a) => `${a.triggerType}:${a.versionNo}`).join(','))
const arcExp = arcs.filter((a) => a.triggerType === 'export' && num(a.objectId) === 0)
ok('S7 导出归档 objectId=0 且带 versionNo（不与单合同归档混号）',
  arcExp.length >= 1 && arcExp.every((a) => num(a.objectId) === 0 && num(a.versionNo) >= 1)
  && arcExp.every((a) => a.module === 'contract' && a.objectType === 'ctr_contract'),
  arcExp.map((a) => `v${a.versionNo}`).join(','))

// ---------- 概览一致性 ----------
const dash = await api('GET', '/contract/dashboard')
const testRows = (await api('GET', `/contract/contracts?page=1&size=100&keyword=${encodeURIComponent(TAG)}`)).data.list
ok('概览三类计数之和 = 总数',
  num(dash.data.active) + num(dash.data.expired) + num(dash.data.terminated) === num(dash.data.total),
  `${num(dash.data.active)}+${num(dash.data.expired)}+${num(dash.data.terminated)}=${num(dash.data.total)}`)
ok('概览总数不少于测试合同数', num(dash.data.total) >= testRows.length, `total=${dash.data.total} 测试=${testRows.length}`)
const expAll = await api('GET', '/contract/contracts/expiring?days=90')
ok('概览「即将到期」口径与列表 expiring 接口一致',
  num(dash.data.expiring) === expAll.data.length,
  `dash=${num(dash.data.expiring)} api=${expAll.data.length}`)
ok('概览档位单调（90 ≥ 30 ≥ 7）',
  num(dash.data.buckets[0].count) >= num(dash.data.buckets[1].count) &&
  num(dash.data.buckets[1].count) >= num(dash.data.buckets[2].count),
  dash.data.buckets.map((b) => `${b.days}:${b.count}`).join(' '))
ok('概览金额合计 ≥ 生效中金额，且生效中金额 > 0',
  num(dash.data.amountTotal) >= num(dash.data.activeAmount) && num(dash.data.activeAmount) > 0,
  `${num(dash.data.activeAmount)}/${num(dash.data.amountTotal)}`)
ok('概览类型分布覆盖三类',
  ['SERVICE', 'ENGINEERING', 'PURCHASE'].every((t) => dash.data.byType.some((x) => x.type === t)),
  dash.data.byType.map((x) => `${x.typeLabel}${x.count}`).join('/'))
ok('概览即将到期清单按到期日升序且最多 20 条',
  dash.data.expiringList.length <= 20 &&
  dash.data.expiringList.every((r, i) => i === 0 || dash.data.expiringList[i - 1].effectiveEnd <= r.effectiveEnd),
  `${dash.data.expiringList.length} 条`)

// ---------- 审计 ----------
const audit = await api('GET', '/system/audit-logs?page=1&size=200')
const acts = new Set((audit.data?.list || []).filter((a) => a.module === 'contract').map((a) => a.action))
const need = ['create', 'update', 'delete_file', 'terminate', 'relate_items', 'upload', 'export', 'refresh_status']
ok('审计覆盖合同全部写动作',
  need.every((a) => acts.has(a)),
  need.filter((a) => !acts.has(a)).join(',') || '全部命中')

// ---------- 管理密码门禁 ----------
await api('POST', '/system/manage-auth/logout')
// 12-05 三档权限把「新增/编辑」下沉为普通 write：退出管理态后新增不再要管理密码，
// 管理密码门禁保留在删除 / 终止 / 删附件这类破坏性动作上（用非法入参探一下，不造数据）。
const noMp = await api('POST', '/contract/contracts', { name: '   ' })
ok('退出管理态后新增不再要管理密码（返回参数校验 1001 而非 1002）', noMp.code === 1001, `code=${noMp.code}`)
const noMpDel = await api('DELETE', `/contract/contracts/${id7}`)
ok('删除同样受管理密码保护（1002）', noMpDel.code === 1002, noMpDel.message)
const noMpTerm = await api('POST', `/contract/contracts/${id7}/terminate`, { reason: 'x' })
ok('终止同样受管理密码保护（1002）', noMpTerm.code === 1002, noMpTerm.message)
const reVerify = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('重新验证管理密码', reVerify.code === 0)

// ---------- S5-03 合同互斥跨范围 + 并发关联 + itemId 存在性 ----------
const s5Digits = `${Date.now() % 1000000}`
const s5RoleId = num((await api('POST', '/system/roles', {
  code: `SMKCT${s5Digits}`, name: `合同冒烟临时角色-${stamp}`, remark: TAG
})).data)
createdRoles.push(s5RoleId)
const s5Perm = await api('PUT', `/system/roles/${s5RoleId}/perms`, {
  perms: ['contract.contracts:view', 'contract.contracts:write'], dataScope: 'SELF'
})
ok('S5 临时 SELF 角色创建并授权成功（仅合同查看/写入）', s5RoleId > 0 && s5Perm.code === 0,
  `role=${s5RoleId} ${s5Perm.code} ${s5Perm.message || ''}`)
async function mkTempUser(suffix) {
  const username = `smkct_${s5Digits}_${suffix}`
  const realName = `合同冒烟临时用户${suffix}-${stamp}`
  const r = await api('POST', '/system/users', {
    username, realName, post: '验收', password: 'Test@123', status: 1, roleIds: [s5RoleId]
  })
  if (r.code !== 0) throw new Error('创建临时用户失败：' + r.message)
  const id = num(r.data)
  createdUsers.push({ id, username, realName, post: '验收' })
  return { id, token: await loginAs(username, 'Test@123') }
}
const u1 = await mkTempUser('a')
const u2 = await mkTempUser('b')

const itemS5 = await mkItem('S5')
extraItems.push(itemS5)
const cName1 = `${TAG} S5-跨范围合同1-${stamp}`
const cName2 = `${TAG} S5-跨范围合同2-${stamp}`
const u1Create = await apiAs('POST', '/contract/contracts', {
  name: cName1, partyB: '跨范围测试供应商', type: 'SERVICE',
  effectiveStart: d(-10), effectiveEnd: d(10), amount: 1000, payMethod: 'YEAR',
  itemIds: [itemS5]
}, u1.token)
const cidS5 = u1Create.code === 0 ? num(u1Create.data) : 0
if (cidS5) createdIds.push(cidS5)
const u1Detail = cidS5 ? await apiAs('GET', `/contract/contracts/${cidS5}`, undefined, u1.token) : {}
const u1No = u1Detail?.data?.contractNo || ''
ok('S5 SELF 用户1 创建并关联项目成功', u1Create.code === 0 && !!u1No,
  `code=${u1Create.code} ${u1Create.message || ''} no=${u1No}`)

const u2Create = await apiAs('POST', '/contract/contracts', {
  name: cName2, partyB: '跨范围测试供应商', type: 'SERVICE',
  effectiveStart: d(-5), effectiveEnd: d(15), amount: 1200, payMethod: 'YEAR',
  itemIds: [itemS5]
}, u2.token)
ok('S5 SELF 用户2 同期关联同项目被 1009 且提示不含对方合同编号',
  u2Create.code === 1009 && !!u1No && !String(u2Create.message || '').includes(u1No)
  && /重叠/.test(u2Create.message || ''),
  `code=${u2Create.code} msg=${u2Create.message || ''}`)
const u2Left = await api('GET', `/contract/contracts?page=1&size=20&keyword=${encodeURIComponent(cName2)}`)
ok('S5 被拒后用户2 的合同未落库', num(u2Left.data?.total) === 0, `total=${u2Left.data?.total}`)

// 并发两个关联请求：只允许一个成功（另一个 1009），且项目只挂一份合同
const itemS5b = await mkItem('S5B')
extraItems.push(itemS5b)
const mkPlain = async (suffix) => {
  const r = await api('POST', '/contract/contracts', {
    name: `${TAG} S5-并发关联${suffix}-${stamp}`, partyB: '并发测试供应商', type: 'SERVICE',
    effectiveStart: d(-5), effectiveEnd: d(5), amount: 2000, payMethod: 'YEAR'
  })
  if (r.code !== 0) throw new Error('S5 并发前置建合同失败：' + r.message)
  const id = num(r.data)
  createdIds.push(id)
  return id
}
const cRelA = await mkPlain('A')
const cRelB = await mkPlain('B')
const [relA, relB] = await Promise.all([
  api('PUT', `/contract/contracts/${cRelA}/items`, { itemIds: [itemS5b] }),
  api('PUT', `/contract/contracts/${cRelB}/items`, { itemIds: [itemS5b] })
])
const relCodes = [relA.code, relB.code].sort((x, y) => x - y)
const relWin = relA.code === 0 ? cRelA : cRelB
const relLose = relA.code === 0 ? cRelB : cRelA
const relWinDetail = relWin ? (await api('GET', `/contract/contracts/${relWin}`)).data || {} : {}
const relItem = (await api('GET', `/maintenance/items/${itemS5b}`)).data || {}
const relLoseItems = (await api('GET', `/contract/contracts/${relLose}/items`)).data || []
ok('S5 并发两个关联请求仅一个成功一个 1009，项目只挂胜出合同',
  relCodes[0] === 0 && relCodes[1] === 1009 && relItem.contractNo === relWinDetail.contractNo
  && relLoseItems.length === 0,
  `codes=${relA.code}/${relB.code} itemNo=${relItem.contractNo || 'null'} loseItems=${relLoseItems.length}`)

// 不存在的 itemId：1001 且不产生关联行
const cGap = await mkPlain('Gap')
const relBad = await api('PUT', `/contract/contracts/${cGap}/items`, { itemIds: [99999999] })
const cGapItems = (await api('GET', `/contract/contracts/${cGap}/items`)).data || []
ok('S5 关联不存在的 itemId 返回 1001 且无关联行',
  relBad.code === 1001 && cGapItems.length === 0,
  `code=${relBad.code} items=${cGapItems.length} msg=${relBad.message || ''}`)

// ---------- S6-06 到期清单边界 / 概览聚合 / 已终止扫描件只读 / 只读角色 ----------
const s6ExpBadBig = await api('GET', '/contract/contracts/expiring?days=2147483647')
ok('S6 expiring 天数超大（2147483647）返回 1001 非 500',
  s6ExpBadBig.code === 1001, `${s6ExpBadBig.code} ${s6ExpBadBig.message || ''}`)
const s6ExpBadNeg = await api('GET', '/contract/contracts/expiring?days=-1')
ok('S6 expiring 负数返回 1001', s6ExpBadNeg.code === 1001, `${s6ExpBadNeg.code} ${s6ExpBadNeg.message || ''}`)
const s6ExpBadMax = await api('GET', '/contract/contracts/expiring?days=3651')
ok('S6 expiring 超过 3650 返回 1001', s6ExpBadMax.code === 1001, `${s6ExpBadMax.code} ${s6ExpBadMax.message || ''}`)
const s6ExpZero = await api('GET', '/contract/contracts/expiring?days=0')
ok('S6 expiring days=0 合法（仅今天到期）', s6ExpZero.code === 0, `${s6ExpZero.code} ${s6ExpZero.message || ''}`)
const s6ExpMax = await api('GET', '/contract/contracts/expiring?days=3650')
ok('S6 expiring days=3650 合法且条数不超过上限 200',
  s6ExpMax.code === 0 && (s6ExpMax.data || []).length <= 200,
  `${s6ExpMax.code} ${(s6ExpMax.data || []).length} 条`)

const s6Dash2 = (await api('GET', '/contract/dashboard')).data || {}
const s6TypeStats = s6Dash2.byType || []
ok('S6 概览 byType 固定三类顺序 SERVICE,ENGINEERING,PURCHASE',
  s6TypeStats.map((x) => x.type).join(',') === 'SERVICE,ENGINEERING,PURCHASE',
  s6TypeStats.map((x) => `${x.type}:${x.count}`).join(','))
ok('S6 概览 byType 计数之和 = total',
  s6TypeStats.reduce((s2, x) => s2 + num(x.count), 0) === num(s6Dash2.total),
  `${s6TypeStats.reduce((s2, x) => s2 + num(x.count), 0)} vs ${s6Dash2.total}`)
ok('S6 概览 byType 金额之和 = amountTotal',
  Math.abs(s6TypeStats.reduce((s2, x) => s2 + num(x.amount), 0) - num(s6Dash2.amountTotal)) < 0.01,
  `${s6TypeStats.reduce((s2, x) => s2 + num(x.amount), 0)} vs ${s6Dash2.amountTotal}`)
const s6Exp90Again = await api('GET', '/contract/contracts/expiring?days=90')
ok('S6 概览档位固定 90/30/7，90 档 = expiring 接口条数',
  (s6Dash2.buckets || []).map((b) => b.days).join(',') === '90,30,7'
  && num(s6Dash2.buckets[0].count) === num(s6Dash2.expiring)
  && num(s6Dash2.buckets[0].count) === (s6Exp90Again.data || []).length,
  (s6Dash2.buckets || []).map((b) => `${b.days}:${b.count}`).join(',')
  + ` expiring=${s6Dash2.expiring} api=${(s6Exp90Again.data || []).length}`)

// 只读角色（仅 contract.contracts:view + ALL）：能看合同、预览/下载扫描件，不能改关联/上传
const s6RoRoleId = num((await api('POST', '/system/roles', {
  code: `SMKRO${s5Digits}`, name: `合同只读角色-${stamp}`, remark: TAG
})).data)
createdRoles.push(s6RoRoleId)
const s6RoPerm = await api('PUT', `/system/roles/${s6RoRoleId}/perms`, {
  perms: ['contract.contracts:view'], dataScope: 'ALL'
})
const s6RoUsername = `smkro_${s5Digits}`
const s6RoRealName = `合同只读用户-${stamp}`
const s6RoCreate = await api('POST', '/system/users', {
  username: s6RoUsername, realName: s6RoRealName, post: '验收', password: 'Test@123', status: 1, roleIds: [s6RoRoleId]
})
if (s6RoCreate.code === 0) {
  const s6RoId = num(s6RoCreate.data)
  createdUsers.push({ id: s6RoId, username: s6RoUsername, realName: s6RoRealName, post: '验收' })
}
const s6RoToken = await loginAs(s6RoUsername, 'Test@123')
ok('S6 只读角色创建并登录成功', s6RoRoleId > 0 && s6RoPerm.code === 0 && !!s6RoToken,
  `role=${s6RoRoleId} perm=${s6RoPerm.code} ${s6RoPerm.message || ''}`)

// 只读用例专用合同（管理员建 + 上传扫描件，前面的合同扫描件已随用例删掉）
const s6RoCr = await api('POST', '/contract/contracts', {
  name: `${TAG} S6-只读扫描件合同-${stamp}`, partyB: '只读测试供应商', type: 'SERVICE',
  effectiveStart: d(-1), effectiveEnd: d(30), amount: 500, payMethod: 'ONCE'
})
const s6RoCid = num(s6RoCr.data)
if (s6RoCr.code === 0) createdIds.push(s6RoCid)
const s6RoFd = new FormData()
s6RoFd.append('file', new Blob([PNG], { type: 'image/png' }), '只读预览扫描件.png')
const s6RoUpAdmin = s6RoCid
  ? await api('POST', `/contract/contracts/${s6RoCid}/file`, s6RoFd)
  : { code: -1, message: '建合同失败' }
ok('S6 只读用例前置：管理员建合同并上传扫描件',
  s6RoCr.code === 0 && s6RoUpAdmin.code === 0,
  `${s6RoCr.code}/${s6RoUpAdmin.code} ${s6RoCr.message || s6RoUpAdmin.message || ''}`)

const s6RoList = await apiAs('GET', `/contract/contracts?page=1&size=100&keyword=${encodeURIComponent(TAG)}`,
  undefined, s6RoToken)
const s6RoRow = (s6RoList?.data?.list || []).find((r) => num(r.id) === s6RoCid)
ok('S6 只读用户可查看合同列表并看到已上传扫描件的合同',
  s6RoList.code === 0 && !!s6RoRow && s6RoRow.hasFile === true,
  `code=${s6RoList?.code} found=${!!s6RoRow} hasFile=${s6RoRow?.hasFile}`)
const s6RoPrev = await raw('GET', `/contract/contracts/${s6RoCid}/file/preview`, undefined, true, s6RoToken)
ok('S6 只读用户可预览扫描件（200 image/png）',
  s6RoPrev.status === 200 && (s6RoPrev.headers.get('content-type') || '').includes('image/png')
  && s6RoPrev.buf.equals(PNG),
  `status=${s6RoPrev.status} ${s6RoPrev.headers.get('content-type')} ${s6RoPrev.buf.length}B`)
const s6RoDl = await raw('GET', `/contract/contracts/${s6RoCid}/file`, undefined, true, s6RoToken)
ok('S6 只读用户可下载扫描件（200 字节一致）',
  s6RoDl.status === 200 && s6RoDl.buf.equals(PNG), `status=${s6RoDl.status} ${s6RoDl.buf.length}B`)
const s6RoSaveRel = await apiAs('PUT', `/contract/contracts/${s6RoCid}/items`, { itemIds: [] }, s6RoToken)
ok('S6 只读用户保存关联被拒 1006', s6RoSaveRel.code === 1006, `${s6RoSaveRel.code} ${s6RoSaveRel.message || ''}`)
const s6FdRo = new FormData()
s6FdRo.append('file', new Blob([PNG], { type: 'image/png' }), 'ro.png')
const s6RoUp = await apiAs('POST', `/contract/contracts/${s6RoCid}/file`, s6FdRo, s6RoToken)
ok('S6 只读用户上传扫描件被拒 1006', s6RoUp.code === 1006, `${s6RoUp.code} ${s6RoUp.message || ''}`)

// ---------- S7-03 扫描件预览分支（非直出类型 415 / Office 转 PDF 或 204） ----------
const s7PvCr = await api('POST', '/contract/contracts', {
  name: `${TAG} S7-预览分支合同-${stamp}`, partyB: '预览测试供应商', type: 'SERVICE',
  effectiveStart: d(-1), effectiveEnd: d(30), amount: 300, payMethod: 'ONCE'
})
const s7PvCid = num(s7PvCr.data)
if (s7PvCr.code === 0) createdIds.push(s7PvCid)
const TIFF = Buffer.from([0x49, 0x49, 0x2A, 0x00, 0x08, 0, 0, 0, 0, 0, 0, 0])
const s7TifFd = new FormData()
s7TifFd.append('file', new Blob([TIFF]), '扫描件.tif')
const s7UpTif = await api('POST', `/contract/contracts/${s7PvCid}/file`, s7TifFd)
ok('S7 允许上传 tif 扫描件（扫描件白名单内）', s7PvCr.code === 0 && s7UpTif.code === 0,
  `${s7PvCr.code}/${s7UpTif.code} ${s7UpTif.message || ''}`)
const s7TifPrev = await raw('GET', `/contract/contracts/${s7PvCid}/file/preview`)
ok('S7 非图片/PDF/Office 扩展名（tif）预览返回 415（前端提示人工查看）',
  s7TifPrev.status === 415, `status=${s7TifPrev.status}`)
const s7DocxFd = new FormData()
s7DocxFd.append('file', new Blob([Buffer.from([0x50, 0x4B, 0x03, 0x04])]), '合同正文.docx')
const s7UpDocx = await api('POST', `/contract/contracts/${s7PvCid}/file`, s7DocxFd)
const s7OfficePrev = await raw('GET', `/contract/contracts/${s7PvCid}/file/preview`)
ok('S7 Office 扫描件预览转 PDF（200 application/pdf）或转换不可用返回 204',
  s7UpDocx.code === 0 && (s7OfficePrev.status === 204
    || (s7OfficePrev.status === 200 && (s7OfficePrev.headers.get('content-type') || '').includes('application/pdf'))),
  `up=${s7UpDocx.code} status=${s7OfficePrev.status} ct=${s7OfficePrev.headers.get('content-type')}`)

// ---------- 删除（软删） ----------
const del = await api('DELETE', `/contract/contracts/${id1}`)
ok('删除合同', del.code === 0)
const gone = await api('GET', `/contract/contracts/${id1}`)
ok('删除后查询返回 1008', gone.code === 1008, gone.message)
const afterDelList = (await api('GET', `/contract/contracts?page=1&size=200&keyword=${encodeURIComponent(TAG)}`)).data?.list || []
ok('删除后不出现在列表',
  !afterDelList.some((r) => num(r.id) === num(id1)),
  `total=${afterDelList.length}`)
const itemAfterDel = (await api('GET', `/maintenance/items/${itemX}`)).data
ok('删除合同后维保项目合同反写被清空', !itemAfterDel.contractNo, itemAfterDel.contractNo ?? 'null')

// ---------- 未登录 ----------
const anon = await raw('GET', '/contract/contracts', undefined, false)
const anonBody = JSON.parse(anon.buf.toString() || '{}')
ok('未登录返回业务码 1005', anonBody.code === 1005, `code=${anonBody.code}`)

// ---------- 其它模块未被影响 ----------
const mnt = await api('GET', '/maintenance/dashboard')
ok('维保概览仍正常（反向维护未破坏原字段）',
  mnt.code === 0 && typeof mnt.data.total !== 'undefined',
  `total=${mnt.data.total} itemExpiring=${mnt.data.itemExpiring}`)
const sch = await api('GET', '/schedule/meta')
ok('排班模块字典仍正常', sch.code === 0)

} catch (err) {
  // 断言里出现空值等意外时也要走到清理，否则测试数据会留在库里
  results.push({ name: '脚本执行未中断', pass: false, extra: err?.message || String(err) })
  console.log('FAIL  脚本执行未中断  → ' + (err?.message || err))
  process.exitCode = 1
} finally {
  // ---------- 清理（无论成败都执行） ----------
  let cleaned = 0
  for (const id of createdIds) {
    if (!id) continue
    const cur = await api('GET', `/contract/contracts/${id}`)
    if (cur.code === 0 && String(cur.data.name || '').startsWith(TAG)) {
      const r = await api('DELETE', `/contract/contracts/${id}`)
      if (r.code === 0) cleaned++
    }
  }
  const left = await api('GET', `/contract/contracts?page=1&size=100&keyword=${encodeURIComponent(TAG)}`)
  ok('清理测试数据（按 id + 名称前缀双校验后删除）',
    num(left.data.total) === 0, `删除 ${cleaned} 份，残留 ${num(left.data.total)}`)

  const backs = []
  for (const id of [itemX, itemY, itemZ]) {
    if (!id) continue
    const it = await api('GET', `/maintenance/items/${id}`)
    if (it.code === 0) backs.push(it.data.contractNo ?? 'null')
  }
  ok('清理后维保项目合同反写全部复原为 null',
    backs.every((v) => v === 'null'), `X/Y/Z = ${backs.join(' / ')}`)

  const allItems = [...extraItems, itemX, itemY, itemZ]
  for (const id of allItems) {
    if (id) await api('DELETE', `/maintenance/items/${id}`)
  }
  // 临时用户停用解绑 + 临时角色删除（系统无删用户接口）
  for (const u of createdUsers) {
    await api('PUT', `/system/users/${u.id}`, {
      username: u.username, realName: u.realName, post: u.post || '', status: 0, roleIds: []
    }).catch(() => {})
  }
  for (const rid of createdRoles) {
    await api('DELETE', `/system/roles/${rid}`).catch(() => {})
  }
  const freed = await api('GET', `/maintenance/items?page=1&size=50&keyword=${encodeURIComponent(TAG)}`)
  ok('临时维保项目已删除（不留在维保项目库）',
    num(freed.data?.total) === 0, `残留 ${num(freed.data?.total)}`)
}

const failed = results.filter((r) => !r.pass)
console.log(`\n================ ${results.length - failed.length}/${results.length} 通过 ================`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(' - ' + f.name + '  ' + f.extra))
  process.exitCode = 1
}
