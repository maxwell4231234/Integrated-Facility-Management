// 点检 S4 回归：断言 9（扫码返回设备、模板版本、项目列表）与扫码各分支
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:8086/api node deploy/dev/smoke-inspection-s4.mjs
//
// 为什么单独一个脚本：S4 要验证的是「扫一下之后拿到的到底是什么」，
// 与 S3 的生成/幂等不是一回事。这里自建一套最小数据，全带 [S4SMK] 标记。

const BASE = process.env.PM_API || 'http://127.0.0.1:8086/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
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
const NAME = (x) => `[S4SMK]${x}-${stamp}`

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

/**
 * multipart 上传。不能复用 request()：那边会把 body JSON 化，还得手工设 Content-Type，
 * 而 multipart 的 boundary 必须由 fetch 自己生成。
 */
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
  try { return JSON.parse(text) } catch (e) { return { raw: text } }
}

/**
 * 拿二进制（预览接口用）。
 * 注意：业务异常也走 HTTP 200 + JSON（GlobalExceptionHandler 统一包成 R），
 * 所以「是不是图片」要同时看 content-type，并把 JSON 里的 code 解出来。
 */
async function fetchBinary(path, token) {
  const r = await fetch(BASE + path, { headers: { Authorization: `Bearer ${token || TOKEN}` } })
  const type = r.headers.get('content-type') || ''
  const buf = Buffer.from(await r.arrayBuffer())
  let json = null
  if (type.includes('json')) {
    try { json = JSON.parse(buf.toString('utf8')) } catch (e) { json = null }
  }
  return { status: r.status, type, size: buf.length, buf, json }
}

