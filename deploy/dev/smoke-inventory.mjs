// 仓库管理模块接口回归脚本
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-inventory.mjs
// 可用环境变量覆盖：
//   PM_API          默认 http://127.0.0.1:18183/api
//   PM_USER / PM_PWD          默认 admin / Admin@123
//   PM_MANAGE_PWD             默认 Manage@123
//
// 自建自清：库房/物料/单据/盘点单统一带 [SMK]-<stamp> 后缀，结束按 id 删除（软删）。
// 覆盖：物料 CRUD → 库房 → 采购入库过账 → 库存回算 → 库存不足拒绝 → 领用出库 → 红冲 → 盘点全流程。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const created = { materials: [], warehouses: [], orders: [], checks: [] }
const num = (v) => Number(v)

function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

const pad = (n) => String(n).padStart(2, '0')
const now = new Date()
const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
const NAME = (x) => `[SMK]${x}-${stamp}`

async function request(method, path, body, opts = {}) {
  const headers = {}
  if (opts.auth !== false) headers.Authorization = `Bearer ${TOKEN}`
  let payload
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  return r.json().catch(() => ({}))
}

// ---------------------------------------------------------------- 登录

async function login() {
  const r = await request('POST', '/system/auth/login', { username: USER, password: PWD }, { auth: false })
  ok('登录', r.code === 0, `code=${r.code}`)
  TOKEN = r.data?.token || ''
  ok('拿到 token', !!TOKEN)
}

async function verifyManagePwd() {
  const r = await request('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('管理密码验证', r.code === 0, `code=${r.code}`)
}

// ---------------------------------------------------------------- 主流程

async function run() {
  await login()

  // ---- 库房 ----
  const wh = await request('POST', '/inventory/warehouses', { name: NAME('库房'), code: `WH-${stamp}` })
  ok('创建库房', wh.code === 0 && wh.data, `id=${wh.data}`)
  created.warehouses.push(wh.data)
  const whId = wh.data

  // ---- 物料 ----
  const mat = await request('POST', '/inventory/materials', {
    name: NAME('物料'), kind: 'PART', unit: '个', minStock: 5, refPrice: 10
  })
  ok('创建物料', mat.code === 0 && mat.data, `id=${mat.data}`)
  created.materials.push(mat.data)
  const matId = mat.data

  const matGet = await request('GET', `/inventory/materials/${matId}`)
  ok('物料详情', matGet.code === 0 && matGet.data?.name === NAME('物料'))

  // ---- 采购入库（草稿 → 过账）----
  const inOrder = await request('POST', '/inventory/orders', {
    type: 'IN', bizType: 'PURCHASE', warehouseId: whId,
    items: [{ materialId: matId, qty: 100, refPrice: 10 }]
  })
  ok('创建入库单(草稿)', inOrder.code === 0 && inOrder.data, `id=${inOrder.data}`)
  created.orders.push(inOrder.data)
  const inOrderId = inOrder.data

  const confirmIn = await request('POST', `/inventory/orders/${inOrderId}/confirm`)
  ok('入库过账', confirmIn.code === 0, `code=${confirmIn.code}`)

  const stockAfter = await request('GET', `/inventory/stocks?materialId=${matId}`)
  const qty100 = (stockAfter.data?.list || []).reduce((s, r) => s + num(r.qty), 0)
  ok('入库后库存=100', qty100 === 100, `qty=${qty100}`)

  // ---- 库存不足拒绝 ----
  const overOrder = await request('POST', '/inventory/orders', {
    type: 'OUT', bizType: 'PICK', warehouseId: whId,
    items: [{ materialId: matId, qty: 999 }]
  })
  const overId = overOrder.data
  created.orders.push(overId)
  const overConfirm = await request('POST', `/inventory/orders/${overId}/confirm`)
  ok('库存不足被拒绝', overConfirm.code !== 0, `code=${overConfirm.code}`)

  // ---- 领用出库 ----
  const outOrder = await request('POST', '/inventory/orders', {
    type: 'OUT', bizType: 'PICK', warehouseId: whId,
    items: [{ materialId: matId, qty: 30 }]
  })
  created.orders.push(outOrder.data)
  const outOrderId = outOrder.data
  const confirmOut = await request('POST', `/inventory/orders/${outOrderId}/confirm`)
  ok('出库过账', confirmOut.code === 0)

  const stockAfter2 = await request('GET', `/inventory/stocks?materialId=${matId}`)
  const qty70 = (stockAfter2.data?.list || []).reduce((s, r) => s + num(r.qty), 0)
  ok('出库后库存=70', qty70 === 70, `qty=${qty70}`)

  // ---- 流水 ----
  const flows = await request('GET', `/inventory/stocks/flows?materialId=${matId}`)
  const flowCount = num(flows.data?.total)
  ok('有 2 条流水', flowCount === 2, `total=${flowCount}`)

  // ---- 红冲 ----
  await verifyManagePwd()
  const reverse = await request('POST', `/inventory/orders/${outOrderId}/reverse`)
  ok('红冲出库单', reverse.code === 0 && reverse.data, `newId=${reverse.data}`)
  const stockAfter3 = await request('GET', `/inventory/stocks?materialId=${matId}`)
  const qty100again = (stockAfter3.data?.list || []).reduce((s, r) => s + num(r.qty), 0)
  ok('红冲后库存回到100', qty100again === 100, `qty=${qty100again}`)

  // ---- 盘点 ----
  const check = await request('POST', '/inventory/checks', {
    warehouseId: whId, scope: 'ALL'
  })
  ok('创建盘点单', check.code === 0 && check.data, `id=${check.data}`)
  created.checks.push(check.data)
  const checkId = check.data

  const checkGet = await request('GET', `/inventory/checks/${checkId}`)
  const item = (checkGet.data?.items || []).find((i) => i.materialId === matId)
  ok('盘点快照账面=100', item && num(item.bookQty) === 100, `book=${item?.bookQty}`)

  // 实盘 90，盘亏 10
  const upd = await request('PUT', `/inventory/checks/${checkId}/items`, {
    items: [{ materialId: matId, actualQty: 90 }]
  })
  ok('录入实盘', upd.code === 0)

  const submit = await request('POST', `/inventory/checks/${checkId}/submit`)
  ok('提交盘点', submit.code === 0, `code=${submit.code}`)

  const stockAfter4 = await request('GET', `/inventory/stocks?materialId=${matId}`)
  const qty90 = (stockAfter4.data?.list || []).reduce((s, r) => s + num(r.qty), 0)
  ok('盘亏后库存=90', qty90 === 90, `qty=${qty90}`)

  // ---- 概览 ----
  const dash = await request('GET', '/inventory/dashboard')
  ok('概览可访问', dash.code === 0 && dash.data != null)

  // ---- 清理 ----
  await cleanup()
}

async function cleanup() {
  // 盘点单不可删（无删除接口），只删物料/库房/单据
  for (const id of created.materials) await request('DELETE', `/inventory/materials/${id}`)
  for (const id of created.warehouses) await request('DELETE', `/inventory/warehouses/${id}`)
  console.log(`\n已清理物料 ${created.materials.length}、库房 ${created.warehouses.length}`)
}

// ---------------------------------------------------------------- 入口

run().then(() => {
  const pass = results.filter((r) => r.pass).length
  const fail = results.filter((r) => !r.pass).length
  console.log(`\n===== 仓库管理回归：共 ${results.length} 项，PASS ${pass}，FAIL ${fail} =====`)
  process.exit(fail > 0 ? 1 : 0)
}).catch((e) => {
  console.error('脚本异常：', e)
  process.exit(2)
})
