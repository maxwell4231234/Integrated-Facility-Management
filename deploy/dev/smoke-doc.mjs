// 文件管理模块（原作业文件）接口回归脚本
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-doc.mjs
// 可用环境变量覆盖：
//   PM_API          默认 http://127.0.0.1:18183/api —— 脚本会建文件、传版本、发布，别指向正式库
//   PM_USER / PM_PWD          默认 admin / Admin@123
//   PM_MANAGE_PWD             默认 Manage@123
//
// 自建自清：测试文件编号统一 ZY-SMK-yyyyMMdd-HHmmss-*，结束按 id 删除（连带版本与磁盘文件）。
//
// 注意：全局 default-property-inclusion: non_null，null 字段不会出现在 JSON 里，
// 断言统一用 `== null`（同时覆盖 null 与 undefined）。

const BASE = process.env.PM_API || 'http://127.0.0.1:18183/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const created = []
const createdFolders = []
const createdCategories = []
const num = (v) => Number(v)
const short = (o) => {
  try {
    const s = typeof o === 'string' ? o : JSON.stringify(o)
    return s && s.length > 300 ? s.slice(0, 300) + '…' : s
  } catch (e) {
    return String(o)
  }
}

function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}

const pad = (n) => String(n).padStart(2, '0')
const now = new Date()
const stamp = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}-${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
const NO_A = `ZY-SMK-${stamp}-A`
const NO_B = `ZY-SMK-${stamp}-B`
const NO_C = `ZY-SMK-${stamp}-C`
const NAME_A = `[SMK] 作业文件回归A-${stamp}`
const NAME_B = `[SMK] 作业文件回归B-${stamp}`
const NAME_C = `[SMK] 作业文件回归C-${stamp}`

async function request(method, path, body, opts = {}) {
  const headers = {}
  if (opts.auth !== false) headers.Authorization = `Bearer ${TOKEN}`
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (opts.raw) return { status: r.status, headers: r.headers, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
const api = (m, p, b) => request(m, p, b)
const raw = (m, p, b) => request(m, p, b, { raw: true })

// ---------------------------------------------------------------- 素材

const CRC_TABLE = (() => {
  const t = new Int32Array(256)
  for (let n = 0; n < 256; n++) {
    let c = n
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    t[n] = c
  }
  return t
})()
const crc32 = (buf) => {
  let c = -1
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8)
  return (c ^ -1) >>> 0
}

function zipStore(entries) {
  const locals = []
  const centrals = []
  let offset = 0
  for (const [name, content] of entries) {
    const nameBuf = Buffer.from(name, 'utf8')
    const data = Buffer.from(content, 'utf8')
    const crc = crc32(data)
    const local = Buffer.alloc(30)
    local.writeUInt32LE(0x04034b50, 0)
    local.writeUInt16LE(20, 4)
    local.writeUInt16LE(0x0800, 6)
    local.writeUInt32LE(crc, 14)
    local.writeUInt32LE(data.length, 18)
    local.writeUInt32LE(data.length, 22)
    local.writeUInt16LE(nameBuf.length, 26)
    locals.push(local, nameBuf, data)
    const central = Buffer.alloc(46)
    central.writeUInt32LE(0x02014b50, 0)
    central.writeUInt16LE(20, 4)
    central.writeUInt16LE(20, 6)
    central.writeUInt16LE(0x0800, 8)
    central.writeUInt32LE(crc, 16)
    central.writeUInt32LE(data.length, 20)
    central.writeUInt32LE(data.length, 24)
    central.writeUInt16LE(nameBuf.length, 28)
    central.writeUInt32LE(offset, 42)
    centrals.push(central, nameBuf)
    offset += local.length + nameBuf.length + data.length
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

function makeDocx(lines) {
  const body = lines.map((l) => `<w:p><w:r><w:t xml:space="preserve">${l}</w:t></w:r></w:p>`).join('')
  return zipStore([
    ['[Content_Types].xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
      + '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
      + '<Default Extension="xml" ContentType="application/xml"/>'
      + '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>'
      + '</Types>'],
    ['_rels/.rels', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
      + '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>'
      + '</Relationships>'],
    ['word/document.xml', '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
      + '<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
      + `<w:body>${body}</w:body></w:document>`]
  ])
}

/** 极简 PDF（手算 xref 偏移），用于验证 PDF 直出预览 */
function makePdf(lines) {
  const stream = ['BT', '/F1 12 Tf', '60 780 Td', '16 TL',
    ...lines.map((l) => `(${l.replace(/[()\\]/g, ' ')}) Tj T*`), 'ET'].join('\n')
  const objs = [
    '<</Type/Catalog/Pages 2 0 R>>',
    '<</Type/Pages/Kids[3 0 R]/Count 1>>',
    '<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]/Resources<</Font<</F1 4 0 R>>>>/Contents 5 0 R>>',
    '<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>',
    `<</Length ${Buffer.byteLength(stream)}>>\nstream\n${stream}\nendstream`
  ]
  let pdf = '%PDF-1.4\n'
  const offsets = []
  objs.forEach((o, i) => {
    offsets.push(Buffer.byteLength(pdf, 'latin1'))
    pdf += `${i + 1} 0 obj\n${o}\nendobj\n`
  })
  const xrefPos = Buffer.byteLength(pdf, 'latin1')
  pdf += `xref\n0 ${objs.length + 1}\n0000000000 65535 f \n`
  offsets.forEach((o) => {
    pdf += String(o).padStart(10, '0') + ' 00000 n \n'
  })
  pdf += `trailer\n<</Size ${objs.length + 1}/Root 1 0 R>>\nstartxref\n${xrefPos}\n%%EOF\n`
  return Buffer.from(pdf, 'latin1')
}

const DOCX = makeDocx(['作业文件回归测试', '一、第一条', '二、第二条'])
const PDF = makePdf(['Smoke Test Document', 'line 1', 'line 2'])

function form(buf, fileName, note) {
  const f = new FormData()
  f.append('file', new Blob([buf]), fileName)
  if (note) f.append('changeNote', note)
  return f
}

// ---------------------------------------------------------------- 主流程

async function main() {
  const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
  ok('登录成功', login.code === 0, login.message)
  TOKEN = login.data.token
  const preAuth = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('管理密码校验通过（前置）', preAuth.code === 0, preAuth.message)

  // ---------------------------------------------------------------- meta
  const meta = await api('GET', '/doc/meta')
  ok('meta 可用', meta.code === 0)
  ok('类别含内置 3 个（作业指导书/操作规程/应急预案）', ['作业指导书', '操作规程', '应急预案']
    .every((l) => meta.data.categories.some((c) => c.label === l)),
    meta.data.categories.map((c) => c.value).join(','))
  ok('状态 3 个（待发布/已发布/已作废）', meta.data.statuses.length === 3
    && meta.data.statuses.map((s) => s.label).join(',') === '待发布,已发布,已作废')
  ok('返回编号规则文案', /ZY-年-三位序号/.test(meta.data.fileNoRule || ''), meta.data.fileNoRule)
  ok('归档前缀为「文件管理」', meta.data.archiveLabel === '文件管理', meta.data.archiveLabel)
  ok('meta 返回文件夹最大层级 maxFolderDepth=5', num(meta.data.maxFolderDepth) === 5, String(meta.data.maxFolderDepth))
  ok('S6 meta 返回上传白名单 accept（含 wps/et/dps/pdf/图片）',
    /\.wps/.test(meta.data.accept || '') && /\.et/.test(meta.data.accept || '')
    && /\.dps/.test(meta.data.accept || '') && /\.pdf/.test(meta.data.accept || '')
    && /\.jpg/.test(meta.data.accept || ''), meta.data.accept)
  ok('S6 meta maxUploadMb 从配置读取（50）', num(meta.data.maxUploadMb) === 50,
    String(meta.data.maxUploadMb))

  // ---------------------------------------------------------------- 新建
  const c1 = await api('POST', '/doc/files', {
    fileNo: NO_A, name: NAME_A, category: 'GUIDE', applyPost: '制冷工', author: '回归', reviewer: '审核'
  })
  ok('新建作业文件（指定编号）', c1.code === 0, c1.message)
  const A = num(c1.data)
  created.push(A)

  const detail = await api('GET', `/doc/files/${A}`)
  ok('新文件默认待发布', detail.data.status === 'DRAFT' && detail.data.statusLabel === '待发布')
  ok('新文件无版本（versionNo=0，标签「未上传」）',
    num(detail.data.versionNo) === 0 && detail.data.versionLabel === '未上传',
    detail.data.versionLabel)
  ok('hasFile=false', detail.data.hasFile === false)

  const auto = await api('POST', '/doc/files', { name: NAME_B, category: 'RULE', applyPost: '电工' })
  ok('新建作业文件（编号自动生成）', auto.code === 0, auto.message)
  const B = num(auto.data)
  created.push(B)
  const autoDetail = await api('GET', `/doc/files/${B}`)
  ok('自动编号符合 ZY-年-三位序号', /^ZY-\d{4}-\d{3}$/.test(autoDetail.data.fileNo), autoDetail.data.fileNo)

  const dup = await api('POST', '/doc/files', { fileNo: NO_A, name: '重复编号', category: 'GUIDE' })
  ok('编号重复被拒（1009）', dup.code === 1009, `${dup.code} ${dup.message}`)

  const badCat = await api('POST', '/doc/files', { name: '非法类别', category: 'XXX' })
  ok('非法类别被拒（1001）', badCat.code === 1001, `${badCat.code} ${badCat.message}`)

  const noName = await api('POST', '/doc/files', { name: '', category: 'GUIDE' })
  ok('名称为空被拒（1001）', noName.code === 1001, `${noName.code}`)

  // S7-03 待发布态可编辑（同时产出 update 成功审计）
  const cJ = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-J`, name: `[SMK] 审计编辑J-${stamp}`, category: 'EMERGENCY'
  })
  const J = num(cJ.data)
  if (cJ.code === 0) created.push(J)
  const updJ = await api('PUT', `/doc/files/${J}`, {
    fileNo: `ZY-SMK-${stamp}-J`, name: `[SMK] 审计编辑J-改-${stamp}`, category: 'EMERGENCY', applyPost: '值班员'
  })
  const detJ = await api('GET', `/doc/files/${J}`)
  ok('S7 待发布（DRAFT）文件可编辑，名称/适用岗位更新生效',
    cJ.code === 0 && updJ.code === 0 && detJ.data?.name === `[SMK] 审计编辑J-改-${stamp}`
    && detJ.data?.applyPost === '值班员',
    `${cJ.code}/${updJ.code} ${detJ.data?.name}`)

  // ---------------------------------------------------------------- 无版本时不能发布
  const pubNoVer = await api('POST', `/doc/files/${A}/publish`, {})
  ok('无版本时发布被拒（1001）', pubNoVer.code === 1001, `${pubNoVer.code} ${pubNoVer.message}`)

  // ---------------------------------------------------------------- 管理密码闸门
  // 12-05 三档权限把「新建/编辑/上传版本」下沉为普通 write：上传版本不再要管理密码，
  // 管理密码门禁保留在删除、作废这类破坏性动作上。
  await api('POST', '/system/manage-auth/logout')
  const needPwd = await api('DELETE', `/doc/files/${B}`)
  ok('删除作业文件需要管理密码（1002）', needPwd.code === 1002, `${needPwd.code} ${needPwd.message}`)
  const needPwdOb = await api('POST', `/doc/files/${B}/obsolete`, { reason: 'x' })
  ok('作废同样受管理密码保护（1002）', needPwdOb.code === 1002, `${needPwdOb.code} ${needPwdOb.message}`)
  const needPwdPub = await api('POST', `/doc/files/${B}/publish`, {})
  ok('发布同样需要管理密码（1002）', needPwdPub.code === 1002, `${needPwdPub.code} ${needPwdPub.message}`)
  const verify = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  ok('管理密码校验通过', verify.code === 0, verify.message)

  // ---------------------------------------------------------------- 版本上传
  const v1 = await api('POST', `/doc/files/${A}/versions`, form(PDF, '巡检指导书.pdf', '首版发布'))
  ok('上传 V1 成功', v1.code === 0 && num(v1.data.versionNo) === 1, v1.message)
  ok('V1 标签正确', v1.data.versionLabel === 'V1' && v1.data.current === true)
  ok('V1 PDF 可预览', v1.data.previewable === true)

  const afterV1 = await api('GET', `/doc/files/${A}`)
  ok('台账回写当前版本 V1', num(afterV1.data.versionNo) === 1 && afterV1.data.versionLabel === 'V1')
  ok('台账回写当前文件名', afterV1.data.currentName === '巡检指导书.pdf', afterV1.data.currentName)
  ok('台账状态仍为待发布', afterV1.data.status === 'DRAFT')
  ok('versionCount=1', num(afterV1.data.versionCount) === 1)

  const v2 = await api('POST', `/doc/files/${A}/versions`, form(DOCX, '巡检指导书-修订.docx', '补充巡检点位'))
  ok('上传 V2 成功且版本号递增', v2.code === 0 && num(v2.data.versionNo) === 2, v2.data?.versionLabel)

  const vlist = await api('GET', `/doc/files/${A}/versions`)
  ok('版本列表 2 条', vlist.data.length === 2, String(vlist.data.length))
  ok('版本列表按版本号倒序', num(vlist.data[0].versionNo) === 2 && num(vlist.data[1].versionNo) === 1)
  ok('当前版本唯一', vlist.data.filter((v) => v.current).length === 1, JSON.stringify(vlist.data.map((v) => [v.versionNo, v.current])))
  ok('历史版本标记为非当前', vlist.data[1].current === false)
  ok('V2 为 Office，标记可预览（走转 PDF）', vlist.data[0].previewable === true)

  // ---------------------------------------------------------------- 预览 / 下载
  const prevPdf = await raw('GET', `/doc/files/${A}/versions/${num(vlist.data[1].id)}/preview`)
  ok('PDF 预览返回 200', prevPdf.status === 200, String(prevPdf.status))
  ok('PDF 预览 Content-Type 为 application/pdf',
    (prevPdf.headers.get('content-type') || '').includes('application/pdf'), prevPdf.headers.get('content-type'))
  ok('PDF 内容以 %PDF 开头', prevPdf.buf.slice(0, 4).toString() === '%PDF')

  const prevOffice = await raw('GET', `/doc/files/${A}/versions/${num(vlist.data[0].id)}/preview`)
  const officeOk = prevOffice.status === 200
  ok('Office 预览转 PDF（或明确 204 不可转换）',
    officeOk || prevOffice.status === 204, `status=${prevOffice.status}`)
  if (officeOk) {
    ok('Office 转出的也是 PDF',
      (prevOffice.headers.get('content-type') || '').includes('application/pdf')
      && prevOffice.buf.slice(0, 4).toString() === '%PDF')
  }

  const dl = await raw('GET', `/doc/files/${A}/versions/${num(vlist.data[1].id)}/file`)
  ok('下载返回 200 且带附件名', dl.status === 200
    && (dl.headers.get('content-disposition') || '').includes('attachment'), dl.headers.get('content-disposition'))
  ok('下载内容与上传一致（字节数）', dl.buf.length === PDF.length, `${dl.buf.length} vs ${PDF.length}`)

  // ---------------------------------------------------------------- 发布 + 归档
  const pub1 = await api('POST', `/doc/files/${A}/publish`, {
    publishDate: '2026-11-01', effectiveDate: '2026-11-05', note: '回归发布 V2'
  })
  ok('发布 V2 成功', pub1.code === 0, pub1.message)
  ok('发布后状态 ACTIVE/已发布', pub1.data.status === 'ACTIVE' && pub1.data.statusLabel === '已发布')
  ok('归档文件名含编号/名称/版本/日期',
    /^文件管理_ZY-SMK-.*_V2_\d{8}_\d{2}\.pdf$/.test(pub1.data.archived || ''), pub1.data.archived)
  ok('发布日期/生效日期写入', pub1.data.publishDate === '2026-11-01' && pub1.data.effectiveDate === '2026-11-05',
    `${pub1.data.publishDate} / ${pub1.data.effectiveDate}`)

  const arcs = await api('GET', '/system/archives?module=doc&pageNum=1&pageSize=50')
  const arcRows = (arcs.data?.list || []).filter((a) => num(a.objectId) === A)
  ok('归档台账可按工程对象查到', arcRows.length >= 1, `count=${arcRows.length}`)
  ok('归档 objectId 挂在本文件上（不是序号）', arcRows.every((a) => num(a.objectId) === A))
  ok('归档版本号 = 发布版本 V2', arcRows.some((a) => num(a.versionNo) === 2),
    arcRows.map((a) => a.versionNo).join(','))
  ok('归档目录前缀为「文件管理」', arcRows.every((a) => (a.filePath || '').startsWith('文件管理/')),
    arcRows[0]?.filePath)

  // 生效日期早于发布日期应被拒
  const badDate = await api('POST', `/doc/files/${A}/publish`, { publishDate: '2026-11-10', effectiveDate: '2026-11-01' })
  ok('生效日期早于发布时间被拒（1001）', badDate.code === 1001, `${badDate.code} ${badDate.message}`)

  // S3-07：已发布文件只允许上传新版本修改，不能直接改台账信息
  const updActive = await api('PUT', `/doc/files/${A}`, { fileNo: NO_A, name: NAME_A + '改', category: 'GUIDE', applyPost: '电工' })
  const activeDetail = (await api('GET', `/doc/files/${A}`)).data || {}
  ok('已发布（ACTIVE）文件不能直接编辑（1009）且名称未变',
    updActive.code === 1009 && activeDetail.name === NAME_A, `${updActive.code} ${updActive.message}`)

  // ---------------------------------------------------------------- 上传新版打回待发布
  const v3 = await api('POST', `/doc/files/${A}/versions`, form(PDF, '巡检指导书-V3.pdf', '第三次修订'))
  ok('已发布文件上传新版成功', v3.code === 0 && num(v3.data.versionNo) === 3, v3.data?.versionLabel)
  const afterV3 = await api('GET', `/doc/files/${A}`)
  ok('上传新版后状态回到待发布', afterV3.data.status === 'DRAFT', afterV3.data.status)
  ok('当前版本为 V3', num(afterV3.data.versionNo) === 3)
  ok('版本数 3', num(afterV3.data.versionCount) === 3)

  await api('POST', '/system/manage-auth/logout')
  const pubNoMp = await api('POST', `/doc/files/${A}/publish`, { publishDate: '2026-11-20', effectiveDate: '2026-11-20' })
  ok('退出管理态后发布被拒（1002）', pubNoMp.code === 1002, `${pubNoMp.code} ${pubNoMp.message}`)
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  const pub2 = await api('POST', `/doc/files/${A}/publish`, { publishDate: '2026-11-20', effectiveDate: '2026-11-20' })
  ok('再次发布 V3 成功', pub2.code === 0, pub2.message)
  ok('归档名含 V3', /_V3_\d{8}_\d{2}\.pdf$/.test(pub2.data.archived || ''), pub2.data.archived)
  const arcs2 = await api('GET', '/system/archives?module=doc&pageNum=1&pageSize=50')
  const arcRows2 = (arcs2.data?.list || []).filter((a) => num(a.objectId) === A)
  ok('每次发布都留一条归档（≥2）', arcRows2.length >= 2, `count=${arcRows2.length}`)

  // ---------------------------------------------------------------- 列表筛选口径
  const listDefault = await api('GET', `/doc/files?keyword=${encodeURIComponent('[SMK]')}&pageNum=1&pageSize=50`)
  ok('默认列表包含两个测试文件', listDefault.data.total >= 2, `total=${listDefault.data.total}`)

  const listDraft = await api('GET', '/doc/files?status=DRAFT&pageNum=1&pageSize=50')
  ok('按状态筛选待发布可用', listDraft.code === 0 && listDraft.data.list.every((r) => r.status === 'DRAFT'))

  const missBefore = await api('GET', '/doc/dashboard')
  const missList = await api('GET', '/doc/files?missingFile=true&pageNum=1&pageSize=50')
  ok('「只看缺文件」条数与概览 missingFile 一致',
    num(missList.data.total) === num(missBefore.data.missingFile),
    `${missList.data.total} vs ${missBefore.data.missingFile}`)

  // ---------------------------------------------------------------- 匹配接口（维保联动预留）
  const match = await api('GET', `/doc/match?category=GUIDE&post=${encodeURIComponent('制冷工')}&limit=20`)
  ok('匹配接口可用', match.code === 0)
  ok('匹配只返回已发布', (match.data || []).every((r) => r.status === 'ACTIVE'),
    JSON.stringify((match.data || []).map((r) => r.status)))
  ok('匹配结果含刚发布的 A（岗位制冷工）', (match.data || []).some((r) => num(r.id) === A))
  const matchOther = await api('GET', '/doc/match?category=GUIDE&post=不存在的岗位')
  ok('岗位不匹配时返回空', matchOther.code === 0 && (matchOther.data || []).length === 0,
    String((matchOther.data || []).length))

  // ---------------------------------------------------------------- S6-05 看板口径 / 岗位精确匹配 / 上传策略
  const dash0 = (await api('GET', '/doc/dashboard')).data || {}
  const byCat = dash0.byCategory || []
  ok('S6 看板 byCategory 含 GUIDE/RULE/EMERGENCY 三类',
    ['GUIDE', 'RULE', 'EMERGENCY'].every((c) => byCat.some((x) => x.code === c)),
    byCat.map((c) => `${c.code}:${c.count}`).join(','))
  ok('S6 看板 byCategory 计数之和 = total',
    byCat.reduce((s, c) => s + num(c.count), 0) === num(dash0.total),
    `${byCat.reduce((s, c) => s + num(c.count), 0)} vs ${dash0.total}`)
  ok('S6 看板 total = active+draft+obsolete',
    num(dash0.total) === num(dash0.active) + num(dash0.draft) + num(dash0.obsolete),
    `${dash0.total}=${dash0.active}+${dash0.draft}+${dash0.obsolete}`)
  let guideSum = 0
  for (const st of ['ACTIVE', 'DRAFT', 'OBSOLETE']) {
    const r = await api('GET', `/doc/files?category=GUIDE&status=${st}&pageNum=1&pageSize=1`)
    guideSum += num(r.data?.total)
  }
  ok('S6 看板 GUIDE 计数 = 列表各状态 total 之和',
    guideSum === num((byCat.find((c) => c.code === 'GUIDE') || {}).count),
    `${guideSum} vs ${(byCat.find((c) => c.code === 'GUIDE') || {}).count}`)

  // missingFile 口径：作废未上传文件不计入，与 GET /doc/files?missingFile=true 的 total 一致
  const cE = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-E`, name: `[SMK] 缺文件作废验证-${stamp}`, category: 'RULE'
  })
  const E = num(cE.data)
  if (cE.code === 0) created.push(E)
  const dash1 = (await api('GET', '/doc/dashboard')).data || {}
  const missList1 = await api('GET', '/doc/files?missingFile=true&pageNum=1&pageSize=1')
  ok('S6 新建未上传文件后 missingFile +1 且与列表一致',
    num(missList1.data.total) === num(dash1.missingFile)
    && num(dash1.missingFile) === num(dash0.missingFile) + 1,
    `${dash1.missingFile} vs ${missList1.data.total}（基线 ${dash0.missingFile}）`)
  const obE = await api('POST', `/doc/files/${E}/obsolete`, { reason: '[SMK] 缺文件作废验证' })
  const dash2 = (await api('GET', '/doc/dashboard')).data || {}
  const missList2 = await api('GET', '/doc/files?missingFile=true&pageNum=1&pageSize=1')
  ok('S6 缺文件作废后 missingFile 回落且与列表一致（作废不计入）',
    obE.code === 0 && num(dash2.missingFile) === num(dash0.missingFile)
    && num(missList2.data.total) === num(dash2.missingFile),
    `ob=${obE.code} ${dash2.missingFile} vs ${missList2.data.total}`)

  const mkPublished = async (suffix, applyPost, fileName) => {
    const cr = await api('POST', '/doc/files', {
      fileNo: `ZY-SMK-${stamp}-${suffix}`, name: `[SMK] 匹配${suffix}-${stamp}`,
      category: 'RULE', applyPost
    })
    if (cr.code !== 0) return { code: cr.code, message: cr.message }
    const id = num(cr.data)
    created.push(id)
    const uv = await api('POST', `/doc/files/${id}/versions`, form(PDF, fileName, '匹配测试'))
    if (uv.code !== 0) return { id, code: uv.code, message: uv.message }
    const pb = await api('POST', `/doc/files/${id}/publish`, { publishDate: '2026-11-01', effectiveDate: '2026-11-01' })
    return { id, code: pb.code, message: pb.message }
  }
  const F = await mkPublished('F', '制冷工、电工', '制冷电工指导书.pdf')
  const G = await mkPublished('G', '维修电工学徒', '学徒指导书.pdf')
  const H = await mkPublished('H', '制冷工，电工', '中文逗号指导书.pdf')
  const I = await mkPublished('I', '', '通用指导书.pdf')
  ok('S6 匹配用文件 F/G/H/I 创建并发布成功',
    F.code === 0 && G.code === 0 && H.code === 0 && I.code === 0,
    `${F.code}/${G.code}/${H.code}/${I.code} ${F.message || ''}`)

  const mElec = (await api('GET', `/doc/match?category=RULE&post=${encodeURIComponent('电工')}`)).data || []
  ok('S6 post=电工 不命中「维修电工学徒」', !mElec.some((r) => num(r.id) === G.id),
    mElec.map((r) => r.applyPost).join('|'))
  ok('S6 post=电工 命中「制冷工、电工」与中文逗号「制冷工，电工」',
    mElec.some((r) => num(r.id) === F.id) && mElec.some((r) => num(r.id) === H.id),
    mElec.map((r) => r.applyPost).join('|'))
  ok('S6 适用岗位为空的通用文件命中任意岗位', mElec.some((r) => num(r.id) === I.id))
  const mRefr = (await api('GET', `/doc/match?category=RULE&post=${encodeURIComponent('制冷')}`)).data || []
  ok('S6 岗位不做子串匹配（post=制冷 不命中「制冷工」）',
    !mRefr.some((r) => num(r.id) === F.id || num(r.id) === H.id),
    mRefr.map((r) => r.applyPost).join('|'))
  const mF = mElec.find((r) => num(r.id) === F.id) || {}
  ok('S6 match 返回含当前版本文件名/大小',
    mF.currentName === '制冷电工指导书.pdf' && num(mF.currentSize) === PDF.length,
    `${mF.currentName} / ${mF.currentSize} vs ${PDF.length}`)
  const mLimit = await api('GET', `/doc/match?category=RULE&post=${encodeURIComponent('电工')}&limit=1`)
  ok('S6 match limit 上限生效', mLimit.code === 0 && (mLimit.data || []).length === 1,
    String((mLimit.data || []).length))

  const upSh = await api('POST', `/doc/files/${F.id}/versions`,
    form(Buffer.from('#!/bin/sh\necho hi\n'), 'evil.sh', '类型拦截'))
  ok('S6 上传 .sh 被拒 1001（非 500）', upSh.code === 1001, `${upSh.code} ${upSh.message}`)
  const upTxt = await api('POST', `/doc/files/${F.id}/versions`,
    form(Buffer.from('hello'), 'note.txt', '类型拦截'))
  ok('S6 上传 .txt 被拒 1001（非 500）', upTxt.code === 1001, `${upTxt.code} ${upTxt.message}`)
  const upFake = await api('POST', `/doc/files/${F.id}/versions`,
    form(Buffer.from('not a pdf'), 'fake.pdf', '头校验'))
  ok('S6 伪装 PDF（文件头不符）被拒 1001', upFake.code === 1001, `${upFake.code} ${upFake.message}`)
  const upEmpty = await api('POST', `/doc/files/${F.id}/versions`,
    form(Buffer.alloc(0), 'empty.pdf', '空文件'))
  ok('S6 空文件被拒 1001', upEmpty.code === 1001, `${upEmpty.code} ${upEmpty.message}`)
  const upBig = await api('POST', `/doc/files/${F.id}/versions`,
    form(Buffer.alloc(50 * 1024 * 1024 + 1024 * 1024, 0x20), 'big.pdf', '超限'))
  ok('S6 超过 50MB 被拒 1001（非 500）', upBig.code === 1001, `${upBig.code} ${upBig.message}`)

  const cW = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-W`, name: `[SMK] WPS版本-${stamp}`, category: 'GUIDE'
  })
  const W = num(cW.data)
  if (cW.code === 0) created.push(W)
  const upWps = await api('POST', `/doc/files/${W}/versions`, form(DOCX, '制度.wps', 'WPS 类型'))
  ok('S6 上传 .wps（PK 头）允许并成功', cW.code === 0 && upWps.code === 0,
    `${upWps.code} ${upWps.message || ''}`)

  // ---------------------------------------------------------------- 作废
  const obBlank = await api('POST', `/doc/files/${B}/obsolete`, { reason: '  ' })
  ok('作废原因为空被拒（1001）', obBlank.code === 1001, `${obBlank.code} ${obBlank.message}`)
  const ob = await api('POST', `/doc/files/${B}/obsolete`, { reason: '并入新规程' })
  ok('作废成功', ob.code === 0 && ob.data.status === 'OBSOLETE', ob.message)
  const obDetail = await api('GET', `/doc/files/${B}`)
  ok('作废后详情状态 OBSOLETE', obDetail.data.status === 'OBSOLETE')
  const updObsolete = await api('PUT', `/doc/files/${B}`, { fileNo: NO_B, name: NAME_B + '改', category: 'RULE' })
  ok('已作废（OBSOLETE）文件不能编辑（1009）', updObsolete.code === 1009, `${updObsolete.code} ${updObsolete.message}`)
  ok('作废原因写入备注', (obDetail.data.remark || '').includes('并入新规程'), obDetail.data.remark)

  const listNoB = await api('GET', `/doc/files?keyword=${encodeURIComponent(NAME_B)}&pageNum=1&pageSize=20`)
  ok('默认列表不含作废文件', num(listNoB.data.total) === 0, `total=${listNoB.data.total}`)
  const listOb = await api('GET', `/doc/files?keyword=${encodeURIComponent(NAME_B)}&status=OBSOLETE&pageNum=1&pageSize=20`)
  ok('显式查已作废能查到', num(listOb.data.total) === 1, `total=${listOb.data.total}`)

  const obAgain = await api('POST', `/doc/files/${B}/obsolete`, { reason: '再作废一次' })
  ok('重复作废被拒（1009）', obAgain.code === 1009, `${obAgain.code} ${obAgain.message}`)
  const obUpload = await api('POST', `/doc/files/${B}/versions`, form(PDF, 'x.pdf'))
  ok('作废文件不能再上传版本（1009）', obUpload.code === 1009, `${obUpload.code} ${obUpload.message}`)
  const obPublish = await api('POST', `/doc/files/${B}/publish`, {})
  ok('作废文件不能发布（1009）', obPublish.code === 1009, `${obPublish.code} ${obPublish.message}`)

  // ---------------------------------------------------------------- 导出
  const exp = await raw('GET', `/doc/files/export?keyword=${encodeURIComponent('[SMK]')}`)
  ok('导出返回 200', exp.status === 200, String(exp.status))
  ok('导出为 xlsx（zip 头 PK）', exp.buf.slice(0, 2).toString() === 'PK', exp.buf.slice(0, 2).toString())
  ok('导出 Content-Disposition 带文件名',
    (exp.headers.get('content-disposition') || '').includes('.xlsx'), exp.headers.get('content-disposition'))
  ok('S6 导出未超上限时不带截断头', !exp.headers.get('x-export-truncated'),
    String(exp.headers.get('x-export-truncated')))

  // ---------------------------------------------------------------- S5-02 并发上传版本 / 并发发布与作废
  const NO_D = `ZY-SMK-${stamp}-D`
  const cD = await api('POST', '/doc/files', { fileNo: NO_D, name: `[SMK] 作业文件并发D-${stamp}`, category: 'GUIDE' })
  const D = num(cD.data)
  if (cD.code === 0) created.push(D)
  const BIG_PDF = Buffer.concat([PDF, Buffer.alloc(1024 * 1024, 0x20)])
  let uploadRace = null
  let uploadTries = 0
  let uploadBad = ''
  for (let i = 1; i <= 20 && !uploadRace && !uploadBad; i++) {
    uploadTries = i
    const before = (await api('GET', `/doc/files/${D}/versions`)).data || []
    const beforeNos = before.map((v) => num(v.versionNo)).sort((x, y) => x - y)
    const maxBefore = beforeNos.length ? beforeNos[beforeNos.length - 1] : 0
    const [ua, ub] = await Promise.all([
      api('POST', `/doc/files/${D}/versions`, form(BIG_PDF, `raceA-${i}.pdf`, `并发A-${i}`)),
      api('POST', `/doc/files/${D}/versions`, form(Buffer.concat([BIG_PDF, Buffer.from('B')]), `raceB-${i}.pdf`, `并发B-${i}`))
    ])
    const codes = [ua.code, ub.code].sort((x, y) => x - y)
    if (codes[0] === 0 && codes[1] === 1009) {
      const after = (await api('GET', `/doc/files/${D}/versions`)).data || []
      uploadRace = {
        beforeLen: before.length, afterLen: after.length, maxBefore,
        afterNos: after.map((v) => num(v.versionNo)).sort((x, y) => x - y),
        codes: `${ua.code}/${ub.code}`
      }
    } else if (!codes.every((c) => c === 0 || c === 1009)) {
      uploadBad = `第${i}次非 0/1009：${ua.code}/${ub.code} ${ua.message || ''}|${ub.message || ''}`
    }
  }
  const ur = uploadRace
  ok('S5 并发两次上传同文件版本：一个成功一个 1009，版本号连续不重复',
    !!ur && ur.afterLen === ur.beforeLen + 1
    && ur.afterNos.length === new Set(ur.afterNos).size
    && ur.afterNos[ur.afterNos.length - 1] === ur.maxBefore + 1,
    uploadBad || (ur
      ? `第${uploadTries}次 ${ur.codes} 版本 ${ur.maxBefore}→v${ur.afterNos[ur.afterNos.length - 1]}`
      : `${uploadTries} 次尝试未撞上`))

  let racePub = null
  let pubBad = ''
  let pubTries = 0
  for (let i = 1; i <= 12 && !racePub && !pubBad; i++) {
    pubTries = i
    const noR = `ZY-SMK-${stamp}-R${i}`
    const cf = await api('POST', '/doc/files', { fileNo: noR, name: `[SMK] 作业文件并发发布-${stamp}-${i}`, category: 'RULE' })
    if (cf.code !== 0) { pubBad = `建文件失败 ${cf.code} ${cf.message || ''}`; break }
    const fid = num(cf.data)
    created.push(fid)
    const uv = await api('POST', `/doc/files/${fid}/versions`, form(PDF, `pub-${i}.pdf`, '并发发布前置'))
    if (uv.code !== 0) { pubBad = `上传版本失败 ${uv.code} ${uv.message || ''}`; break }
    const [pp, oo] = await Promise.all([
      api('POST', `/doc/files/${fid}/publish`, {}),
      api('POST', `/doc/files/${fid}/obsolete`, { reason: `[SMK] 并发作废-${i}` })
    ])
    const codes = [pp.code, oo.code].sort((x, y) => x - y)
    if (codes[0] === 0 && codes[1] === 1009) {
      const after = (await api('GET', `/doc/files/${fid}`)).data || {}
      racePub = { fid, codes: `${pp.code}/${oo.code}`, status: after.status, expect: pp.code === 0 ? 'ACTIVE' : 'OBSOLETE' }
    } else if (!codes.every((c) => c === 0 || c === 1009)) {
      pubBad = `第${i}次非 0/1009：${pp.code}/${oo.code} ${pp.message || ''}|${oo.message || ''}`
    }
  }
  ok('S5 并发 publish 与 obsolete：一个成功一个 1009，库状态与成功方一致',
    !!racePub && racePub.status === racePub.expect,
    pubBad || (racePub ? `第${pubTries}次 ${racePub.codes} status=${racePub.status} 期望${racePub.expect}` : `${pubTries} 次尝试未撞上`))

  // ---------------------------------------------------------------- 同内容共享文件（S1）
  // 新建 C 上传与 A 的 V1 完全相同的 PDF（同月同内容 → 同一物理路径），删 C 后 A 历史版本仍可下载
  const c3 = await api('POST', '/doc/files', { fileNo: NO_C, name: NAME_C, category: 'GUIDE' })
  const C = num(c3.data)
  if (c3.code === 0) created.push(C)
  const vC = await api('POST', `/doc/files/${C}/versions`, form(PDF, '巡检指导书.pdf', '同内容共享'))
  ok('新建同内容文件 C 并上传同一 PDF', c3.code === 0 && vC.code === 0, `${c3.code}/${vC.code}`)
  const delShared = await api('DELETE', `/doc/files/${C}`)
  ok('删除同内容文件 C 成功', delShared.code === 0, delShared.message)
  const dlShared = await raw('GET', `/doc/files/${A}/versions/${num(vlist.data[1].id)}/file`)
  ok('删 C 后 A 的同内容历史版本仍可下载',
    dlShared.status === 200 && dlShared.buf.equals(PDF),
    `status=${dlShared.status} ${dlShared.buf?.length} vs ${PDF.length}`)

  // ---------------------------------------------------------------- 删除级联
  const del = await api('DELETE', `/doc/files/${A}`)
  ok('删除文件成功', del.code === 0, del.message)
  const gone = await api('GET', `/doc/files/${A}`)
  ok('删除后详情 1008', gone.code === 1008, `${gone.code} ${gone.message}`)
  const goneVer = await api('GET', `/doc/files/${A}/versions`)
  ok('删除后版本也查不到（1008）', goneVer.code === 1008, `${goneVer.code}`)
  ok('删除后默认列表不含该文件',
    num((await api('GET', `/doc/files?keyword=${encodeURIComponent(NO_A)}&pageNum=1&pageSize=20`)).data.total) === 0)

  const delB = await api('DELETE', `/doc/files/${B}`)
  ok('删除作废文件成功', delB.code === 0)

  // ---------------------------------------------------------------- S7-03 审计（动作覆盖 / targetId / before·after 快照）
  const auditRes = await api('GET', '/system/audit-logs?module=doc&page=1&size=1000')
  const auditRows = auditRes.data?.list || []
  ok('S7 审计查询可用（module=doc）', auditRes.code === 0 && auditRows.length > 0,
    `total=${auditRes.data?.total}`)
  const acts = new Set(auditRows.map((r) => r.action))
  const needActs = ['create', 'update', 'delete', 'version_upload', 'publish', 'obsolete', 'export']
  const missActs = needActs.filter((a) => !acts.has(a))
  ok('S7 审计动作覆盖 新建/编辑/删除/版本上传/发布/作废/导出', missActs.length === 0,
    `missing=${missActs.join(',')} have=${[...acts].sort().join(',')}`)

  const aCreate = auditRows.find((r) => r.action === 'create' && r.targetType === 'doc_file' && num(r.targetId) === A)
  ok('S7 新建审计 targetId=文件 id 且 after 含编号/状态/版本号',
    !!aCreate && aCreate.afterJson.includes(NO_A) && /"status":"DRAFT"/.test(aCreate.afterJson)
    && /"versionNo":0/.test(aCreate.afterJson), (aCreate?.afterJson || '').slice(0, 160))

  const jUpdate = auditRows.find((r) => r.action === 'update' && num(r.targetId) === J)
  ok('S7 编辑审计 targetId=文件 id，before 旧名称→after 新名称',
    !!jUpdate && jUpdate.targetType === 'doc_file'
    && (jUpdate.beforeJson || '').includes(`审计编辑J-${stamp}`)
    && !(jUpdate.beforeJson || '').includes(`审计编辑J-改-${stamp}`)
    && (jUpdate.afterJson || '').includes(`审计编辑J-改-${stamp}`),
    `${(jUpdate?.beforeJson || '').slice(0, 90)} → ${(jUpdate?.afterJson || '').slice(0, 90)}`)

  const v3Audit = auditRows.find((r) => r.action === 'version_upload' && num(r.targetId) === A
    && /"versionNo":3/.test(r.afterJson || ''))
  ok('S7 上传版本审计 targetType=doc_version、targetId=文件 id，before 旧版本号→after 含版本号/文件名/大小/编号',
    !!v3Audit && v3Audit.targetType === 'doc_version'
    && /"versionNo":2/.test(v3Audit.beforeJson || '')
    && v3Audit.afterJson.includes(NO_A)
    && v3Audit.afterJson.includes('"versionFileName":"巡检指导书-V3.pdf"')
    && new RegExp(`"versionFileSize":${PDF.length}\\b`).test(v3Audit.afterJson),
    `${v3Audit?.targetType}/${v3Audit?.targetId} ${(v3Audit?.afterJson || '').slice(0, 140)}`)

  const pubAudit = auditRows.find((r) => r.action === 'publish' && num(r.targetId) === A
    && /"status":"ACTIVE"/.test(r.afterJson || '') && /"publishDate":"2026-11-20"/.test(r.afterJson || ''))
  ok('S7 发布审计 targetId=文件 id，before 待发布→after 已发布含发布/生效日期与版本号',
    !!pubAudit && pubAudit.targetType === 'doc_file'
    && /"status":"DRAFT"/.test(pubAudit.beforeJson || '')
    && /"effectiveDate":"2026-11-20"/.test(pubAudit.afterJson || '')
    && /"versionNo":3/.test(pubAudit.afterJson || ''),
    (pubAudit?.afterJson || '').slice(0, 160))

  const obAudit = auditRows.find((r) => r.action === 'obsolete' && num(r.targetId) === B)
  ok('S7 作废审计 targetId=文件 id，before 待发布含编号/名称→after 已作废',
    !!obAudit && (obAudit.beforeJson || '').includes(`作业文件回归B-${stamp}`)
    && /"fileNo":"ZY-\d{4}-\d{3}"/.test(obAudit.beforeJson || '')
    && /"status":"DRAFT"/.test(obAudit.beforeJson || '')
    && /"status":"OBSOLETE"/.test(obAudit.afterJson || ''),
    (obAudit?.afterJson || '').slice(0, 140))

  const delAudit = auditRows.find((r) => r.action === 'delete' && num(r.targetId) === A)
  ok('S7 删除审计 targetId=文件 id，before 快照保留编号与名称',
    !!delAudit && delAudit.targetType === 'doc_file'
    && (delAudit.beforeJson || '').includes(NO_A)
    && (delAudit.beforeJson || '').includes('作业文件回归A'),
    (delAudit?.beforeJson || '').slice(0, 140))

  const expAudit = auditRows.find((r) => r.action === 'export')
  ok('S7 导出审计存在（module=doc，action=export）', !!expAudit && expAudit.module === 'doc',
    `${expAudit?.action}/${expAudit?.targetType}`)

  await folderAndCategoryChecks()
}

// ================================================================ 文件管理 1.3.21：自定义类别 / 文件夹 / 移动 / 图片预览

async function folderAndCategoryChecks() {
  // ---------------------------------------------------------------- 自定义类别
  const CAT_NAME = `[SMK]安全制度-${stamp}`
  const cCat = await api('POST', '/doc/categories', { name: CAT_NAME, sortNo: 50, remark: 'smoke' })
  ok('新增自定义类别成功', cCat.code === 0, `${cCat.code} ${cCat.message}`)
  const CAT_ID = num(cCat.data)
  if (cCat.code === 0) createdCategories.push(CAT_ID)
  const catsAll = (await api('GET', '/doc/categories?all=true')).data || []
  const myCat = catsAll.find((c) => num(c.id) === CAT_ID) || {}
  ok('自定义类别编码自动生成 CAT-%04d', /^CAT-\d{4}$/.test(myCat.code || ''), myCat.code)
  const dupCat = await api('POST', '/doc/categories', { name: CAT_NAME })
  ok('类别重名被拒（1009）', dupCat.code === 1009, `${dupCat.code} ${dupCat.message}`)

  const cK = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-K`, name: `[SMK] 自定义类别文件-${stamp}`, category: myCat.code
  })
  ok('用自定义类别新建文件成功', cK.code === 0, `${cK.code} ${cK.message}`)
  const K = num(cK.data)
  if (cK.code === 0) created.push(K)
  const detK = (await api('GET', `/doc/files/${K}`)).data || {}
  ok('详情类别名取自定义类别名', detK.categoryLabel === CAT_NAME, detK.categoryLabel)

  const disCat = await api('PUT', `/doc/categories/${CAT_ID}`, { name: CAT_NAME, sortNo: 50, active: 0, remark: 'smoke' })
  ok('停用类别成功', disCat.code === 0, disCat.message)
  const metaDis = (await api('GET', '/doc/meta')).data || {}
  ok('停用类别不出现在 meta 下拉', !(metaDis.categories || []).some((c) => c.value === myCat.code))
  const cK2 = await api('POST', '/doc/files', { name: `[SMK] 停用类别-${stamp}`, category: myCat.code })
  ok('停用类别新建文件被拒（1001）', cK2.code === 1001, `${cK2.code} ${cK2.message}`)
  ok('停用后历史文件仍显示类别名', ((await api('GET', `/doc/files/${K}`)).data || {}).categoryLabel === CAT_NAME)
  const enCat = await api('PUT', `/doc/categories/${CAT_ID}`, { name: CAT_NAME, sortNo: 50, active: 1, remark: 'smoke' })
  ok('重新启用类别成功', enCat.code === 0)
  ok('启用类别回到 meta 下拉', ((await api('GET', '/doc/meta')).data?.categories || []).some((c) => c.value === myCat.code))
  const delUsedCat = await api('DELETE', `/doc/categories/${CAT_ID}`)
  ok('被文件使用的类别禁删（1009）', delUsedCat.code === 1009, `${delUsedCat.code} ${delUsedCat.message}`)

  const cCat2 = await api('POST', '/doc/categories', { name: `[SMK]临时类别-${stamp}` })
  const CAT2 = num(cCat2.data)
  if (cCat2.code === 0) createdCategories.push(CAT2)
  await api('POST', '/system/manage-auth/logout')
  const delCatNoPwd = await api('DELETE', `/doc/categories/${CAT2}`)
  ok('删除类别需要管理密码（1002）', delCatNoPwd.code === 1002, `${delCatNoPwd.code} ${delCatNoPwd.message}`)
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
  const delCat = await api('DELETE', `/doc/categories/${CAT2}`)
  ok('删除未被引用类别成功', delCat.code === 0, delCat.message)
  if (delCat.code === 0) {
    const i = createdCategories.indexOf(CAT2)
    if (i >= 0) createdCategories.splice(i, 1)
  }

  // ---------------------------------------------------------------- 文件夹树
  const findNode = (list, id) => {
    for (const n of list || []) {
      if (String(n.id) === String(id)) return n
      const s = findNode(n.children, id)
      if (s) return s
    }
    return null
  }
  const mkFolder = async (name, parentId) => {
    const r = await api('POST', '/doc/folders', { name, parentId })
    if (r.code === 0) createdFolders.push(num(r.data))
    return r
  }
  const tree0 = (await api('GET', '/doc/folders/tree')).data || {}
  ok('文件夹树接口可用（allCount/rootCount/folders）',
    Array.isArray(tree0.folders) && tree0.allCount !== undefined && tree0.rootCount !== undefined,
    `all=${tree0.allCount} root=${tree0.rootCount}`)

  const FN = `[SMK]目录-${stamp}`
  const f1r = await mkFolder(FN, 0)
  const F1 = num(f1r.data)
  ok('新建根文件夹成功', f1r.code === 0, `${f1r.code} ${f1r.message}`)
  const f1dup = await mkFolder(FN, 0)
  ok('同级同名文件夹被拒（1009）', f1dup.code === 1009, `${f1dup.code} ${f1dup.message}`)
  const f2r = await mkFolder('二级', F1); const F2 = num(f2r.data)
  const f3r = await mkFolder('三级', F2); const F3 = num(f3r.data)
  const f4r = await mkFolder('四级', F3); const F4 = num(f4r.data)
  const f5r = await mkFolder('五级', F4); const F5 = num(f5r.data)
  ok('连续建 5 级子文件夹成功', [f2r, f3r, f4r, f5r].every((r) => r.code === 0),
    [f2r, f3r, f4r, f5r].map((r) => r.code).join('/'))
  const f6r = await mkFolder('六级', F5)
  ok('超过 5 级被拒（1001）', f6r.code === 1001, `${f6r.code} ${f6r.message}`)

  const rnF1 = await api('PUT', `/doc/folders/${F1}`, { name: `${FN}-改`, sortNo: 5, remark: 'renamed' })
  ok('重命名文件夹成功', rnF1.code === 0, rnF1.message)
  const f1b = await mkFolder(`${FN}-2`, 0); const F1B = num(f1b.data)
  const rnDup = await api('PUT', `/doc/folders/${F1B}`, { name: `${FN}-改` })
  ok('重命名为同级同名被拒（1009）', rnDup.code === 1009, `${rnDup.code} ${rnDup.message}`)

  const mvSelf = await api('PUT', `/doc/folders/${F1}/move`, { parentId: F1 })
  ok('移动文件夹到自身被拒（1001）', mvSelf.code === 1001, `${mvSelf.code} ${mvSelf.message}`)
  const mvDesc = await api('PUT', `/doc/folders/${F1}/move`, { parentId: F2 })
  ok('移动文件夹到自己的子文件夹被拒（1001）', mvDesc.code === 1001, `${mvDesc.code} ${mvDesc.message}`)
  const mvDeep = await api('PUT', `/doc/folders/${F1}/move`, { parentId: F1B })
  ok('移动导致层级超过 5 级被拒（1001）', mvDeep.code === 1001, `${mvDeep.code} ${mvDeep.message}`)

  const h1r = await mkFolder(`${FN}-H1`, 0); const H1 = num(h1r.data)
  const h2r = await mkFolder(`${FN}-H2`, 0); const H2 = num(h2r.data)
  const h3r = await mkFolder(`${FN}-H3`, H2); const H3 = num(h3r.data)
  const mvH = await api('PUT', `/doc/folders/${H2}/move`, { parentId: H1 })
  ok('移动文件夹到另一文件夹成功（子树随迁）', mvH.code === 0, mvH.message)
  const treeMv = (await api('GET', '/doc/folders/tree')).data || {}
  const h1Node = findNode(treeMv.folders, H1)
  const h2Node = findNode(treeMv.folders, H2)
  const h3Node = findNode(treeMv.folders, H3)
  ok('移动后 H1 下含 H2，H2/H3 的 path 已重算',
    !!h1Node && (h1Node.children || []).some((c) => String(c.id) === String(H2))
    && String(h2Node?.path) === `${h1Node.path}/${H2}`
    && String(h3Node?.path) === `${h1Node.path}/${H2}/${H3}`,
    `H2.path=${h2Node?.path} H3.path=${h3Node?.path} H1.path=${h1Node?.path}`)
  const mvBack = await api('PUT', `/doc/folders/${H2}/move`, { parentId: 0 })
  ok('移动文件夹回根目录成功', mvBack.code === 0)
  const treeBack = (await api('GET', '/doc/folders/tree')).data || {}
  const h2Back = findNode(treeBack.folders, H2)
  const h3Back = findNode(treeBack.folders, H3)
  ok('回根后 path 还原（H2=id，H3=H2/H3）',
    String(h2Back?.path) === String(H2) && String(h3Back?.path) === `${H2}/${H3}`,
    `${h2Back?.path} / ${h3Back?.path}`)

  // ---------------------------------------------------------------- 文件归属文件夹 + 筛选
  const cF = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-M1`, name: `[SMK] 文件夹文件M1-${stamp}`, category: 'GUIDE', folderId: F2
  })
  ok('新建文件指定文件夹成功', cF.code === 0, `${cF.code} ${cF.message}`)
  const M1 = num(cF.data)
  if (cF.code === 0) created.push(M1)
  const dM1 = (await api('GET', `/doc/files/${M1}`)).data || {}
  ok('详情 folderId/folderName/folderPath 正确',
    num(dM1.folderId) === F2 && dM1.folderName === '二级' && dM1.folderPath === `${FN}-改 / 二级`,
    `${dM1.folderId}/${dM1.folderName}/${dM1.folderPath}`)

  const cM2 = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-M2`, name: `[SMK] 根目录文件M2-${stamp}`, category: 'GUIDE'
  })
  const M2 = num(cM2.data)
  if (cM2.code === 0) created.push(M2)
  const dM2 = (await api('GET', `/doc/files/${M2}`)).data || {}
  ok('不传 folderId 新建文件默认挂根目录（folderId=0）',
    cM2.code === 0 && num(dM2.folderId) === 0 && !dM2.folderPath,
    `folderId=${dM2.folderId} path=${dM2.folderPath}`)
  const badFolder = await api('POST', '/doc/files', { name: '坏文件夹', category: 'GUIDE', folderId: 99999999 })
  ok('指定不存在的文件夹被拒（1008）', badFolder.code === 1008, `${badFolder.code} ${badFolder.message}`)

  const listF1Sub = await api('GET', `/doc/files?folderId=${F1}&includeSub=true&pageNum=1&pageSize=50`)
  ok('folderId=F1 includeSub=true 命中子孙文件夹里的 M1',
    listF1Sub.code === 0 && (listF1Sub.data.list || []).some((r) => num(r.id) === M1),
    `total=${listF1Sub.data?.total}`)
  const listF1Direct = await api('GET', `/doc/files?folderId=${F1}&includeSub=false&pageNum=1&pageSize=50`)
  ok('folderId=F1 includeSub=false 不含 F2 下的 M1',
    listF1Direct.code === 0 && !(listF1Direct.data.list || []).some((r) => num(r.id) === M1))
  const listF2 = await api('GET', `/doc/files?folderId=${F2}&pageNum=1&pageSize=50`)
  ok('folderId=F2 命中 M1 且列表带 folderName/folderPath',
    (listF2.data.list || []).some((r) => num(r.id) === M1 && r.folderName === '二级'
      && r.folderPath === `${FN}-改 / 二级`))
  const listRootM2 = await api('GET', `/doc/files?folderId=0&keyword=${encodeURIComponent('[SMK] 根目录文件M2')}&pageNum=1&pageSize=20`)
  ok('folderId=0 命中根目录的 M2', num(listRootM2.data?.total) >= 1 && (listRootM2.data.list || []).some((r) => num(r.id) === M2),
    `total=${listRootM2.data?.total}`)
  const listRootM1 = await api('GET', `/doc/files?folderId=0&keyword=${encodeURIComponent('[SMK] 文件夹文件M1')}&pageNum=1&pageSize=20`)
  ok('folderId=0 不命中子文件夹里的 M1', num(listRootM1.data?.total) === 0, `total=${listRootM1.data?.total}`)

  const treeC = (await api('GET', '/doc/folders/tree')).data || {}
  const f2Node = findNode(treeC.folders, F2)
  const f1Node2 = findNode(treeC.folders, F1)
  ok('文件夹树计数：F2 直系 1、含子树 1；F1 含子树 1；根目录 ≥1',
    num(f2Node?.fileCount) === 1 && num(f2Node?.totalCount) === 1
    && num(f1Node2?.totalCount) === 1 && num(treeC.rootCount) >= 1,
    `F2=${f2Node?.fileCount}/${f2Node?.totalCount} F1=${f1Node2?.totalCount} root=${treeC.rootCount}`)

  // ---------------------------------------------------------------- 文件名搜索（原始文件名 + 通配符字面匹配）
  const cS = await api('POST', '/doc/files', {
    fileNo: `ZY-SMK-${stamp}-S`, name: `[SMK] 搜索源文件-${stamp}`, category: 'GUIDE'
  })
  const SF = num(cS.data)
  if (cS.code === 0) created.push(SF)
  const vS = await api('POST', `/doc/files/${SF}/versions`, form(PDF, `独特文件名-${stamp}.pdf`, '搜索测试'))
  ok('上传带独特原始文件名的版本', cS.code === 0 && vS.code === 0, `${cS.code}/${vS.code}`)
  const searchVer = await api('GET', `/doc/files?keyword=${encodeURIComponent(`独特文件名-${stamp}`)}&pageNum=1&pageSize=20`)
  ok('按原始文件名（ver_name）搜索命中 SF',
    num(searchVer.data?.total) >= 1 && (searchVer.data.list || []).some((r) => num(r.id) === SF),
    `total=${searchVer.data?.total}`)
  const searchPct = await api('GET', `/doc/files?keyword=${encodeURIComponent('%')}&pageNum=1&pageSize=20`)
  ok('关键字 % 按字面匹配（不报错、不全量返回）',
    searchPct.code === 0 && num(searchPct.data?.total) === 0, `total=${searchPct.data?.total}`)
  const searchEsc = await api('GET', `/doc/files?keyword=${encodeURIComponent('_')}&pageNum=1&pageSize=20`)
  ok('关键字 _ 按字面匹配（不报错、不全量返回）', searchEsc.code === 0 && num(searchEsc.data?.total) === 0,
    `total=${searchEsc.data?.total}`)

  // ---------------------------------------------------------------- 移动文件
  const mvFiles = await api('POST', '/doc/files/move', { ids: [String(M1), String(SF)], folderId: F3 })
  ok('批量移动文件到 F3 成功（moved=2）',
    mvFiles.code === 0 && num(mvFiles.data?.moved) === 2, `${mvFiles.code} ${short(mvFiles.data)}`)
  const dM1b = (await api('GET', `/doc/files/${M1}`)).data || {}
  const dSFb = (await api('GET', `/doc/files/${SF}`)).data || {}
  ok('移动后归属 F3 且 folderPath 为三级路径',
    num(dM1b.folderId) === F3 && dM1b.folderPath === `${FN}-改 / 二级 / 三级` && num(dSFb.folderId) === F3,
    `${dM1b.folderPath} / ${dSFb.folderPath}`)
  const dlAfterMove = await raw('GET', `/doc/files/${SF}/versions/${num(vS.data.id)}/file`)
  ok('移动后文件仍可下载（版本与磁盘路径不变）', dlAfterMove.status === 200 && dlAfterMove.buf.equals(PDF))
  const mvToRoot = await api('POST', '/doc/files/move', { ids: [String(M1)], folderId: 0 })
  ok('移动文件回根目录成功',
    mvToRoot.code === 0 && num(((await api('GET', `/doc/files/${M1}`)).data || {}).folderId) === 0)
  const mvEmpty = await api('POST', '/doc/files/move', { ids: [], folderId: F2 })
  ok('移动空列表被拒（1001）', mvEmpty.code === 1001, `${mvEmpty.code} ${mvEmpty.message}`)
  const mvBadTarget = await api('POST', '/doc/files/move', { ids: [String(M1)], folderId: 99999999 })
  ok('移动到不存在的文件夹被拒（1008）', mvBadTarget.code === 1008, `${mvBadTarget.code} ${mvBadTarget.message}`)
  const mvBadId = await api('POST', '/doc/files/move', { ids: ['99999999'], folderId: F2 })
  ok('移动不存在的文件被拒（1008）', mvBadId.code === 1008, `${mvBadId.code} ${mvBadId.message}`)
  const mvPartial = await api('POST', '/doc/files/move', { ids: [String(M1), '99999999'], folderId: F2 })
  ok('批量含不存在文件整批被拒（1008）', mvPartial.code === 1008, `${mvPartial.code} ${mvPartial.message}`)
  ok('被拒的批量移动未改动 M1 归属',
    num(((await api('GET', `/doc/files/${M1}`)).data || {}).folderId) === 0)

  // ---------------------------------------------------------------- 删除文件夹
  const delF1 = await api('DELETE', `/doc/folders/${F1}`)
  ok('删除有子文件夹/文件的文件夹被拒（1009）', delF1.code === 1009, `${delF1.code} ${delF1.message}`)
  await api('POST', '/doc/files/move', { ids: [String(SF)], folderId: 0 })
  const delH1 = await api('DELETE', `/doc/folders/${H1}`)
  ok('删除空文件夹成功', delH1.code === 0, delH1.message)
  const delH1Again = await api('DELETE', `/doc/folders/${H1}`)
  ok('重复删除文件夹返回不存在（1008）', delH1Again.code === 1008, `${delH1Again.code} ${delH1Again.message}`)
  await api('POST', '/system/manage-auth/logout')
  const delFNoPwd = await api('DELETE', `/doc/folders/${H2}`)
  ok('删除文件夹需要管理密码（1002）', delFNoPwd.code === 1002, `${delFNoPwd.code} ${delFNoPwd.message}`)
  await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })

  // ---------------------------------------------------------------- 图片预览（需求 4）
  const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64')
  const vImg = await api('POST', `/doc/files/${SF}/versions`, form(PNG, '现场照片.png', '图片预览'))
  ok('上传 PNG 图片版本成功', vImg.code === 0, `${vImg.code} ${vImg.message}`)
  const prevImg = await raw('GET', `/doc/files/${SF}/versions/${num(vImg.data.id)}/preview`)
  ok('图片预览 200 且 Content-Type 为 image/png、内容一致',
    prevImg.status === 200 && (prevImg.headers.get('content-type') || '').includes('image/png')
    && prevImg.buf.equals(PNG),
    `${prevImg.status} ${prevImg.headers.get('content-type')}`)

  // ---------------------------------------------------------------- 新增审计动作
  const auditRes2 = await api('GET', '/system/audit-logs?module=doc&page=1&size=1000')
  const acts2 = new Set((auditRes2.data?.list || []).map((r) => r.action))
  const newActs = ['move', 'folder_create', 'folder_update', 'folder_move', 'folder_delete',
    'category_create', 'category_update', 'category_delete']
  const missNew = newActs.filter((a) => !acts2.has(a))
  ok('审计动作覆盖 文件移动/文件夹/类别 增改删移动', missNew.length === 0,
    `missing=${missNew.join(',')} have=${[...acts2].sort().join(',')}`)
}

function cleanup() {
  // 兜底：出错时把已建的文件/文件夹/类别删掉，避免污染演示库（文件夹按创建逆序删，子先于父）
  return (async () => {
    for (const id of created) {
      try {
        await api('DELETE', `/doc/files/${id}`)
      } catch (e) {
        /* ignore */
      }
    }
    try {
      await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
    } catch (e) {
      /* ignore */
    }
    for (const id of createdFolders.slice().reverse()) {
      try {
        await api('DELETE', `/doc/folders/${id}`)
      } catch (e) {
        /* ignore */
      }
    }
    for (const id of createdCategories.slice()) {
      try {
        await api('DELETE', `/doc/categories/${id}`)
      } catch (e) {
        /* ignore */
      }
    }
  })()
}

main()
  .catch(async (e) => {
    console.error('异常中止：', e.message)
    await cleanup()
    process.exitCode = 1
  })
  .finally(async () => {
    await cleanup()
    const pass = results.filter((r) => r.pass).length
    console.log(`\n结果：${pass}/${results.length} 通过`)
    if (pass !== results.length) {
      console.log('失败项：')
      results.filter((r) => !r.pass).forEach((r) => console.log('  -', r.name, r.extra))
      process.exitCode = 1
    }
  })