let lastError = null
async function api(method, path, body, opts) {
  const r = await request(method, path, body, opts)
  if (r.code === 0) { lastError = null; return r.data }
  lastError = { code: r.code, message: r.message }
  return null
}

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
  console.log(`== 点检 S4 回归 · ${BASE} · 业务日 ${today} ==`)
  TOKEN = await login(USER, PWD)

  const manage = await api('POST', '/system/manage-auth/verify', { password: MGMT_PASSWORD })
  ok('进入管理态（建分类/设备、改状态用）', manage !== null,
    lastError && `code=${lastError.code} ${lastError.message}`)

  const loc = await api('POST', '/equipment/locations', { code: `S4LOC-${stamp}`, name: NAME('S4 楼层') })
  const c1 = await api('POST', '/equipment/categories', { code: `S4C1-${stamp}`, name: NAME('空调系统') })
  const c2 = c1 ? await api('POST', '/equipment/categories',
    { code: `S4C2-${stamp}`, name: NAME('冷水机组'), parentId: c1 }) : null
  const c9 = await api('POST', '/equipment/categories', { code: `S4C9-${stamp}`, name: NAME('给排水') })
  ok('建位置 + 分类树 C1→C2 与独立分类 C9', !!loc && !!c1 && !!c2 && !!c9,
    lastError && `code=${lastError.code} ${lastError.message}`)

  const mkAsset = (name, categoryId, extra = {}) => api('POST', '/equipment/assets',
    Object.assign({ name, categoryId, locationId: loc, status: 'IN_USE' }, extra))
  const d1 = await mkAsset(NAME('有任务设备'), c2)     // 计划覆盖 → 今天有任务
  // 放到 C9：P1 挂在 C1 上会覆盖整棵子树，D2 若在 C2 就有任务了，测不到 NO_TASK 分支
  const d2 = await mkAsset(NAME('无任务设备'), c9)     // 计划是每月 28 号 → 今天无任务，但模板可从计划推
  const d3 = await mkAsset(NAME('停用设备'), c2, { status: 'STOPPED' })
  const d4 = await mkAsset(NAME('无计划设备'), c9)     // 没有任何计划 → 模板应为空
  ok('建 4 台设备（有任务 / 无任务 / 停用 / 无计划）',
    [d1, d2, d3, d4].every((x) => x != null),
    lastError && `code=${lastError.code} ${lastError.message}`)

  // ---------------- 模板：3 个项目（NUMBER 阈值 / CHECK / SINGLE 选项） ----------------
  const it1 = await api('POST', '/inspection/items', {
    name: NAME('回风温度'), itemType: 'NUMBER', judgeType: 'RANGE', unit: '℃',
    numPrecision: 1, minVal: 16, maxVal: 28
  })
  const it2 = await api('POST', '/inspection/items', {
    name: NAME('机身清洁'), itemType: 'CHECK', judgeType: 'NORMAL'
  })
  const it3 = await api('POST', '/inspection/items', {
    name: NAME('运行状态'), itemType: 'SINGLE', judgeType: 'OPTION',
    options: [{ v: '正常', ok: true }, { v: '异响', ok: false }]
  })
  ok('建 3 个项目（NUMBER/CHECK/SINGLE）', [it1, it2, it3].every((x) => x != null),
    lastError && `code=${lastError.code} ${lastError.message}`)

  const tplId = await api('POST', '/inspection/templates', { name: NAME('S4 启动模板') })
  const vers = tplId ? await api('GET', `/inspection/templates/${tplId}/versions`) : []
  const verId = vers && vers[0] ? vers[0].id : null
  if (verId && it1 && it2 && it3) {
    await api('PUT', `/inspection/templates/versions/${verId}/items`, [
      { srcItemId: it1, itemName: NAME('回风温度'), itemType: 'NUMBER', judgeType: 'RANGE',
        unit: '℃', numPrecision: 1, minVal: 16, maxVal: 28, required: 1, photoRequired: 0,
        groupName: '机组检查', sortNo: 1 },
      { srcItemId: it2, itemName: NAME('机身清洁'), itemType: 'CHECK', judgeType: 'NORMAL',
        required: 1, photoRequired: 1, groupName: '机组检查', sortNo: 2 },
      { srcItemId: it3, itemName: NAME('运行状态'), itemType: 'SINGLE', judgeType: 'OPTION',
        options: [{ v: '正常', ok: true }, { v: '异响', ok: false }],
        required: 1, photoRequired: 0, groupName: '运行记录', sortNo: 3 }
    ])
  }
  const pub = verId ? await api('POST', `/inspection/templates/versions/${verId}/publish`,
    { changeNote: 'S4 回归', effectiveFrom: yesterday0 }) : null
  ok('模板 v1 以「昨天 00:00」生效发布', pub !== null, lastError && `code=${lastError.code}`)

  // ---------------- 计划：P1 覆盖 D1（每天），P2 覆盖 D2（每月 28 号，今天不出任务） ----------------
  const planBase = {
    tplId, runTimes: '08:00', windowStart: '08:00', windowEnd: '10:00',
    crossDay: 0, advanceDays: 0, delayDays: 0, skipWeekend: 0,
    effectiveFrom: dayOffset(-1), active: 1, assigneeType: 'KEEPER'
  }
  const p1 = await api('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('S4 日检'), targetType: 'CATEGORY', targetId: c1, cycleType: 'DAY'
  }))
  const p2 = await api('POST', '/inspection/plans', Object.assign({}, planBase, {
    name: NAME('S4 月检'), targetType: 'ASSET', targetId: d2, cycleType: 'MONTH', cycleValue: '28'
  }))
  ok('建计划 P1（分类 C1 每天）/ P2（D2 每月 28 号）', !!p1 && !!p2,
    lastError && `code=${lastError.code} ${lastError.message}`)

  const gen = await api('POST', `/inspection/tasks/generate?date=${today}`)
  ok('生成今天的任务', gen !== null, gen && `created=${gen.created} existing=${gen.existing}`)

  // ---------------- 断言 9：扫 D1 拿到设备 + 模板版本 + 项目列表 ----------------
  const qr1 = await api('GET', `/inspection/qr/asset/${d1}`)
  const scan1 = qr1 ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr1.code)}`) : null
  ok('断言9 扫码返回设备（编号 / 名称 / 分类 / 位置 / 标签来源）',
    scan1 && Number(scan1.assetId) === Number(d1) && scan1.eqpNo && scan1.name
      && !!scan1.categoryName && !!scan1.locationName && scan1.via === 'SIGNED',
    scan1 && `${scan1.eqpNo} / ${scan1.categoryName} / ${scan1.locationName} / via=${scan1.via}`)

  ok('断言9 分支=TASK（今天有可执行任务）',
    scan1 && scan1.branch === 'TASK' && scan1.task && scan1.task.id != null,
    scan1 && `branch=${scan1.branch} task=${scan1.task && scan1.task.taskNo}`)

  const tp1 = scan1 && scan1.template
  ok('断言9 返回模板版本（v1 + 版本 id）',
    tp1 && Number(tp1.verId) === Number(verId) && tp1.verNo === 1 && tp1.tplName,
    tp1 && `${tp1.tplName} v${tp1.verNo} verId=${tp1.verId} source=${tp1.source}`)

  const items = (tp1 && tp1.items) || []
  // 服务端排序号按 10/20/30 递增（留出插入余量），不是 1/2/3
  ok('断言9 返回项目列表（3 项，按 sortNo 10/20/30 排序）',
    items.length === 3 && items[0].sortNo === 10 && items[2].sortNo === 30
      && items[0].sortNo < items[1].sortNo && items[1].sortNo < items[2].sortNo,
    `count=${items.length} sortNos=${items.map((i) => i.sortNo).join(',')} names=${items.map((i) => i.itemName).join('|')}`)

  ok('项目带上填参：阈值 / 单位 / 必填 / 必拍 / 分组',
    items[0] && Number(items[0].minVal) === 16 && Number(items[0].maxVal) === 28
      && items[0].unit === '℃' && items[0].numPrecision === 1
      && items[0].required === 1 && items[1].photoRequired === 1
      && items[0].groupName === '机组检查',
    items[0] && `min=${items[0].minVal} max=${items[0].maxVal} unit=${items[0].unit} photo=${items[1].photoRequired}`)

  ok('选项类项目的 options 已解析（ok 布尔值）',
    items[2] && Array.isArray(items[2].options) && items[2].options.length === 2
      && items[2].options[0].ok === true && items[2].options[1].ok === false,
    items[2] && JSON.stringify(items[2].options))

  ok('任务模板来源标为 TASK（用的是任务自带版本，不是今天最新版）',
    tp1 && tp1.source === 'TASK', tp1 && tp1.sourceLabel)

  // ---------------- 扫码是只读的：再扫一次不建任务、不改状态 ----------------
  const scan1b = qr1 ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr1.code)}`) : null
  const cnt1 = await api('GET', `/inspection/tasks/count-by-plan?date=${today}`)
  const d1Count = (cnt1 || []).filter((r) => Number(val(r, 'target_id')) === Number(d1)).length
  ok('重复扫码不新增任务、不改任务状态（只读）',
    scan1b && scan1b.task && Number(scan1b.task.id) === Number(scan1.task.id)
      && scan1b.task.status === 'PENDING' && d1Count === 1,
    `d1 任务数=${d1Count} status=${scan1b && scan1b.task && scan1b.task.status}`)

  // ---------------- 开始执行后再扫：仍是 TASK，状态为 IN_PROGRESS ----------------
  await api('POST', `/inspection/tasks/${scan1.task.id}/start`)
  const scan1c = await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr1.code)}`)
  ok('执行中再扫码：分支仍 TASK，状态 IN_PROGRESS 并提示继续',
    scan1c && scan1c.branch === 'TASK' && scan1c.task.status === 'IN_PROGRESS'
      && String(scan1c.hint || '').includes('继续'),
    scan1c && `status=${scan1c.task.status} hint=${scan1c.hint}`)

  // ---------------- NO_TASK：D2 今天没有任务，但计划里有模板 → 当前生效版本 ----------------
  const qr2 = await api('GET', `/inspection/qr/asset/${d2}`)
  const scan2 = qr2 ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr2.code)}`) : null
  ok('无任务设备：分支=NO_TASK 且无 task',
    scan2 && scan2.branch === 'NO_TASK' && !scan2.task && scan2.hint,
    scan2 && `branch=${scan2.branch} hint=${scan2.hint}`)
  ok('NO_TASK 仍返回模板（按计划推断出模板 → 取其当前生效版本）',
    scan2 && scan2.template && Number(scan2.template.verId) === Number(verId)
      && scan2.template.source === 'CURRENT' && (scan2.template.items || []).length === 3,
    scan2 && scan2.template && `v${scan2.template.verNo} source=${scan2.template.source} items=${scan2.template.items.length}`)

  // ---------------- 旧标签：纯 eqp_no 也能扫 ----------------
  const d2Detail = await api('GET', `/equipment/assets/${d2}`)
  const scan2b = d2Detail && d2Detail.eqpNo
    ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(d2Detail.eqpNo)}`) : null
  ok('旧标签（纯 eqp_no）扫码可用，via=EQP_NO',
    scan2b && Number(scan2b.assetId) === Number(d2) && scan2b.via === 'EQP_NO',
    scan2b && `via=${scan2b.via} asset=${scan2b.assetId}`)

  // ---------------- 无计划设备：模板为空 + 可读提示 ----------------
  const qr4 = await api('GET', `/inspection/qr/asset/${d4}`)
  const scan4 = qr4 ? await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr4.code)}`) : null
  ok('无计划设备：分支=NO_TASK、模板为空并给出「未绑定计划」提示',
    scan4 && scan4.branch === 'NO_TASK' && !scan4.template
      && String(scan4.hint || '').includes('未绑定'),
    scan4 && `template=${scan4.template ? 'has' : 'null'} hint=${scan4.hint}`)

  // ---------------- 设备停用：13003，不返回模板 ----------------
  const stopped = await request('GET', `/inspection/mobile/scan?code=${encodeURIComponent(
    (await api('GET', `/equipment/assets/${d3}`)).eqpNo)}`)
  ok('设备停用：扫码直接 13003（不返回模板，避免白填一遍）',
    stopped.code === 13003 && stopped.data == null, `code=${stopped.code} ${stopped.message}`)

  // ---------------- 签名被改：13010 ----------------
  const lastCh = qr1 ? qr1.code.slice(-1) : '0'
  const tampered = qr1 ? qr1.code.slice(0, -1) + (lastCh === '0' ? '1' : '0') : 'x'
  const badSig = await request('GET', `/inspection/mobile/scan?code=${encodeURIComponent(tampered)}`)
  ok('二维码被改 1 位：扫码 13010', badSig.code === 13010, `code=${badSig.code} ${badSig.message}`)

  // ---------------- S4-01 照片上传（类型校验 / 归属校验 / 预览） ----------------
  // 1x1 透明 PNG，67 字节，够过文件头校验
  const PNG = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFAAH/q842iQAAAABJRU5ErkJggg==',
    'base64')

  const up1 = await upload('/inspection/photos', 'file', NAME('现场照') + '.png', PNG, 'image/png',
    { takenAt: `${today} 09:15:00`, watermark: '{"time":"09:15","place":"负一层"}' })
  const ph1 = up1.code === 0 ? up1.data : null
  ok('S4-01 上传 PNG 成功，返回暂存照片（recordId 为空、bound=false）',
    ph1 && ph1.id != null && ph1.recordId == null && ph1.bound === false,
    up1.code === 0 ? `id=${ph1.id} md5=${ph1.md5}` : `code=${up1.code} ${up1.message}`)
  ok('S4-01 落库字段齐全（md5 32 位 / 文件大小 / 原文件名 / 拍摄时间）',
    ph1 && /^[0-9a-f]{32}$/.test(ph1.md5 || '') && Number(ph1.fileSize) === PNG.length
      && String(ph1.fileName || '').endsWith('.png') && !!ph1.takenAt,
    ph1 && `md5=${ph1.md5} size=${ph1.fileSize} name=${ph1.fileName} takenAt=${ph1.takenAt}`)

  const pv1 = await fetchBinary(`/inspection/photos/${ph1.id}`)
  ok('S4-01 预览自己的暂存照片：200 + image/png + 字节数一致',
    pv1.status === 200 && String(pv1.type).startsWith('image/png') && pv1.size === PNG.length,
    `status=${pv1.status} type=${pv1.type} size=${pv1.size}`)

  const badExt = await upload('/inspection/photos', 'file', 'payload.sh', Buffer.from('#!/bin/sh\necho hi\n'), 'text/plain')
  ok('S4-01 非图片（.sh）被拒 1001', badExt.code === 1001, `code=${badExt.code} ${badExt.message}`)

  const fakeJpg = await upload('/inspection/photos', 'file', NAME('假图片') + '.jpg', Buffer.from('这不是图片，只是改了个后缀'), 'image/jpeg')
  ok('S4-01 改名伪装（.jpg 里是文本）被文件头校验拦下 1001',
    fakeJpg.code === 1001, `code=${fakeJpg.code} ${fakeJpg.message}`)

  // 换个人：用别人的 photoId 读 / 拼记录都必须被拒
  // 必须给「点检员」角色（inspection:view + execute）：否则人家连模块都进不来，
  // 被 1006 拦下的是权限，测不到「照片归属」这一层
  const otherName = `s4smk${stamp}`
  const roles = (await api('GET', '/system/users/roles')) || []
  const inspectorRole = roles.find((r) => r.code === 'INSPECTOR')
  const otherUser = await api('POST', '/system/users', {
    username: otherName, realName: NAME('他人'), password: 'Smoke@123456', status: 1,
    roleIds: inspectorRole ? [Number(inspectorRole.id)] : undefined
  })
  let otherToken = null
  if (otherUser) {
    const r = await request('POST', '/system/auth/login',
      { username: otherName, password: 'Smoke@123456' }, { auth: false })
    otherToken = r.code === 0 ? r.data.token : null
  }
  ok('S4-01 建第二个用户并登录（做越权测试）', !!otherToken,
    lastError && `code=${lastError.code} ${lastError.message}`)

  const otherPv = otherToken ? await fetchBinary(`/inspection/photos/${ph1.id}`, otherToken) : { json: null }
  ok('S4-01 别人（有点检员权限）也读不到我的暂存照片（归属校验，不是权限拦截）',
    otherPv.json && otherPv.json.code === 1006 && !String(otherPv.type).startsWith('image/'),
    otherPv.json ? `code=${otherPv.json.code} ${otherPv.json.message}` : 'no json')

  // 别人上传的照片，我拿 id 也读不到
  const upOther = otherToken
    ? await (async () => {
      const form = new FormData()
      form.append('file', new Blob([PNG], { type: 'image/png' }), NAME('他人照片') + '.png')
      const r = await fetch(BASE + '/inspection/photos', {
        method: 'POST', headers: { Authorization: `Bearer ${otherToken}` }, body: form
      })
      return JSON.parse(await r.text())
    })()
    : null
  const phOther = upOther && upOther.code === 0 ? upOther.data : null
  ok('S4-01 他人也能上传（自己的暂存照片）', !!phOther, upOther && `code=${upOther.code}`)

  const pvOther = phOther ? await fetchBinary(`/inspection/photos/${phOther.id}`) : { json: null }
  ok('S4-01 我读别人的暂存照片被拒（1006）',
    pvOther.json && pvOther.json.code === 1006,
    pvOther.json ? `code=${pvOther.json.code} ${pvOther.json.message}` : 'no json')

  // 超过 8MB 的图（客户端应压到 300KB，这里是服务端兜底）
  const big = Buffer.alloc(9 * 1024 * 1024, 0x89)
  big[0] = 0x89; big[1] = 0x50; big[2] = 0x4E; big[3] = 0x47
  const bigUp = await upload('/inspection/photos', 'file', NAME('超大') + '.png', big, 'image/png')
  ok('S4-01 超过 8MB 被拒 1001（服务端兜底，不只靠客户端压缩）',
    bigUp.code === 1001, `code=${bigUp.code} ${bigUp.message}`)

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
