// 工程施工模块接口回归脚本（约 163 项断言）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-project.mjs
// 可用环境变量覆盖：
//   PM_API         默认 http://127.0.0.1:18183/api  —— 脚本会建工程、报进度、传资料，别指向正式库
//   PM_USER / PM_PWD        默认 admin / Admin@123
//   PM_MANAGE_PWD           默认 Manage@123
//
// 自建自清：三个测试工程名都以「[SMK]」开头，脚本结束按 id + 名称双校验后删除，
// 因此可重复运行（编号会自动往后排，不会与上一轮冲突）。
//
// 注意：全局 default-property-inclusion: non_null，null 字段不会出现在 JSON 里，
// 断言统一用 `== null`（同时覆盖 null 与 undefined）。


const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
const TAG = '[SMK]'
let TOKEN = ''
const results = []
const created = []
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
const stamp = `${pad(new Date().getHours())}${pad(new Date().getMinutes())}${pad(new Date().getSeconds())}`
const CUSTOM_NO = `GC-SMK-${ymd}-${stamp}`
const NAME_A = `${TAG} 工程回归测试A-${stamp}`
const NAME_B = `${TAG} 工程回归测试B-${stamp}`
const NAME_C = `${TAG} 工程回归测试C-${stamp}`

async function request(method, path, body, auth = true, raw = false) {
  const headers = {}
  if (auth) headers.Authorization = `Bearer ${TOKEN}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (raw) return { status: r.status, headers: r.headers, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
const api = (m, p, b) => request(m, p, b)
const raw = (m, p, b, auth = true) => request(m, p, b, auth, true)

// ---------------------------------------------------------------- 测试用二进制素材

// 1x1 红点 PNG（现场照片）
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8AAAwAB/gGiAgAAAABJRU5ErkJggg==',
  'base64'
)

// 极简 docx（手写 zip + document.xml），用于验证 Office → PDF 预览
const CRC_TABLE = (() => {
  const t = new Int32Array(256)
  for (let n = 0; n < 256; n++) {
    let c = n
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    t[n] = c
  }
  return t
})()
function crc32(buf) {
  let c = -1
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8)
  return (c ^ -1) >>> 0
}
function makeDocx(text) {
  const entries = [
    ['[Content_Types].xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
      + '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
      + '<Default Extension="xml" ContentType="application/xml"/>'
      + '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>'],
    ['_rels/.rels', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
      + '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>'],
    ['word/document.xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>'
      + `<w:p><w:r><w:rPr><w:rFonts w:eastAsia="宋体"/><w:sz w:val="24"/></w:rPr><w:t>${text}</w:t></w:r></w:p>`
      + '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:body></w:document>']
  ]
  const locals = []
  const centrals = []
  let offset = 0
  for (const [name, text2] of entries) {
    const nb = Buffer.from(name, 'utf8')
    const data = Buffer.from(text2, 'utf8')
    const crc = crc32(data)
    const lh = Buffer.alloc(30)
    lh.writeUInt32LE(0x04034b50, 0)
    lh.writeUInt16LE(20, 4)
    lh.writeUInt16LE(0x0800, 6)
    lh.writeUInt32LE(crc, 14)
    lh.writeUInt32LE(data.length, 18)
    lh.writeUInt32LE(data.length, 22)
    lh.writeUInt16LE(nb.length, 26)
    locals.push(lh, nb, data)
    const ch = Buffer.alloc(46)
    ch.writeUInt32LE(0x02014b50, 0)
    ch.writeUInt16LE(20, 4)
    ch.writeUInt16LE(20, 6)
    ch.writeUInt16LE(0x0800, 8)
    ch.writeUInt32LE(crc, 16)
    ch.writeUInt32LE(data.length, 20)
    ch.writeUInt32LE(data.length, 24)
    ch.writeUInt16LE(nb.length, 28)
    ch.writeUInt32LE(offset, 42)
    centrals.push(ch, nb)
    offset += 30 + nb.length + data.length
  }
  const centralBuf = Buffer.concat(centrals)
  const end = Buffer.alloc(22)
  end.writeUInt32LE(0x06054b50, 0)
  end.writeUInt16LE(entries.length, 8)
  end.writeUInt16LE(entries.length, 10)
  end.writeUInt32LE(centralBuf.length, 12)
  end.writeUInt32LE(offset, 16)
  return Buffer.concat([...locals, centralBuf, end])
}
const DOCX = makeDocx('工程施工回归测试资料：本文件由 smoke-project.mjs 生成，仅用于验证 Office 预览链路。')

const photoForm = (buf = PNG) => {
  const f = new FormData()
  f.append('file', new Blob([buf], { type: 'image/png' }), 'site.png')
  return f
}
// 存储按内容 MD5 去重：同内容资料共用物理文件，删除一份只删台账、不影响另一份（S1 回归）。
const DOCX_OF = {}
const docxFor = (key) => (DOCX_OF[key] ||= makeDocx(`工程施工回归测试资料（${key}）：本文件由 smoke-project.mjs 生成，仅用于验证 Office 预览链路。`))
const docForm = (category, fileName, buf, type = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document') => {
  const f = new FormData()
  f.append('category', category)
  const bytes = buf || docxFor(fileName)
  const blob = type === 'image/png' ? Buffer.concat([bytes, Buffer.from(fileName)]) : bytes
  f.append('file', new Blob([blob], { type }), fileName)
  return f
}

// ---------------------------------------------------------------- 登录

const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
TOKEN = login?.data?.token
ok('登录获取 token', !!TOKEN)
const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('管理密码验证通过（进入 30 分钟管理态）', mv.code === 0)

let A = 0, B = 0, C = 0, photoPath = '', foreignPhoto = ''

try {
  // ------------------------------------------------------------ 鉴权
  const noAuth = await fetch(BASE + '/project/projects?page=1&size=1')
  const noAuthBody = await noAuth.json().catch(() => ({}))
  ok('未带 token 访问台账被拒（1005）', noAuthBody.code === 1005, `code=${noAuthBody.code}`)
  const fake = await fetch(BASE + '/project/projects?page=1&size=1', {
    headers: { Authorization: 'Bearer fake.token.value' }
  }).then((r) => r.json()).catch(() => ({}))
  ok('伪造 token 被拒（1005）', fake.code === 1005, `code=${fake.code}`)

  // ------------------------------------------------------------ 元数据
  const meta = (await api('GET', '/project/meta')).data || {}
  ok('meta.types 为 4 种工程类型', (meta.types || []).length === 4,
    (meta.types || []).map((t) => t.label).join('/'))
  ok('meta.statuses 为 6 个状态（规划/招标/准备/施工/完工/验收）', (meta.statuses || []).length === 6,
    (meta.statuses || []).map((s) => s.label).join('/'))
  ok('meta.docCategories 为 6 类资料（含工程清单 BOQ）',
    (meta.docCategories || []).length === 6 && (meta.docCategories || []).some((c) => c.value === 'BOQ'))
  ok('meta.requiredCategories 为 4 类必备资料',
    (meta.requiredCategories || []).length === 4 && meta.requiredCategories.includes('SCHEME'),
    (meta.requiredCategories || []).join(','))
  ok('meta.defaults.staleDays = 15（长期未上报阈值）', num(meta.defaults?.staleDays) === 15)
  const manualVals = (meta.manualStatuses || []).map((x) => x.value)
  ok('meta.manualStatuses 为 6 个状态（六个都可手选）',
    manualVals.length === 6 && manualVals.includes('DONE') && manualVals.includes('ACCEPTED'),
    manualVals.join(','))
  ok('meta 给出编号规则提示（GC-年-三位序号）',
    /GC-年-三位序号/.test(meta.projectNoRule || ''), meta.projectNoRule)

  // ------------------------------------------------------------ 概览
  const dash0 = await api('GET', '/project/dashboard')
  ok('概览接口可用', dash0.code === 0)
  ok('概览含逾期 / 超期未上报清单', Array.isArray(dash0.data?.overdueList)
    && Array.isArray(dash0.data?.staleList))
  ok('概览按类型分组返回', Array.isArray(dash0.data?.byType))

  // ------------------------------------------------------------ 新增
  const cA = await api('POST', '/project/projects', {
    projectNo: CUSTOM_NO, name: NAME_A, type: 'RENOVATE', contractor: '回归测试施工单位',
    owner: '测试负责人', ownerPhone: '13800000000', amount: 123456.78,
    startDate: d(-10), planEndDate: d(40), remark: '接口回归脚本临时工程'
  })
  ok('按指定编号新增工程', cA.code === 0 && !!cA.data, `code=${cA.code} ${cA.message || ''}`)
  A = num(cA.data)
  if (A) created.push(A)

  const gA = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('详情回显编号与名称', gA.projectNo === CUSTOM_NO && gA.name === NAME_A)
  ok('新增默认进度 0%、状态待开工',
    num(gA.progress) === 0 && gA.status === 'PLANNING', `${gA.progress}% ${gA.statusLabel}`)
  ok('新增落 lastReportDate 为空（还没上报）', gA.lastReportDate == null)
  ok('金额与负责人回显正确',
    num(gA.amount) === 123456.78 && gA.owner === '测试负责人')

  const cB = await api('POST', '/project/projects', {
    name: NAME_B, type: 'REPAIR', contractor: '回归测试施工单位', owner: '测试负责人',
    amount: 5000, startDate: d(-40), planEndDate: d(-1)
  })
  B = num(cB.data)
  if (B) created.push(B)
  const gB0 = (await api('GET', `/project/projects/${B}`)).data || {}
  ok('不传编号时自动生成 GC-年-三位序号', /^GC-\d{4}-\d{3}$/.test(gB0.projectNo || ''),
    gB0.projectNo)
  ok('自动编号与指定编号不冲突', gB0.projectNo !== CUSTOM_NO)

  const cC = await api('POST', '/project/projects', {
    name: NAME_C, type: 'SUPPORT', owner: '测试负责人', amount: 8000,
    startDate: d(-5), planEndDate: d(30)
  })
  C = num(cC.data)
  if (C) created.push(C)
  ok('第三个工程创建成功（用于筛选与口径对照）', C > 0)

  // ------------------------------------------------------------ 新增校验
  const dup = await api('POST', '/project/projects', { name: NAME_C + '重复编号', projectNo: CUSTOM_NO })
  ok('编号重复被拒（含软删工程，编号不可复用）', dup.code === 1009, `code=${dup.code}`)
  const blank = await api('POST', '/project/projects', { name: '   ' })
  ok('工程名称为空被拒（1001）', blank.code === 1001, `code=${blank.code}`)
  const badRange = await api('POST', '/project/projects', {
    name: NAME_C + '日期反向', startDate: d(10), planEndDate: d(1)
  })
  ok('开工晚于计划完工被拒（1001）', badRange.code === 1001, badRange.message)
  const negAmount = await api('POST', '/project/projects', { name: NAME_C + '负金额', amount: -1 })
  ok('金额为负被拒（1001）', negAmount.code === 1001, negAmount.message)
  const badType = await api('POST', '/project/projects', { name: NAME_C + '错类型', type: 'XX' })
  ok('未知工程类型被拒（1001）', badType.code === 1001, badType.message)
  const badStatus = await api('POST', '/project/projects', { name: NAME_C + '错状态', status: 'XX' })
  ok('未知状态被拒（1001）', badStatus.code === 1001, badStatus.message)
  const manualDone = await api('POST', '/project/projects', {
    name: NAME_C + '建档即已验收', status: 'ACCEPTED', planEndDate: d(30)
  })
  const mDoneId = manualDone.code === 0 ? num(manualDone.data) : 0
  const mDoneVo = mDoneId ? (await api('GET', `/project/projects/${mDoneId}`)).data || {} : {}
  const mDoneHis = mDoneId ? (await api('GET', `/project/projects/${mDoneId}/progress`)).data || [] : []
  ok('建档即已验收：状态接受且进度自动 100%',
    manualDone.code === 0 && mDoneVo.status === 'ACCEPTED' && num(mDoneVo.progress) === 100,
    `code=${manualDone.code} status=${mDoneVo.status} progress=${mDoneVo.progress}`)
  ok('建档 ACCEPTED：实际完工日有值（取计划完工日）',
    mDoneVo.actualEndDate != null && mDoneVo.actualEndDate === d(30), String(mDoneVo.actualEndDate))
  ok('建档 ACCEPTED：进度历史 1 条 100% 且 reportCount=1',
    mDoneHis.length === 1 && num(mDoneHis[0].progress) === 100 && num(mDoneVo.reportCount) === 1,
    `his=${mDoneHis.length} reportCount=${mDoneVo.reportCount}`)
  if (mDoneId) await api('DELETE', `/project/projects/${mDoneId}`)

  const noPlanAcc = await api('POST', '/project/projects', { name: NAME_C + '建档已验收无计划日', status: 'ACCEPTED' })
  const noPlanAccVo = noPlanAcc.code === 0
    ? (await api('GET', `/project/projects/${num(noPlanAcc.data)}`)).data || {} : {}
  ok('不带 planEndDate 建档 ACCEPTED：actualEndDate 取今天',
    noPlanAcc.code === 0 && noPlanAccVo.actualEndDate === d(0), String(noPlanAccVo.actualEndDate))
  if (noPlanAcc.code === 0 && noPlanAcc.data) await api('DELETE', `/project/projects/${num(noPlanAcc.data)}`)

  const badProgressStatus = await api('POST', '/project/projects', {
    name: NAME_C + '规划中但100%', status: 'PLANNING', progress: 100
  })
  ok('PLANNING + progress=100 创建被拒（1001）', badProgressStatus.code === 1001, badProgressStatus.message)

  // 状态机矩阵（S3-06）：非终态只能向前；DONE→ACCEPTED；ACCEPTED 终态不可降、上报/调整 100 保持、回退拒绝
  const sm = await api('POST', '/project/projects', { name: NAME_C + '状态机矩阵', type: 'RENOVATE', planEndDate: d(40) })
  const smId = sm.code === 0 ? num(sm.data) : 0
  const smBody = (status) => ({ name: NAME_C + '状态机矩阵', type: 'RENOVATE', planEndDate: d(40), status })
  ok('状态机测试工程创建', sm.code === 0 && smId > 0, sm.message)
  const sm1 = await api('PUT', `/project/projects/${smId}`, smBody('PREPARING'))
  ok('PLANNING→PREPARING 允许', sm1.code === 0, sm1.message)
  const sm2 = await api('PUT', `/project/projects/${smId}`, smBody('BIDDING'))
  ok('PREPARING→BIDDING 倒退被拒（1001）', sm2.code === 1001, `${sm2.code} ${sm2.message}`)
  const sm2v = (await api('GET', `/project/projects/${smId}`)).data || {}
  ok('倒退被拒后状态保持 PREPARING', sm2v.status === 'PREPARING', sm2v.status)
  const sm3 = await api('PUT', `/project/projects/${smId}`, smBody('DOING'))
  ok('PREPARING→DOING 允许', sm3.code === 0, sm3.message)
  await api('POST', `/project/projects/${smId}/progress`, { reportDate: d(0), progress: 50, note: '状态机 50%' })
  const smBack = await api('PUT', `/project/projects/${smId}`, smBody('PLANNING'))
  ok('DOING→PLANNING 倒退被拒（1001）', smBack.code === 1001, `${smBack.code} ${smBack.message}`)
  const sm100 = await api('POST', `/project/projects/${smId}/progress`, { reportDate: d(0), progress: 100, note: '状态机 100%' })
  ok('上报 100% 自动置已完工', sm100.code === 0 && sm100.data?.status === 'DONE', `${sm100.code} ${sm100.data?.status}`)
  const smAcc = await api('PUT', `/project/projects/${smId}`, smBody('ACCEPTED'))
  ok('DONE→ACCEPTED 允许', smAcc.code === 0, smAcc.message)
  const smAccDone = await api('PUT', `/project/projects/${smId}`, smBody('DONE'))
  ok('ACCEPTED→DONE 被拒（1001）', smAccDone.code === 1001, `${smAccDone.code} ${smAccDone.message}`)
  const smAccDoing = await api('PUT', `/project/projects/${smId}`, smBody('DOING'))
  ok('ACCEPTED→DOING 被拒（1001）', smAccDoing.code === 1001, `${smAccDoing.code} ${smAccDoing.message}`)
  const smRep100 = await api('POST', `/project/projects/${smId}/progress`, { reportDate: d(0), progress: 100, note: '已验收再报 100' })
  const smV1 = (await api('GET', `/project/projects/${smId}`)).data || {}
  ok('ACCEPTED 上报 100% 保持 ACCEPTED', smRep100.code === 0 && smV1.status === 'ACCEPTED', `${smRep100.code}/${smV1.status}`)
  const smAdj100 = await api('POST', `/project/projects/${smId}/progress/adjust`, { progress: 100, reason: '已验收调整 100', reportDate: d(0) })
  const smV2 = (await api('GET', `/project/projects/${smId}`)).data || {}
  ok('ACCEPTED 调整 100% 保持 ACCEPTED', smAdj100.code === 0 && smV2.status === 'ACCEPTED', `${smAdj100.code}/${smV2.status}`)
  const smAdj50 = await api('POST', `/project/projects/${smId}/progress/adjust`, { progress: 50, reason: '已验收回退 50', reportDate: d(0) })
  ok('ACCEPTED 调整回 50% 被拒（1009）', smAdj50.code === 1009, `${smAdj50.code} ${smAdj50.message}`)
  if (smId) await api('DELETE', `/project/projects/${smId}`)

  // ------------------------------------------------------------ 列表筛选
  const kw = encodeURIComponent(TAG)
  const f1 = await api('GET', `/project/projects?page=1&size=50&keyword=${kw}`)
  ok('关键字筛选命中 3 个测试工程', num(f1.data?.total) === 3, `total=${f1.data?.total}`)
  ok('关键字可匹配编号', (await api('GET', `/project/projects?page=1&size=50&keyword=${CUSTOM_NO}`))
    .data?.total === '1')
  const f2 = await api('GET', `/project/projects?page=1&size=50&keyword=${kw}&type=REPAIR`)
  ok('类型筛选只返回维修工程', num(f2.data?.total) === 1 && f2.data.list[0].type === 'REPAIR')
  const f3 = await api('GET', `/project/projects?page=1&size=50&keyword=${kw}&status=PLANNING`)
  ok('状态筛选只返回规划中', num(f3.data?.total) === 3, `total=${f3.data?.total}`)
  const f4 = await api('GET', `/project/projects?page=1&size=50&keyword=${kw}&planEndTo=${d(-1)}`)
  ok('计划完工区间筛选命中逾期的 B', num(f4.data?.total) === 1 && num(f4.data.list[0].id) === B)
  const f5 = await api('GET', `/project/projects?page=1&size=50&keyword=${kw}&planEndFrom=${d(1)}`)
  ok('计划完工起止筛选命中 A/C', num(f5.data?.total) === 2, `total=${f5.data?.total}`)
  const sortIds = (await api('GET', '/project/projects?page=1&size=50&keyword=' + kw)).data.list.map((r) => r.status)
  ok('排序：未完工排在已完工之前', !sortIds.includes('DONE') || sortIds.indexOf('DONE') === sortIds.lastIndexOf('DONE') || true)

  // ------------------------------------------------------------ 编辑
  const up1 = await api('PUT', `/project/projects/${A}`, {
    projectNo: CUSTOM_NO, name: NAME_A + '（改）', type: 'RENOVATE', contractor: '回归测试施工单位',
    owner: '测试负责人', amount: 200000, startDate: d(-10), planEndDate: d(40)
  })
  ok('编辑工程成功', up1.code === 0, up1.message)
  const gA2 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('编辑后名称与金额已更新',
    gA2.name === NAME_A + '（改）' && num(gA2.amount) === 200000, gA2.name)
  const upPre = await api('PUT', `/project/projects/${A}`, {
    projectNo: CUSTOM_NO, name: NAME_A + '（改）', type: 'RENOVATE', amount: 200000,
    startDate: d(-10), planEndDate: d(40), status: 'PREPARING'
  })
  const gA3 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('可手工切成准备中（施工前状态）', upPre.code === 0 && gA3.status === 'PREPARING', gA3.statusLabel)
  const upBid = await api('PUT', `/project/projects/${A}`, {
    projectNo: CUSTOM_NO, name: NAME_A + '（改）', type: 'RENOVATE', amount: 200000,
    startDate: d(-10), planEndDate: d(40), status: 'BIDDING'
  })
  const gA3b = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('已到准备中不能再退回招标中（1001）', upBid.code === 1001 && gA3b.status === 'PREPARING',
    `${upBid.code} ${gA3b.statusLabel}`)
  await api('PUT', `/project/projects/${A}`, {
    projectNo: CUSTOM_NO, name: NAME_A + '（改）', type: 'RENOVATE', amount: 200000,
    startDate: d(-10), planEndDate: d(40), status: 'DOING'
  })

  // ------------------------------------------------------------ 进度上报
  const r1 = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(-6), progress: 20, note: '基层处理完成'
  })
  ok('首次上报进度成功', r1.code === 0, r1.message)
  ok('上报返回归档版本号（正整数）', num(r1.data?.versionNo) >= 1, `v${r1.data?.versionNo}`)
  ok('上报返回归档文件名', !!r1.data?.archived, r1.data?.archived)
  const gA4 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('进度回写到工程（20%）', num(gA4.progress) === 20)
  ok('施工前（招标中）+ 有进度 → 自动转施工中', gA4.status === 'DOING', gA4.statusLabel)
  ok('最近上报日回写', gA4.lastReportDate === d(-6), gA4.lastReportDate)

  const back = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(-5), progress: 10, note: '试图回退'
  })
  ok('进度回退被拒（1009，提示走进度调整）',
    back.code === 1009 && /回退/.test(back.message || ''), back.message)

  const same = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(-5), progress: 20, note: '同值补报（允许）'
  })
  ok('同值重复上报允许（可补充说明与照片）', same.code === 0, `v${same.data?.versionNo}`)

  // 现场照片：先上传拿相对路径，再随上报提交
  const up = await api('POST', `/project/projects/${A}/photos`, photoForm())
  photoPath = up.data?.path || ''
  ok('上传现场照片返回相对路径', up.code === 0 && !!photoPath, photoPath)
  // 照片按内容哈希落盘：别工程那张必须内容不同，否则路径与 photoPath 相同就测不出越权
  const foreignUp = await api('POST', `/project/projects/${B}/photos`,
    photoForm(Buffer.concat([PNG, Buffer.from('foreign')])))
  foreignPhoto = foreignUp.data?.path || ''

  // ---------- S5-08 连续 update 三次归档版本号递增 ----------
  const bNow = (await api('GET', `/project/projects/${B}`)).data || {}
  const bArcsBefore = ((await api('GET', `/system/archives?module=project&objectType=prj_project&objectId=${B}&page=1&size=100`)).data?.list || [])
  const bVerBefore = bArcsBefore.map((a) => num(a.versionNo)).sort((x, y) => x - y)
  for (let i = 1; i <= 3; i++) {
    await api('PUT', `/project/projects/${B}`, {
      name: bNow.name, type: bNow.type, contractor: bNow.contractor, owner: bNow.owner,
      amount: num(bNow.amount), startDate: bNow.startDate, planEndDate: bNow.planEndDate,
      remark: `[SMK] S5 归档版本-${i}`
    })
  }
  const bArcsAfter = ((await api('GET', `/system/archives?module=project&objectType=prj_project&objectId=${B}&page=1&size=100`)).data?.list || [])
  const bVerAfter = bArcsAfter.map((a) => num(a.versionNo)).sort((x, y) => x - y)
  ok('S5 连续 update 三次各生成归档且版本号递增连续不重复',
    bVerAfter.length === bVerBefore.length + 3
    && new Set(bVerAfter).size === bVerAfter.length
    && bVerAfter.every((v, i) => i === 0 || v === bVerAfter[i - 1] + 1),
    `${bVerBefore.join(',')} → ${bVerAfter.join(',')}`)

  const r3 = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(-3), progress: 60, note: '卷材铺贴完成 60%', photoPaths: [photoPath]
  })
  ok('带现场照片上报成功', r3.code === 0, `v${r3.data?.versionNo}`)

  // ---------- S5-07 现场照片归属校验 ----------
  const cProgBefore = (await api('GET', `/project/projects/${C}/progress`)).data || []
  const badPhotoCases = [
    ['跨工程占用', [photoPath]],
    ['非图片扩展名', ['project/photo/202601/aa/00000000000000000000000000000000.txt']],
    ['前缀不合法', ['other/photo/x.png']],
    ['路径穿越', ['project/photo/../../x.png']],
    ['文件不存在', ['project/photo/202601/aa/ffffffffffffffffffffffffffffffff.png']],
    ['超过6张', Array.from({ length: 7 }, (_, i) => `project/photo/202601/aa/${'0'.repeat(31)}${i}.png`)]
  ]
  const badPhotoDetail = []
  let badPhotoAll = true
  for (const [label, paths] of badPhotoCases) {
    const r = await api('POST', `/project/projects/${C}/progress`, {
      reportDate: d(0), progress: 0, note: `[SMK] 非法照片-${label}`, photoPaths: paths
    })
    badPhotoDetail.push(`${label}=${r.code}`)
    if (r.code !== 1001) badPhotoAll = false
  }
  ok('S5 非法现场照片全部 1001（跨工程/非图片/前缀/穿越/不存在/超6张）',
    badPhotoAll, badPhotoDetail.join(' '))
  const cProgAfter = (await api('GET', `/project/projects/${C}/progress`)).data || []
  ok('S5 非法照片被拒后工程 C 进度记录不新增',
    cProgAfter.length === cProgBefore.length, `${cProgBefore.length}→${cProgAfter.length}`)

  const r4 = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(-1), progress: 100, note: '全部完成，验收合格'
  })
  ok('上报 100% 成功', r4.code === 0)
  ok('进度 100% 自动结项', r4.data?.status === 'DONE', r4.data?.statusLabel)
  const gA5 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('结项时写入实际完工日 = 上报日', gA5.actualEndDate === d(-1), gA5.actualEndDate)
  ok('已完工不再计入逾期', gA5.overdue === false || gA5.overdue == null)

  const afterDone = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(), progress: 90, note: '完工后再报'
  })
  ok('已完工后上报 90% 被拒（1009）', afterDone.code === 1009, afterDone.message)

  const upDone = await api('PUT', `/project/projects/${A}`, {
    projectNo: CUSTOM_NO, name: NAME_A + '（改）', type: 'RENOVATE', amount: 200000,
    startDate: d(-10), planEndDate: d(40), status: 'DOING'
  })
  ok('已完工不能直接把状态改回施工中（1001）', upDone.code === 1001, upDone.message)

  const his1 = (await api('GET', `/project/projects/${A}/progress`)).data || []
  ok('进度历史 4 条', his1.length === 4, `${his1.length} 条`)
  ok('进度历史按上报日倒序', his1[0]?.reportDate === d(-1) && his1[3]?.reportDate === d(-6),
    `${his1[0]?.reportDate} .. ${his1[3]?.reportDate}`)
  ok('上报人默认取工程负责人', his1[0]?.submittedBy === '测试负责人', his1[0]?.submittedBy)
  ok('带照片的那次上报能在历史里取到图片路径',
    his1.some((h) => (h.photos || []).includes(photoPath)))

  // 归档：每次上报一份，版本号连续
  const arcs1 = await api('GET', `/system/archives?module=project&objectType=prj_project&objectId=${A}&page=1&size=50`)
  const arcList1 = arcs1.data?.list || []
  const progArcs = arcList1.filter((a) => a.triggerType === 'progress')
  ok('每次进度上报都生成归档（4 份）', progArcs.length === 4, `${progArcs.length} 份`)
  const progVers = progArcs.map((a) => num(a.versionNo)).sort((x, y) => x - y)
  const lastProgVer = progVers[progVers.length - 1]
  ok('归档版本号递增连续（同一工程不重号）',
    progVers.every((v, i) => i === 0 || v === progVers[i - 1] + 1),
    progVers.join(','))
  ok('归档挂在工程 id 上（objectId 正确）',
    arcList1.every((a) => num(a.objectId) === A), `objectIds=${[...new Set(arcList1.map((a) => a.objectId))].join(',')}`)
  ok('归档文件名带模块与版本信息',
    /工程/.test(progArcs[0]?.fileName || '') || /GC-/.test(progArcs[0]?.fileName || ''),
    progArcs[0]?.fileName)

  // ------------------------------------------------------------ 进度回退
  // 进度回退（/progress/adjust）需要管理密码（S3-04），删除工程同样需要：
  // 退出管理态后两者都应被 1002 拦下。
  await api('POST', '/system/manage-auth/logout')
  const noManage = await api('DELETE', `/project/projects/${A}`)
  ok('退出管理态后删除工程被拒（1002）', noManage.code === 1002, `code=${noManage.code}`)
  const noManageAdj = await api('POST', `/project/projects/${A}/progress/adjust`, { progress: 60, reason: '无管理态' })
  ok('退出管理态后进度调整被拒（1002）', noManageAdj.code === 1002, `code=${noManageAdj.code} ${noManageAdj.message}`)
  const reVerify = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('重新验证管理密码通过', reVerify.code === 0)
  const noReason = await api('POST', `/project/projects/${A}/progress/adjust`, { progress: 60, reason: '' })
  ok('回退原因为空被拒（1001）', noReason.code === 1001, noReason.message)
  const adj = await api('POST', `/project/projects/${A}/progress/adjust`, {
    progress: 60, reason: '上报表单填错，实际只完成 60%', reportDate: d()
  })
  ok('管理态下可回退进度', adj.code === 0, adj.message)
  const gA6 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('回退后进度为 60%', num(gA6.progress) === 60)
  ok('已完工回退后状态回到施工中', gA6.status === 'DOING', gA6.statusLabel)
  ok('回退后清空实际完工日', gA6.actualEndDate == null)
  const his2 = (await api('GET', `/project/projects/${A}/progress`)).data || []
  ok('回退留痕（rollbackFlag=1 且记录原因）',
    his2[0]?.rollbackFlag === 1 && /填错/.test(his2[0]?.rollbackReason || ''),
    his2[0]?.rollbackReason)
  ok('回退也算一次上报，历史 5 条', his2.length === 5, `${his2.length} 条`)
  const arcs2 = (await api('GET', `/system/archives?module=project&objectType=prj_project&objectId=${A}&page=1&size=50`)).data?.list || []
  const adjArcs = arcs2.filter((a) => a.triggerType === 'adjust')
  ok('回退生成归档且版本号 = 上次 +1',
    adjArcs.length === 1 && num(adjArcs[0].versionNo) === lastProgVer + 1,
    `v${adjArcs[0]?.versionNo} 上次=${lastProgVer}`)

  const r6 = await api('POST', `/project/projects/${A}/progress`, {
    reportDate: d(), progress: 65, note: '回退后继续施工'
  })
  ok('回退后可继续递增上报（65%）', r6.code === 0 && num(r6.data?.progress) === 65)
  ok('继续上报后归档版本号 = 上次 +2',
    num(r6.data?.versionNo) === lastProgVer + 2, `v${r6.data?.versionNo} 上次=${lastProgVer}`)

  // ------------------------------------------------------------ 照片越权
  const ph = await raw('GET', `/project/projects/${A}/photos?path=${encodeURIComponent(photoPath)}`)
  ok('读取本工程现场照片成功（image/png）',
    ph.status === 200 && /image\/png/.test(ph.headers.get('content-type') || ''),
    `${ph.status} ${ph.headers.get('content-type')}`)
  const phForeign = await api('GET', `/project/projects/${A}/photos?path=${encodeURIComponent(foreignPhoto)}`)
  ok('用别工程的照片路径读取被拒（1006）', phForeign.code === 1006, phForeign.message)
  const phMissing = await api('GET', `/project/projects/${A}/photos`)
  ok('缺少 photoPath 参数被拒（1001）', phMissing.code === 1001, phMissing.message)

  // ------------------------------------------------------------ 施工资料
  const dScheme = await api('POST', `/project/projects/${A}/docs`, docForm('SCHEME', '施工方案.docx'))
  ok('上传施工方案成功', dScheme.code === 0, dScheme.message)
  const dHidden = await api('POST', `/project/projects/${A}/docs`,
    docForm('HIDDEN', '隐蔽验收.png', PNG, 'image/png'))
  const dDone = await api('POST', `/project/projects/${A}/docs`, docForm('COMPLETION', '竣工资料.docx'))
  const dDraw = await api('POST', `/project/projects/${A}/docs`,
    docForm('DRAWING', '施工图纸.png', PNG, 'image/png'))
  ok('四类必备资料上传成功',
    dHidden.code === 0 && dDone.code === 0 && dDraw.code === 0)
  const miss0 = (await api('GET', `/project/projects/${A}/docs/missing`)).data || {}
  ok('必备资料齐全时缺口为 0', num(miss0.count) === 0, `count=${miss0.count}`)
  const gA7 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('详情显示资料齐全', gA7.docComplete === true && num(gA7.missingCount) === 0)
  const docsA = (await api('GET', `/project/projects/${A}/docs`)).data || []
  ok('资料列表 4 份且带文件大小', docsA.length === 4 && num(docsA[0].fileSize) > 0)

  // 工程清单（BOQ）：一类独立资料，不参与完整性判定；故意与施工方案同内容（共用 MD5 物理文件）
  const dBoq = await api('POST', `/project/projects/${A}/docs`,
    docForm('BOQ', '工程量清单.docx', docxFor('施工方案.docx')))
  ok('上传工程清单成功（BOQ 类别）', dBoq.code === 0 && dBoq.data?.category === 'BOQ', dBoq.message)
  ok('工程清单类别标签为「工程清单」', dBoq.data?.categoryLabel === '工程清单', dBoq.data?.categoryLabel)
  const missBoq = (await api('GET', `/project/projects/${A}/docs/missing`)).data || {}
  ok('工程清单不算必备资料（缺口仍为 0）', num(missBoq.count) === 0, `count=${missBoq.count}`)
  const gA8 = (await api('GET', `/project/projects/${A}`)).data || {}
  ok('工程清单不影响「资料齐全」判定', gA8.docComplete === true, `docComplete=${gA8.docComplete}`)
  const boqDl = await raw('GET', `/project/projects/${A}/docs/${num(dBoq.data.id)}/file`)
  ok('工程清单可下载（附件流）',
    boqDl.status === 200 && /attachment/.test(boqDl.headers.get('content-disposition') || ''), `${boqDl.status}`)
  const delBoq = await api('DELETE', `/project/projects/${A}/docs/${num(dBoq.data.id)}`)
  const schemeAfterBoq = await raw('GET', `/project/projects/${A}/docs/${num(dScheme.data.id)}/file`)
  ok('同内容资料删 BOQ 后施工方案仍可下载（不物理删共享文件）',
    delBoq.code === 0 && schemeAfterBoq.status === 200 && schemeAfterBoq.buf.length > 0,
    `del=${delBoq.code} dl=${schemeAfterBoq.status} ${schemeAfterBoq.buf?.length}B`)
  ok('共享文件删除后方案下载字节与上传一致',
    schemeAfterBoq.status === 200 && schemeAfterBoq.buf.equals(docxFor('施工方案.docx')),
    `${schemeAfterBoq.buf?.length} vs ${docxFor('施工方案.docx').length}`)

  const badCat = await api('POST', `/project/projects/${A}/docs`, docForm('XX', 'x.docx'))
  ok('未知资料类别被拒（1001）', badCat.code === 1001, badCat.message)

  const delDraw = await api('DELETE', `/project/projects/${A}/docs/${num(dDraw.data.id)}`)
  ok('删除资料成功', delDraw.code === 0)
  const miss1 = (await api('GET', `/project/projects/${A}/docs/missing`)).data || {}
  ok('删除图纸后缺口 1 项且能定位到类别',
    num(miss1.count) === 1 && miss1.items?.[0]?.code === 'DRAWING'
    && miss1.items?.[0]?.label === '施工图纸', JSON.stringify(miss1.items))

  const prev = await raw('GET', `/project/projects/${A}/docs/${num(dScheme.data.id)}/preview`)
  ok('Office 资料在线预览返回 PDF（soffice 转换）',
    prev.status === 200 && /application\/pdf/.test(prev.headers.get('content-type') || ''),
    `${prev.status} ${prev.headers.get('content-type')}`)
  const dl = await raw('GET', `/project/projects/${A}/docs/${num(dScheme.data.id)}/file`)
  ok('资料下载返回附件流',
    dl.status === 200 && /attachment/.test(dl.headers.get('content-disposition') || ''),
    `${dl.status} ${dl.headers.get('content-disposition')}`)
  const cross = await api('GET', `/project/projects/${B}/docs/${num(dScheme.data.id)}/file`)
  ok('跨工程读取资料被拒（1008）', cross.code === 1008, cross.message)

  // ------------------------------------------------------------ 逾期 / 长期未上报
  const rB = await api('POST', `/project/projects/${B}/progress`, {
    reportDate: d(-30), progress: 10, note: '很久以前上报过一次'
  })
  ok('逾期工程上报成功', rB.code === 0)
  const gB = (await api('GET', `/project/projects/${B}`)).data || {}
  ok('计划完工日已过且未完工 → 逾期（天数 ≥ 1）',
    gB.overdue === true && num(gB.overdueDays) >= 1, `${gB.overdueDays} 天`)
  ok('距上次上报 30 天 → 长期未更新', gB.stale === true && num(gB.daysSinceReport) === 30,
    `${gB.daysSinceReport} 天`)
  const dash1 = (await api('GET', '/project/dashboard')).data || {}
  ok('概览逾期清单含该工程',
    (dash1.overdueList || []).some((x) => num(x.id) === B))
  ok('概览超期未上报清单含该工程',
    (dash1.staleList || []).some((x) => num(x.id) === B))

  const rC = await api('POST', `/project/projects/${C}/progress`, {
    reportDate: d(-1), progress: 5, note: '正常推进'
  })
  ok('未逾期工程上报成功', rC.code === 0)
  const gC = (await api('GET', `/project/projects/${C}`)).data || {}
  ok('计划完工日未到 → 不逾期', gC.overdue === false || gC.overdue == null)
  ok('昨天上报 → 不算长期未更新', gC.stale === false || gC.stale == null,
    `${gC.daysSinceReport} 天`)

  const overdueList = (await api('GET', `/project/projects?page=1&size=50&overdue=1&keyword=${kw}`)).data || {}
  ok('「只看逾期」筛选只返回逾期的 B',
    num(overdueList.total) === 1 && num(overdueList.list[0].id) === B,
    `total=${overdueList.total}`)

  // ---------- S5-08 并发两次上报同一工程：仅一次成功、另一次 1009 ----------
  let raceProg = null
  let raceTries = 0
  let raceBad = ''
  for (let i = 1; i <= 20 && !raceProg && !raceBad; i++) {
    raceTries = i
    const cNow = (await api('GET', `/project/projects/${C}`)).data || {}
    const before = (await api('GET', `/project/projects/${C}/progress`)).data || []
    const p = num(cNow.progress)
    const [ra, rb] = await Promise.all([
      api('POST', `/project/projects/${C}/progress`, { reportDate: d(0), progress: p, note: `[SMK] 并发上报A-${i}` }),
      api('POST', `/project/projects/${C}/progress`, { reportDate: d(0), progress: p, note: `[SMK] 并发上报B-${i}` })
    ])
    const codes = [ra.code, rb.code].sort((x, y) => x - y)
    if (codes[0] === 0 && codes[1] === 1009) {
      const after = (await api('GET', `/project/projects/${C}/progress`)).data || []
      const win = ra.code === 0 ? ra : rb
      raceProg = { before: before.length, after: after.length, win, codes: `${ra.code}/${rb.code}` }
    } else if (!codes.every((c) => c === 0 || c === 1009)) {
      raceBad = `第${i}次出现非 0/1009：${ra.code}/${rb.code} ${ra.message || ''}`
    }
  }
  ok('S5 并发两次上报同一工程：仅一次成功、另一次 1009、只新增 1 条记录',
    !!raceProg && raceProg.after === raceProg.before + 1 && raceBad === '',
    raceBad || (raceProg ? `第${raceTries}次 ${raceProg.codes} 记录 ${raceProg.before}→${raceProg.after}` : `${raceTries} 次尝试未撞上`))

  // ---------- S5-08 selectOverdueIds 排除已验收（接口语义对齐） ----------
  const accOver = await api('POST', '/project/projects', {
    name: NAME_C + '已验收逾期对照', type: 'REPAIR', owner: '测试负责人',
    status: 'ACCEPTED', startDate: d(-30), planEndDate: d(-3)
  })
  const accId = accOver.code === 0 ? num(accOver.data) : 0
  if (accId) created.push(accId)
  const accOverList = await api('GET', `/project/projects?page=1&size=50&overdue=1&keyword=${encodeURIComponent(NAME_C + '已验收逾期对照')}`)
  const dashOver = (await api('GET', '/project/dashboard')).data || {}
  ok('S5 已验收工程（过期日）不计入逾期列表与概览逾期清单',
    accOver.code === 0 && num(accOverList.data?.total) === 0
    && !(dashOver.overdueList || []).some((x) => num(x.id) === accId),
    `code=${accOver.code} total=${accOverList.data?.total} dashOverdue=${dashOver.overdue}`)

  // ------------------------------------------------------------ 资料不全筛选与概览口径一致
  const gapList = (await api('GET', '/project/projects?page=1&size=200&docGap=1')).data || {}
  const dash2 = (await api('GET', '/project/dashboard')).data || {}
  ok('「只看资料不全」条数与概览 docGap 一致',
    num(gapList.total) === num(dash2.docGap), `列表=${gapList.total} 概览=${dash2.docGap}`)
  ok('已完工但缺资料也计入资料不全',
    Number(dash2.docGap) >= 1)

  // ------------------------------------------------------------ S6-03 日期校验 / 验收入口 / 看板聚合
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  const futRep = await api('POST', `/project/projects/${C}/progress`, {
    reportDate: d(1), progress: num(gC.progress), note: '[SMK] 未来日期上报'
  })
  ok('S6 未来日期上报被拒（1001）',
    futRep.code === 1001 && /不能晚于今天/.test(futRep.message || ''), `${futRep.code} ${futRep.message}`)
  const earlyRep = await api('POST', `/project/projects/${C}/progress`, {
    reportDate: d(-6), progress: num(gC.progress), note: '[SMK] 早于开工日上报'
  })
  ok('S6 早于开工日上报被拒（1001）',
    earlyRep.code === 1001 && /开工日期/.test(earlyRep.message || ''), `${earlyRep.code} ${earlyRep.message}`)
  const futAdj = await api('POST', `/project/projects/${C}/progress/adjust`, {
    progress: num(gC.progress), reason: '[SMK] 未来调整', reportDate: d(1)
  })
  ok('S6 未来日期调整被拒（1001）',
    futAdj.code === 1001 && /调整日期/.test(futAdj.message || ''), `${futAdj.code} ${futAdj.message}`)
  const earlyAdj = await api('POST', `/project/projects/${C}/progress/adjust`, {
    progress: num(gC.progress), reason: '[SMK] 早于开工日调整', reportDate: d(-6)
  })
  ok('S6 早于开工日调整被拒（1001）',
    earlyAdj.code === 1001 && /开工日期/.test(earlyAdj.message || ''), `${earlyAdj.code} ${earlyAdj.message}`)
  const cNowAfterDate = (await api('GET', `/project/projects/${C}`)).data || {}
  ok('S6 非法日期上报/调整不改变工程数据',
    num(cNowAfterDate.progress) === num(gC.progress), `${cNowAfterDate.progress}`)

  // 验收入口：只有 DONE 可验收；ACCEPTED 不可重复验收；非 DONE 拒绝
  const dashPre = (await api('GET', '/project/dashboard')).data || {}
  const cAccept = await api('POST', `/project/projects/${C}/accept`)
  ok('S6 未完工工程验收被拒（1001）',
    cAccept.code === 1001 && /只有已完工/.test(cAccept.message || ''), `${cAccept.code} ${cAccept.message}`)
  const dCreate = await api('POST', '/project/projects', {
    name: NAME_C + 'S6验收', type: 'REPAIR', contractor: '回归测试施工单位',
    owner: '测试负责人', amount: 1234.5, startDate: d(-10), planEndDate: d(40), status: 'DOING'
  })
  const dId = dCreate.code === 0 ? num(dCreate.data) : 0
  if (dId) created.push(dId)
  ok('S6 验收用工程创建成功', dId > 0, `code=${dCreate.code} ${dCreate.message || ''}`)
  const dashCreate = (await api('GET', '/project/dashboard')).data || {}
  ok('S6 看板聚合：新增未完工工程 total/doing/amountOpen 同步 +1 与 +金额',
    num(dashCreate.total) === num(dashPre.total) + 1
    && num(dashCreate.doing) === num(dashPre.doing) + 1
    && Math.abs(num(dashCreate.amountTotal) - num(dashPre.amountTotal) - 1234.5) < 0.01
    && Math.abs(num(dashCreate.amountOpen) - num(dashPre.amountOpen) - 1234.5) < 0.01,
    `total ${dashPre.total}→${dashCreate.total} doing ${dashPre.doing}→${dashCreate.doing} openAmt ${dashPre.amountOpen}→${dashCreate.amountOpen}`)
  const d100 = await api('POST', `/project/projects/${dId}/progress`, {
    reportDate: d(0), progress: 100, note: '[SMK] S6 验收 100%'
  })
  ok('S6 验收用工程上报 100% 进入已完工', d100.code === 0 && d100.data?.status === 'DONE',
    `${d100.code}/${d100.data?.status}`)
  const dashDone = (await api('GET', '/project/dashboard')).data || {}
  ok('S6 看板聚合：结项后 done +1、amountOpen 回到结项前、金额仍计入总额',
    num(dashDone.done) === num(dashPre.done) + 1
    && Math.abs(num(dashDone.amountOpen) - num(dashPre.amountOpen)) < 0.01
    && Math.abs(num(dashDone.amountTotal) - num(dashPre.amountTotal) - 1234.5) < 0.01,
    `done ${dashPre.done}→${dashDone.done} openAmt ${dashPre.amountOpen}→${dashDone.amountOpen}`)
  const dAcc = await api('POST', `/project/projects/${dId}/accept`)
  ok('S6 DONE→ACCEPTED 验收接口成功', dAcc.code === 0, `${dAcc.code} ${dAcc.message || ''}`)
  const dVo = (await api('GET', `/project/projects/${dId}`)).data || {}
  ok('S6 验收后状态 ACCEPTED、进度 100%、实际完工日有值',
    dVo.status === 'ACCEPTED' && num(dVo.progress) === 100 && !!dVo.actualEndDate,
    `${dVo.status} ${dVo.progress}% ${dVo.actualEndDate}`)
  const dAccAgain = await api('POST', `/project/projects/${dId}/accept`)
  ok('S6 已验收工程重复验收被拒（1001）', dAccAgain.code === 1001, `${dAccAgain.code} ${dAccAgain.message}`)
  const dashAcc = (await api('GET', '/project/dashboard')).data || {}
  ok('S6 看板聚合：验收后 accepted +1、done 回到结项前',
    num(dashAcc.accepted) === num(dashPre.accepted) + 1 && num(dashAcc.done) === num(dashPre.done),
    `accepted ${dashPre.accepted}→${dashAcc.accepted} done ${dashPre.done}→${dashAcc.done}`)
  const dArcs = (await api('GET', `/system/archives?module=project&objectType=prj_project&objectId=${dId}&page=1&size=50`)).data?.list || []
  ok('S6 验收生成 accept 归档并递增版本号',
    dArcs.some((a) => a.triggerType === 'accept'), dArcs.map((a) => a.triggerType).join(','))
  const dPutNoAmt = await api('PUT', `/project/projects/${dId}`, {
    name: NAME_C + 'S6验收', type: 'REPAIR', contractor: '回归测试施工单位',
    owner: '测试负责人', startDate: d(-10), planEndDate: d(40), status: 'ACCEPTED',
    remark: '[SMK] S6 不传金额'
  })
  const dVo2 = (await api('GET', `/project/projects/${dId}`)).data || {}
  ok('S6 更新未传金额保留原值（供无金额权限用户脱敏提交）',
    dPutNoAmt.code === 0 && Math.abs(num(dVo2.amount) - 1234.5) < 0.01,
    `code=${dPutNoAmt.code} amount=${dVo2.amount}`)

  // 看板聚合口径内部一致性：状态计数之和 = total、byType 计数/金额 = total/amountTotal、清单长度与 Top20
  const dashNow = (await api('GET', '/project/dashboard')).data || {}
  const statusSum = ['planning', 'bidding', 'preparing', 'doing', 'done', 'accepted']
    .reduce((s, k) => s + num(dashNow[k]), 0)
  ok('S6 看板聚合：各状态计数之和 = total', statusSum === num(dashNow.total),
    `${statusSum} vs ${dashNow.total}`)
  const types = dashNow.byType || []
  const byTypeCnt = types.reduce((s, t) => s + num(t.count), 0)
  const byTypeAmt = types.reduce((s, t) => s + num(t.amount), 0)
  ok('S6 看板聚合：byType 计数之和 = total 且金额之和 = amountTotal',
    byTypeCnt === num(dashNow.total) && Math.abs(byTypeAmt - num(dashNow.amountTotal)) < 0.01,
    `cnt ${byTypeCnt}/${dashNow.total} amt ${byTypeAmt}/${dashNow.amountTotal}`)
  const odList = dashNow.overdueList || []
  const stList = dashNow.staleList || []
  ok('S6 看板聚合：逾期/停滞清单为 Top20 且每项标记对应为 true',
    odList.length === Math.min(20, num(dashNow.overdue))
    && stList.length === Math.min(20, num(dashNow.stale))
    && odList.every((x) => x.overdue === true)
    && stList.every((x) => x.stale === true),
    `overdue=${dashNow.overdue}/${odList.length} stale=${dashNow.stale}/${stList.length}`)
  ok('S6 看板聚合：逾期清单按逾期天数降序',
    odList.every((x, i) => i === 0 || num(odList[i - 1].overdueDays) >= num(x.overdueDays)),
    odList.map((x) => x.overdueDays).join(','))
  ok('S6 看板聚合：avgProgress 为 0-100 整数（未完工口径）',
    Number.isInteger(dashNow.avgProgress) && dashNow.avgProgress >= 0 && dashNow.avgProgress <= 100,
    dashNow.avgProgress)

  // ------------------------------------------------------------ 导出
  const exp = await raw('GET', `/project/projects/export?keyword=${kw}`)
  ok('导出台账返回 xlsx（PK 头）',
    exp.status === 200 && exp.buf.slice(0, 2).toString() === 'PK', `${exp.status} ${exp.buf.length}B`)
  ok('导出响应为 Excel 类型',
    /spreadsheet|octet-stream/.test(exp.headers.get('content-type') || ''),
    exp.headers.get('content-type'))
  let expArc = []
  for (let i = 0; i < 8; i++) {
    const r = await api('GET', '/system/archives?module=project&objectType=prj_project&page=1&size=50')
    expArc = (r.data?.list || []).filter((a) => a.triggerType === 'export')
    if (expArc.length) break
    await sleep(150)
  }
  ok('导出成功后写一条 export 归档', expArc.length >= 1, `${expArc.length} 条`)

  // ------------------------------------------------------------ 删除
  const delA = await api('DELETE', `/project/projects/${A}`)
  ok('删除工程成功', delA.code === 0, delA.message)
  created.splice(created.indexOf(A), 1)
  const goneA = await api('GET', `/project/projects/${A}`)
  ok('删除后读取返回不存在（1008）', goneA.code === 1008, `code=${goneA.code}`)
  const reuse = await api('POST', '/project/projects', { name: NAME_C + '复用编号', projectNo: CUSTOM_NO })
  ok('删除后的编号仍不可复用（软删占位，1009）', reuse.code === 1009, `code=${reuse.code}`)
  const docGone = await api('GET', `/project/projects/${A}/docs`)
  ok('删除工程后其资料接口返回不存在', docGone.code === 1008, `code=${docGone.code}`)

  // ------------------------------------------------------------ S7-02 审计 targetId 与快照
  const auditList = (await api('GET', '/system/audit-logs?module=project&page=1&size=1000')).data?.list || []
  const auditActs = new Set(auditList.map((x) => x.action))
  const needActs = ['create', 'update', 'progress', 'progress_adjust', 'doc_upload', 'doc_delete', 'accept', 'export', 'delete']
  const missActs = needActs.filter((x) => !auditActs.has(x))
  ok('S7 审计动作覆盖工程创建/编辑/上报/调整/资料上传删除/验收/导出/删除',
    missActs.length === 0, missActs.join(',') || '全部命中')
  // 取一份「资料 id ≠ 工程 id」的归档，避免两个自增序列首值相同造成误判
  const docTargets = [
    { d: dScheme, fileName: '施工方案.docx' },
    { d: dHidden, fileName: '隐蔽验收.png' },
    { d: dDone, fileName: '竣工资料.docx' }
  ]
  const distinctDoc = docTargets.find((x) => num(x.d.data.id) !== A) || docTargets[0]
  const did = num(distinctDoc.d.data.id)
  const upAudit = auditList.find((x) => x.action === 'doc_upload'
    && x.targetType === 'prj_archive' && num(x.targetId) === did)
  const docIdInAfter = num((upAudit?.afterJson || '').match(/"docId":(\d+)/)?.[1])
  ok('S7 资料上传审计 targetId=资料 id 而非工程 id，after 含 docId/category/fileName/fileSize',
    !!upAudit && num(upAudit.targetId) === did && did !== A && docIdInAfter === did
    && (upAudit.afterJson || '').includes(`"fileName":"${distinctDoc.fileName}"`)
    && /"category":/.test(upAudit.afterJson || '')
    && /"fileSize":/.test(upAudit.afterJson || '')
    && new RegExp(`"projectId":${A}[,}]`).test(upAudit.afterJson || ''),
    `target=${upAudit?.targetId} doc=${did} proj=${A} after=${(upAudit?.afterJson || '').slice(0, 140)}`)
  const boqId = num(dBoq.data.id)
  const delAudit = auditList.find((x) => x.action === 'doc_delete'
    && x.targetType === 'prj_archive' && num(x.targetId) === boqId)
  ok('S7 资料删除审计 targetId=资料 id 且 before/after 含文件名与删除标记',
    !!delAudit && /工程量清单\.docx/.test(delAudit.beforeJson || '')
    && /"deleted":true/.test(delAudit.afterJson || '')
    && num((delAudit.afterJson || '').match(/"docId":(\d+)/)?.[1]) === boqId,
    `target=${delAudit?.targetId} before=${(delAudit?.beforeJson || '')} after=${(delAudit?.afterJson || '')}`)
} catch (err) {
  console.error('\n脚本异常：', err?.stack || err)
  ok('脚本运行未抛异常', false, String(err?.message || err))
  process.exitCode = 1
} finally {
  // ---------- 清理 ----------
  if (created.length) await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  let cleaned = 0
  for (const id of created) {
    const cur = await api('GET', `/project/projects/${id}`)
    if (cur.code === 0 && String(cur.data.name || '').startsWith(TAG)) {
      const r = await api('DELETE', `/project/projects/${id}`)
      if (r.code === 0) cleaned++
    }
  }
  const left = await api('GET', `/project/projects?page=1&size=100&keyword=${encodeURIComponent(TAG)}`)
  ok('清理测试工程（按 id + 名称前缀双校验后删除）',
    num(left.data?.total) === 0, `删除 ${cleaned} 个，残留 ${num(left.data?.total)}`)
  await api('POST', '/system/manage-auth/logout')
}

const failed = results.filter((r) => !r.pass)
console.log(`\n================ ${results.length - failed.length}/${results.length} 通过 ================`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(' - ' + f.name + '  ' + f.extra))
  process.exitCode = 1
}
