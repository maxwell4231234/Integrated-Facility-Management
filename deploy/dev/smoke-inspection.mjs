// 点检模块接口回归脚本
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-inspection.mjs
// 可用环境变量覆盖：
//   PM_API          默认 http://127.0.0.1:18183/api
//   PM_USER / PM_PWD          默认 admin / Admin@123
//   PM_MANAGE_PWD             默认 Manage@123
//   PM_INSPECTOR / PM_INSPECTOR_PWD  默认 inspector / Inspector@123
//
// 覆盖范围按阶段递增：
//   S2：项目库 → 模板 → 发布 v1 → 已发布只读（13001）→ 另存 v2 → 次日生效
//   S3~S7 的断言在对应阶段补进来（见 docs/点检模块-任务清单.md 附表）
//
// 自建自清：项目/模板/分组统一带 [SMK]-<stamp> 后缀。模板发布过不能删（业务规则），
// 所以脚本只保证数据带标记、不重复冲突，清理留给测试库整体重置。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const INSPECTOR = process.env.PM_INSPECTOR || 'inspector'
const INSPECTOR_PWD = process.env.PM_INSPECTOR_PWD || 'Inspector@123'

let TOKEN = ''
const results = []
const created = { groups: [], items: [], tpls: [] }

const ok = (name, cond, extra = '') => {
  results.push({ name, pass: !!cond })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

const pad = (n) => String(n).padStart(2, '0')
const now = new Date()
const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
const NAME = (x) => `[SMK]${x}-${stamp}`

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

/** 只取 data；失败时返回 null 并把 code 记在 lastError 里 */
let lastError = null
async function api(method, path, body, opts) {
  const r = await request(method, path, body, opts)
  if (r.code === 0) { lastError = null; return r.data }
  lastError = { code: r.code, message: r.message }
  return null
}

const tomorrow0 = () => {
  const d = new Date()
  d.setDate(d.getDate() + 1)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} 00:00`
}

async function login(u, p) {
  const r = await request('POST', '/system/auth/login', { username: u, password: p }, { auth: false })
  if (r.code !== 0) throw new Error(`登录失败 ${u}: ${r.message}`)
  return r.data.token
}

async function main() {
  console.log(`== 点检模块回归 · ${BASE} ==`)
  TOKEN = await login(USER, PWD)

  // ---------------- S2-02 项目库 ----------------
  const num = await api('POST', '/inspection/items', {
    name: NAME('温度'), itemType: 'NUMBER', judgeType: 'RANGE',
    unit: '℃', numPrecision: 1, minVal: -10, maxVal: 60, required: 1, photoRequired: 0
  })
  ok('S2 新建数值项目（自动编码 + 区间判定）', !!num, lastError && `code=${lastError.code}`)
  if (num) created.items.push(num)

  const numRow = num ? await api('GET', `/inspection/items/${num}`) : null
  ok('S2 项目编码自动生成 IP-xxxx', numRow && /^IP-\d{4}$/.test(numRow.code), numRow && numRow.code)

  const bad = await request('POST', '/inspection/items', {
    name: NAME('坏阈值'), itemType: 'NUMBER', judgeType: 'RANGE', minVal: 90, maxVal: 10
  })
  ok('S2 下限大于上限被拒（13014）', bad.code === 13014, `code=${bad.code}`)

  const opt = await api('POST', '/inspection/items', {
    name: NAME('指示灯'), itemType: 'SINGLE', judgeType: 'OPTION',
    options: [{ v: '正常', ok: true }, { v: '异常', ok: false }]
  })
  ok('S2 新建单选项项目', !!opt, lastError && `code=${lastError.code}`)
  if (opt) created.items.push(opt)

  // ---------------- S2-01 分组 ----------------
  const gid = await api('POST', '/inspection/groups', {
    name: NAME('强电班'), memberIds: [4], active: 1
  })
  ok('S2 新建分组（含成员）', !!gid, lastError && `code=${lastError.code}`)
  if (gid) created.groups.push(gid)
  const g = gid ? await api('GET', `/inspection/groups/${gid}`) : null
  ok('S2 分组成员回显', g && Array.isArray(g.memberIds) && g.memberIds.length === 1, g && `members=${g.memberCount}`)

  // ---------------- S2-03 模板与 v1 发布 ----------------
  const tid = await api('POST', '/inspection/templates', { name: NAME('空调日检') })
  ok('S2 新建模板（自动带 v1 草稿）', !!tid, lastError && `code=${lastError.code}`)
  if (tid) created.tpls.push(tid)

  const vers1 = tid ? await api('GET', `/inspection/templates/${tid}/versions`) : []
  ok('S2 模板自带一个草稿版本 v1', vers1 && vers1.length === 1 && vers1[0].verNo === 1 && vers1[0].editable === true,
    vers1 && `versions=${vers1.map((v) => 'v' + v.verNo + ':' + v.status).join(',')}`)
  const ver1 = vers1 && vers1[0] ? vers1[0].id : null

  const saved = ver1 ? await api('PUT', `/inspection/templates/versions/${ver1}/items`, [
    { srcItemId: num, itemName: '出风温度', itemType: 'NUMBER', judgeType: 'RANGE', unit: '℃', numPrecision: 1, minVal: 16, maxVal: 28, required: 1 },
    { srcItemId: opt, itemName: '面板指示灯', itemType: 'SINGLE', judgeType: 'OPTION', options: [{ v: '正常', ok: true }, { v: '异常', ok: false }], required: 1 }
  ]) : null
  ok('S2 保存版本编排（2 项）', saved !== null, lastError && `code=${lastError.code}`)

  const pub1 = ver1 ? await api('POST', `/inspection/templates/versions/${ver1}/publish`, { changeNote: '首次发布' }) : null
  ok('S2 发布 v1（生效时间留空）', pub1 !== null, lastError && `code=${lastError.code}`)

  const vers1b = tid ? await api('GET', `/inspection/templates/${tid}/versions`) : []
  const v1 = vers1b && vers1b.find((v) => v.verNo === 1)
  ok('断言1 发布后 ver_no=1 且 PUBLISHED', v1 && v1.status === 'PUBLISHED' && v1.verNo === 1, v1 && v1.status)
  ok('断言3 生效时间默认次日 00:00', v1 && v1.effectiveFrom && String(v1.effectiveFrom).startsWith(tomorrow0()),
    v1 && v1.effectiveFrom)

  // ---------------- 断言2 已发布只读 ----------------
  const editPublished = await request('PUT', `/inspection/templates/versions/${ver1}/items`, [
    { itemName: '偷改', itemType: 'CHECK', judgeType: 'NORMAL' }
  ])
  ok('断言2 改已发布版本被拒（13001）', editPublished.code === 13001, `code=${editPublished.code}`)

  const tplAfter = await api('GET', `/inspection/templates/${tid}`)
  ok('S2 模板状态跟着变 PUBLISHED 且指向 v1', tplAfter && tplAfter.status === 'PUBLISHED' && Number(tplAfter.currentVerId) === Number(ver1),
    tplAfter && `${tplAfter.status} / ver=${tplAfter.currentVerNo}`)

  // ---------------- 断言3 另存 v2 ----------------
  const ver2 = tid ? await api('POST', `/inspection/templates/${tid}/versions`) : null
  ok('S2 另存新版本 v2', !!ver2, lastError && `code=${lastError.code}`)
  const vers2 = tid ? await api('GET', `/inspection/templates/${tid}/versions`) : []
  const v2 = vers2 && vers2.find((v) => v.verNo === 2)
  ok('S2 v2 是草稿且复制了 2 项快照', v2 && v2.status === 'DRAFT' && v2.itemCount === 2,
    v2 && `${v2.status} / items=${v2.itemCount}`)
  ok('S2 新版本草稿没有生效时间（发布后才定）', v2 && !v2.effectiveFrom, v2 && String(v2.effectiveFrom))

  const pub2 = v2 ? await api('POST', `/inspection/templates/versions/${v2.id}/publish`, { changeNote: '改阈值' }) : null
  const vers3 = tid ? await api('GET', `/inspection/templates/${tid}/versions`) : []
  const v2p = vers3 && vers3.find((v) => v.verNo === 2)
  ok('S2 发布 v2 且生效时间仍是次日 00:00', pub2 !== null && v2p && String(v2p.effectiveFrom).startsWith(tomorrow0()),
    v2p && v2p.effectiveFrom)
  const v1still = vers3 && vers3.find((v) => v.verNo === 1)
  ok('S2 旧版本不强制归档（v1 仍 PUBLISHED，生效到 v2 生效前）', v1still && v1still.status === 'PUBLISHED',
    v1still && v1still.status)

  // ---------------- 权限：点检员不能改标准 ----------------
  const insToken = await login(INSPECTOR, INSPECTOR_PWD)
  const insWrite = await request('POST', '/inspection/items', { name: NAME('越权'), itemType: 'CHECK' }, { token: insToken })
  ok('S2 点检员建项目被拒（1006）', insWrite.code === 1006, `code=${insWrite.code}`)
  const insView = await api('GET', '/inspection/templates', null, { token: insToken })
  ok('S2 点检员能看模板列表', insView !== null, lastError && `code=${lastError.code}`)

  // ---------------- 汇总 ----------------
  const pass = results.filter((r) => r.pass).length
  const fail = results.length - pass
  console.log(`\n== ${pass} PASS / ${fail} FAIL ==`)
  if (fail > 0) process.exitCode = 1
}

main().catch((e) => {
  console.error('脚本异常：', e.message)
  process.exitCode = 1
})
