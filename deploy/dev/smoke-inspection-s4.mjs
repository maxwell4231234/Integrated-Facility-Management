// 点检 S4 回归：断言 9（扫码返回设备、模板版本、项目列表）、扫码各分支，
// 以及 S4-01 照片上传与 S4-04 提交（断言 10 判定 / 11 必拍照 / 12 幂等 / 13 已完成 / 14 作废）
//
// 用法（Node 18+，无需安装依赖）：
//   PM_API=http://127.0.0.1:8086/api node deploy/dev/smoke-inspection-s4.mjs
//
// 为什么单独一个脚本：S4 要验证的是「扫一下之后拿到的到底是什么、填完交上去落了什么」，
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

  // ---------------- S4-04 提交：判定 / 一次事务 / 幂等 / 状态门 ----------------
  // 扫码返回的 template.items 就是任务版本的快照，提交要按这些 ins_tpl_item.id 传值
  const itemIds = items.map((i) => i.id)
  const answers = ({ num = 24, check = 'OK', single = '正常', photoIds = null, numRemark = null } = {}) => [
    Object.assign({ tplItemId: itemIds[0], valueNum: num }, numRemark ? { remark: numRemark } : {}),
    Object.assign({ tplItemId: itemIds[1], valueText: check }, photoIds ? { photoIds } : {}),
    { tplItemId: itemIds[2], valueJson: JSON.stringify([single]) }
  ]
  const submit = (taskId, extra) => request('POST', '/inspection/records',
    Object.assign({ taskId, startedAt: `${today} 09:00:00`, latitude: 31.2304, longitude: 121.4737,
      accuracy: 12.5, deviceInfo: 'smoke-s4', items: answers() }, extra))

  const taskId = scan1.task.id

  // 断言 11：模板第 2 项 photoRequired=1，不挂照片必须 13014，且整单回滚（不留半条记录）
  const noPhoto = await submit(taskId, { clientRecordId: NAME('CLI'), items: answers() })
  ok('断言11 photo_required 未拍照提交 → 13014（整单回滚，不落半条记录）',
    noPhoto.code === 13014 && String(noPhoto.message).includes('要求拍照'),
    `code=${noPhoto.code} ${noPhoto.message}`)

  const cliKey = NAME('CLI')
  const body = {
    taskId, clientRecordId: cliKey,
    startedAt: `${today} 09:00:00`, clientTime: `${today} 09:02:00`,
    latitude: 31.2304, longitude: 121.4737, accuracy: 12.5, deviceInfo: 'smoke-s4',
    remark: 'S4 回归提交',
    items: answers({ photoIds: [ph1.id] })
  }
  const sub1 = await api('POST', '/inspection/records', body)
  ok('S4-04 提交成功，记录号按天归零 JL-yyyyMMdd-0001',
    sub1 && /^JL-\d{8}-\d{4}$/.test(sub1.recordNo || ''),
    sub1 ? `${sub1.recordNo} result=${sub1.result}` : `code=${lastError && lastError.code} ${lastError && lastError.message}`)

  ok('S4-04 明细条数 = 模板项数（3），且按 sortNo 排序',
    sub1 && sub1.items.length === 3 && sub1.items[0].sortNo === 10 && sub1.items[2].sortNo === 30,
    sub1 && `items=${sub1.items.length} sorts=${sub1.items.map((i) => i.sortNo).join('/')}`)

  ok('S4-04 判定全合格 → result=NORMAL、abnormalCount=0（客户端没传 judge）',
    sub1 && sub1.result === 'NORMAL' && sub1.abnormalCount === 0
      && sub1.items.every((i) => i.judge === 'OK'),
    sub1 && `result=${sub1.result} judges=${sub1.items.map((i) => i.judge).join('/')}`)

  ok('S4-04 照片绑定到明细（itemId 指向 CHECK 项、photoCount=1、bound=true）',
    sub1 && sub1.photoCount === 1 && (sub1.items[1].photos || []).length === 1
      && sub1.items[1].photos[0].bound === true
      && Number(sub1.items[1].photos[0].itemId) === Number(sub1.items[1].id),
    sub1 && `photoCount=${sub1.photoCount} item1Photos=${(sub1.items[1].photos || []).length}`)

  ok('S4-04 记录头字段：执行人 / 目标设备 / 模板版本 / 耗时',
    sub1 && sub1.executorName && Number(sub1.targetId) === Number(d1)
      && Number(sub1.tplVerId) === Number(verId) && sub1.durationSec >= 0 && sub1.taskNo,
    sub1 && `${sub1.executorName} / ${sub1.targetName} / v=${sub1.tplVerId} / ${sub1.durationSec}s`)

  const t1 = await api('GET', `/inspection/tasks/${taskId}`)
  ok('S4-04 任务收口：status=DONE、finished_at 有值、日志多一条 SUBMIT',
    t1 && t1.status === 'DONE' && !!t1.finishedAt
      && (t1.logs || []).some((l) => l.action === 'SUBMIT'),
    t1 && `${t1.status} finishedAt=${t1.finishedAt} logs=${(t1.logs || []).map((l) => l.action).join(',')}`)

  // S4-02 留下的 DONE 分支现在能验了：交完再扫，应跳结果页而不是重复建单
  const scanDone = await api('GET', `/inspection/mobile/scan?code=${encodeURIComponent(qr1.code)}`)
  ok('S4-04 提交后再扫码：分支=DONE、带 recordId（不重复建单）',
    scanDone && scanDone.branch === 'DONE' && Number(scanDone.recordId) === Number(sub1.id),
    scanDone && `branch=${scanDone.branch} recordId=${scanDone.recordId}`)

  // 断言 12：同一 clientRecordId 重发（离线队列 / 网络重试）必须返回首次那条
  const sub2 = await api('POST', '/inspection/records', body)
  ok('断言12 同一 clientRecordId 再提交：返回首次那条记录（不报错、不新增）',
    sub2 && sub1 && sub2.id === sub1.id && sub2.recordNo === sub1.recordNo,
    sub2 && `${sub2.recordNo} (id=${sub2.id})`)

  // 断言 13：任务已经被这条记录做完，换个幂等键再交就是 13005
  const again = await submit(taskId, { clientRecordId: NAME('CLI-again') })
  ok('断言13 任务已完成后再提交 → 13005', again.code === 13005,
    `code=${again.code} ${again.message}`)

  // ---------------- 判定（断言 10）与越权：用现场手工任务另起一单 ----------------
  const man1 = await api('POST', '/inspection/tasks',
    { targetId: d1, tplId, bizDate: today, windowStart: '07:00', windowEnd: '23:00' })
  ok('S4-04 现场手工发起一条任务（MANUAL，用来测判定与越权）', !!man1,
    lastError && `code=${lastError.code} ${lastError.message}`)

  // 照片归属：拿别人（点检员 otherToken）上传的暂存照片拼我的记录 → 1006
  const steal = await submit(man1, {
    clientRecordId: NAME('CLI-steal'), items: answers({ photoIds: [phOther.id] })
  })
  ok('S4-04 拿别人的 photoId 拼记录 → 1006（照片归属在事务里被拦）',
    steal.code === 1006, `code=${steal.code} ${steal.message}`)

  // 越界但没写异常说明：判定 NG 却缺 remark → 13014
  const ph2 = (await upload('/inspection/photos', 'file', NAME('NG照') + '.png', PNG, 'image/png')).data
  const ngNoRemark = await submit(man1, {
    clientRecordId: NAME('CLI-ng0'), items: answers({ num: 35, photoIds: [ph2.id] })
  })
  ok('断言10 数值超上限判 NG，但缺异常说明 → 13014',
    ngNoRemark.code === 13014 && String(ngNoRemark.message).includes('异常说明'),
    `code=${ngNoRemark.code} ${ngNoRemark.message}`)

  const ng = await api('POST', '/inspection/records', {
    taskId: man1, clientRecordId: NAME('CLI-ng'),
    items: answers({ num: 35, photoIds: [ph2.id], numRemark: '回风温度 35℃ 超上限，已开旁通阀' })
  })
  ok('断言10 数值超上限 → result=ABNORMAL、abnormalCount=1、该项 judge=NG',
    ng && ng.result === 'ABNORMAL' && ng.abnormalCount === 1 && ng.items[0].judge === 'NG',
    ng && `result=${ng.result} abnormal=${ng.abnormalCount} judge=${ng.items[0].judge}`)
  ok('S4-04 NG 明细的异常说明随记录落库回显',
    ng && ng.items[0].remark === '回风温度 35℃ 超上限，已开旁通阀'
      && ng.resultLabel === '异常',
    ng && `remark=${ng.items[0].remark} label=${ng.resultLabel}`)

  // 断言 14 的 S4 部分：作废的任务不能提交（13006）
  const man2 = await api('POST', '/inspection/tasks',
    { targetId: d1, tplId, bizDate: today, windowStart: '07:00', windowEnd: '23:00' })
  const voided = man2
    ? await api('POST', `/inspection/tasks/${man2}/void?reason=${encodeURIComponent('S4 回归：作废一单')}`)
    : null
  const ph3 = (await upload('/inspection/photos', 'file', NAME('作废照') + '.png', PNG, 'image/png')).data
  const submitVoid = voided !== null
    ? await submit(man2, { clientRecordId: NAME('CLI-void'), items: answers({ photoIds: [ph3.id] }) })
    : { code: -1, message: '作废失败' }
  ok('断言14 作废任务提交 → 13006（作废单不进完成率）',
    submitVoid.code === 13006, `code=${submitVoid.code} ${submitVoid.message}`)

  // ---------------- S4-06 执行/提交时二次校验设备状态 ----------------
  // 场景：设备先在用 → 任务提交成功；随后设备停用/报废，同一台账上的其它任务必须被拦住。
  const d5 = await mkAsset(NAME('二次校验设备'), c2)
  const tA = d5 ? await api('POST', '/inspection/tasks',
    { targetId: d5, tplId, bizDate: today, windowStart: '07:00', windowEnd: '23:00' }) : null
  const tB = d5 ? await api('POST', '/inspection/tasks',
    { targetId: d5, tplId, bizDate: today, windowStart: '07:00', windowEnd: '23:00' }) : null
  ok('S4-06 造数：新设备 + 两条手工任务（在用状态下建单）',
    !!d5 && !!tA && !!tB, lastError && `code=${lastError.code} ${lastError.message}`)

  const ph4 = (await upload('/inspection/photos', 'file', NAME('二次校验照') + '.png', PNG, 'image/png')).data
  const key6 = NAME('CLI-guard')
  const before = await api('POST', '/inspection/records',
    { taskId: tA, clientRecordId: key6, items: answers({ photoIds: [ph4.id] }) })
  ok('S4-06 设备在用时可正常提交（对照组）',
    before && before.result === 'NORMAL', before ? before.recordNo : `code=${lastError && lastError.code}`)

  // 停用设备：执行、提交两端都要拦
  await api('PUT', `/equipment/assets/${d5}/status`, { status: 'STOPPED', reason: 'S4-06 回归：停用' })

  const replay6 = await api('POST', '/inspection/records',
    { taskId: tA, clientRecordId: key6, items: answers({ photoIds: [ph4.id] }) })
  ok('S4-06 幂等键先于设备校验：设备停用后重试仍拿回原记录（不给 13003）',
    replay6 && before && replay6.id === before.id,
    replay6 ? `${replay6.recordNo} id=${replay6.id}` : `code=${lastError && lastError.code} ${lastError && lastError.message}`)

  const start5 = await request('POST', `/inspection/tasks/${tB}/start`)
  ok('S4-06 设备已停用，开始执行 → 13003',
    start5.code === 13003, `code=${start5.code} ${start5.message}`)

  // 报废后再交：口径与扫码一致（都走 13003）
  await api('PUT', `/equipment/assets/${d5}/status`, { status: 'SCRAPPED', reason: 'S4-06 回归：报废' })
  const ph5 = (await upload('/inspection/photos', 'file', NAME('报废照') + '.png', PNG, 'image/png')).data
  const after = await submit(tB, { clientRecordId: NAME('CLI-guard2'), items: answers({ photoIds: [ph5.id] }) })
  ok('S4-06 设备已报废，提交 → 13003（不靠每日 00:20 巡检兜底）',
    after.code === 13003 && String(after.message).includes('报废'),
    `code=${after.code} ${after.message}`)

  // ---------------- S4-07 记录查询与修订（断言 18） ----------------
  const list1 = await api('GET', `/inspection/records?taskId=${taskId}&page=1&size=20`)
  ok('S4-07 记录列表按任务筛选：默认只返回最新一版（1 条）',
    list1 && Number(list1.total) === 1 && Number(list1.list[0].id) === Number(sub1.id),
    list1 && `total=${list1.total} id=${list1.list[0] && list1.list[0].id}`)

  const det1 = await api('GET', `/inspection/records/${sub1.id}`)
  ok('S4-07 详情：明细 3 条 + 照片挂明细 + 设备名/任务号补齐',
    det1 && det1.items.length === 3 && (det1.items[1].photos || []).length === 1
      && !!det1.targetName && !!det1.taskNo,
    det1 && `items=${det1.items.length} photos=${(det1.items[1].photos || []).length} target=${det1.targetName}`)

  // 修订要管理态（脚本开头已进），但「修订原因」不能省
  const noReason = await request('POST', `/inspection/records/${sub1.id}/revise`,
    { items: answers({ num: 26, photoIds: [ph1.id] }) })
  ok('S4-07 修订不填原因 → 1001', noReason.code === 1001, `code=${noReason.code} ${noReason.message}`)

  // 照片传的是**旧记录自己的** photoId：应被识别为「继承」而不是报「已绑定到其它记录」
  const fix = await api('POST', `/inspection/records/${sub1.id}/revise`, {
    reason: 'S4 回归：回风温度 24 抄成 26，更正读数',
    items: answers({ num: 26, photoIds: [ph1.id] })
  })
  ok('断言18 修订后 revision=2、记录号换新',
    fix && fix.revision === 2 && fix.recordNo !== sub1.recordNo,
    fix ? `revision=${fix.revision} ${sub1.recordNo} → ${fix.recordNo}` : `code=${lastError && lastError.code} ${lastError && lastError.message}`)

  ok('断言18 修订明细按模板重判，新值生效（NUMBER=26、结果仍 NORMAL）',
    fix && Number(fix.items[0].valueNum) === 26 && fix.result === 'NORMAL'
      && fix.items.length === 3,
    fix && `valueNum=${fix.items[0].valueNum} result=${fix.result}`)

  ok('S4-07 照片随修订继承（photoCount 不变、仍挂在 CHECK 明细上）',
    fix && fix.photoCount === 1 && (fix.items[1].photos || []).length === 1,
    fix && `photoCount=${fix.photoCount} itemPhotos=${(fix.items[1].photos || []).length}`)

  const old1 = await api('GET', `/inspection/records/${sub1.id}`)
  ok('断言18 旧记录 superseded=1 且 supersededBy 指向新记录',
    old1 && old1.superseded === 1 && Number(old1.supersededBy) === Number(fix.id),
    old1 && `superseded=${old1.superseded} supersededBy=${old1.supersededBy} new=${fix.id}`)

  const list2 = await api('GET', `/inspection/records?taskId=${taskId}&page=1&size=20`)
  ok('断言18 列表只算最新版：任务过滤仍 1 条且是新记录',
    list2 && Number(list2.total) === 1 && Number(list2.list[0].id) === Number(fix.id),
    list2 && `total=${list2.total} id=${list2.list[0] && list2.list[0].id}`)

  const listHist = await api('GET', `/inspection/records?taskId=${taskId}&includeHistory=1&page=1&size=20`)
  ok('S4-07 includeHistory=1 才带出被替换的旧版（2 条）',
    listHist && Number(listHist.total) === 2,
    listHist && `total=${listHist.total}`)

  const reRevise = await request('POST', `/inspection/records/${sub1.id}/revise`, {
    reason: 'S4 回归：对旧版再改一次',
    items: answers({ num: 26, photoIds: [ph1.id] })
  })
  ok('S4-07 对已被替换的旧版再修订 → 13008（防止分叉出两条最新）',
    reRevise.code === 13008, `code=${reRevise.code} ${reRevise.message}`)

  // 后台「修订」按钮的走法：明细里<b>不传</b> photoIds，照片全靠继承。
  // 判定引擎只认 answer.photoIds 判「必拍照项」，不回填继承的照片这里会 13014 —— S4-08 修掉的正是这个。
  const byInherit = await api('POST', `/inspection/records/${fix.id}/revise`, {
    reason: 'S4-08 回归：后台修订不传 photoIds，照片走继承',
    items: answers({ num: 27 })
  })
  ok('S4-08 修订不带 photoIds 也能过：必拍照项按继承判定，照片数不变',
    byInherit && byInherit.revision === 3 && byInherit.photoCount === 1
      && (byInherit.items[1].photos || []).length === 1 && byInherit.result === 'NORMAL',
    byInherit
      ? `revision=${byInherit.revision} photoCount=${byInherit.photoCount} items=${(byInherit.items[1].photos || []).length}`
      : `code=${lastError && lastError.code} ${lastError && lastError.message}`)

  const tAfter = await api('GET', `/inspection/tasks/${taskId}`)
  ok('S4-07 修订写一条 REVISE 任务日志（谁改的、从哪版到哪版）',
    tAfter && (tAfter.logs || []).some((l) => l.action === 'REVISE'),
    tAfter && (tAfter.logs || []).map((l) => l.action).join(','))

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
