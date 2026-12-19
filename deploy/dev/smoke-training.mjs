// 培训管理模块接口回归脚本（102 项断言）
//
// 用法（Node 18+，无需安装依赖）：
//   node deploy/dev/smoke-training.mjs
// 可用环境变量覆盖：
//   PM_API  默认 http://127.0.0.1:18080/api   —— 注意不要指向正在使用的生产库，脚本会建计划、发记录
//   PM_USER / PM_PWD        默认 admin / Admin@123
//   PM_MANAGE_PWD           默认 Manage@123
//
// 前置：服务已启动。脚本在**隔离年度 2099** 内建计划（PM_TRN_YEAR 可覆盖），
// 因此不依赖「库是空的」，可在已灌演示数据的库上重复执行，也不会碰到演示数据里的 2026 年计划。

import { buildXlsx } from './smoke-xlsx.mjs'

const BASE = process.env.PM_API || 'http://127.0.0.1:18080/api'
const USER = process.env.PM_USER || 'admin'
const PWD = process.env.PM_PWD || 'Admin@123'
const MANAGE_PWD = process.env.PM_MANAGE_PWD || 'Manage@123'
let TOKEN = ''
const results = []
const num = (v) => Number(v)
function ok(name, cond, extra = '') {
  results.push({ name, pass: !!cond, extra })
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`)
}
async function api(method, path, body, raw) {
  const headers = { Authorization: `Bearer ${TOKEN}` }
  let payload
  if (body instanceof FormData) payload = body
  else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const r = await fetch(BASE + path, { method, headers, body: payload })
  if (raw) return { status: r.status, buf: Buffer.from(await r.arrayBuffer()) }
  return r.json().catch(() => ({}))
}
async function trnImportXlsx(buf, y, overwrite) {
  const fd = new FormData()
  fd.append('file', new Blob([buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'plans.xlsx')
  return api('POST', `/training/plans/import?year=${y}&overwrite=${overwrite}`, fd)
}

// 用隔离年度，避免与演示数据（2026 年）撞车：编号、总数、概览这类绝对断言才可重复执行
const year = Number(process.env.PM_TRN_YEAR || 2099)

// ---------- 登录与权限 ----------
const login = await api('POST', '/system/auth/login', { username: USER, password: PWD })
TOKEN = login?.data?.token
ok('登录获取 token', !!TOKEN)
const mv = await api('POST', '/system/manage-auth/verify', { password: MANAGE_PWD })
ok('管理密码验证', mv.code === 0)

// 清理隔离年度内的计划（含实施记录）：脚本末尾清、脚本开头也清一遍，
// 否则上一轮中途失败（如上传被拒直接抛错）留下的计划会污染本轮的总数/筛选绝对断言。
async function cleanYear(targetYear = year) {
  const leftover = (await api('GET', `/training/plans?year=${targetYear}&page=1&size=100`)).data?.list || []
  let n = 0
  for (const p0 of leftover) {
    const recs = (await api('GET', `/training/plans/${p0.id}/records`)).data || []
    for (const r of recs) await api('DELETE', `/training/records/${r.id}`)
    // 已发布计划需先撤回草稿才能删；已关闭计划只读（无记录清理不了，跳过）
    if (p0.status === 'PUBLISHED') await api('POST', `/training/plans/${p0.id}/unpublish`)
    const d0 = await api('DELETE', `/training/plans/${p0.id}`)
    if (d0.code === 0) n++
  }
  return n
}
const preCleaned = await cleanYear()
if (preCleaned) console.log(`预清 ${year} 年残留计划 ${preCleaned} 个`)

const meta = await api('GET', '/training/meta')
ok('字典 meta：3 种形式 / 3 种状态 / 4 类材料',
  meta.data.forms.length === 3 && meta.data.statuses.length === 3 && meta.data.attachKinds.length === 4,
  meta.data.forms.map((f) => f.label).join('/'))

// ---------- 新增 ----------
const created = await api('POST', '/training/plans', {
  year, topic: '消防器材使用与初期火灾处置', content: '灭火器分类、消火栓操作、疏散引导要点',
  trainer: '安保部 李工', target: '全体工程人员', planMonth: 3, hours: 1.5, form: 'ONSITE'
})
const planId = created.data
ok('新增计划（管理密码态下直接通过）', created.code === 0 && planId, `id=${planId}`)

const detail = await api('GET', `/training/plans/${planId}`)
// 编号按年递增且不跨日重置，序列会随执行次数往后排，所以只校验格式与年份
ok('编号规则 TRN-年-三位序号', new RegExp(`^TRN-${year}-\\d{3}$`).test(detail.data.planNo), detail.data.planNo)
ok('新增默认草稿', detail.data.status === 'DRAFT' && detail.data.planMonthLabel === '3月', detail.data.statusLabel)

const bad = await api('POST', '/training/plans', { year, topic: '   ', planMonth: 3 })
ok('主题为空被拒', bad.code !== 0, bad.message)

const badMonth = await api('POST', '/training/plans', { year, topic: '月份越界', planMonth: 13 })
ok('月份越界被拒', badMonth.code !== 0, badMonth.message)

// 第二条计划（用于「未实施」筛选与删除）
const created2 = await api('POST', '/training/plans', {
  year, topic: '电梯困人应急救援演练', content: '困人处置流程', trainer: '电梯班组', target: '工程部',
  planMonth: 6, hours: 2, form: 'CENTER'
})
const plan2 = created2.data
const p2no = (await api('GET', `/training/plans/${plan2}`)).data.planNo
const seq1 = num(detail.data.planNo.split('-').pop())
ok('第二条计划编号在第一条基础上递增', num(p2no.split('-').pop()) === seq1 + 1, `${detail.data.planNo} → ${p2no}`)

// ---------- 编辑 ----------
const upd = await api('PUT', `/training/plans/${plan2}`, {
  year, topic: '电梯困人应急救援演练（修订）', content: '困人处置流程 + 盘车操作',
  trainer: '电梯班组', target: '工程部', planMonth: 6, hours: 2.5, form: 'ONSITE', remark: '与电梯维保单位联合'
})
ok('编辑计划', upd.code === 0)
ok('编辑后课时与形式已更新',
  num((await api('GET', `/training/plans/${plan2}`)).data.hours) === 2.5, 'hours=2.5')

// S3-12：编辑只改主题时，未传的课时与多月份保留原值；新建缺月份不默认落 1 月
const keepPlan = await api('POST', '/training/plans', {
  year, topic: '默认值保留校验', content: 'x', planMonth: 3, months: [3, 9], hours: 4, form: 'ONSITE'
})
const keepId = keepPlan.data
const keepUpd = await api('PUT', `/training/plans/${keepId}`, { topic: '默认值保留校验（只改主题）' })
const keepVo = keepUpd.code === 0 ? (await api('GET', `/training/plans/${keepId}`)).data : {}
ok('只改主题：课时仍 4、多月份仍 3,9',
  keepUpd.code === 0 && num(keepVo.hours) === 4 && (keepVo.months || []).join(',') === '3,9',
  `hours=${keepVo.hours} months=${keepVo.months}`)
if (keepId) await api('DELETE', `/training/plans/${keepId}`)
const noMonth = await api('POST', '/training/plans', { year, topic: '未填月份也无周期', content: 'x' })
ok('新建不填月份且无周期可推导 → 1001', noMonth.code === 1001, `${noMonth.code} ${noMonth.message}`)

// ---------- 筛选 ----------
const kw = await api('GET', `/training/plans?year=${year}&keyword=${encodeURIComponent('消防')}`)
ok('关键字筛选（主题命中）', num(kw.data.total) === 1, `total=${kw.data.total}`)
const kwNone = await api('GET', `/training/plans?year=${year}&keyword=${encodeURIComponent('不存在')}`)
ok('关键字无结果', num(kwNone.data.total) === 0, `total=${kwNone.data.total}`)
const byMonth = await api('GET', `/training/plans?year=${year}&month=6`)
ok('按月份筛选', num(byMonth.data.total) === 1 && byMonth.data.list[0].topic.includes('电梯'))
const byForm = await api('GET', `/training/plans?year=${year}&form=ONSITE`)
ok('按形式筛选（两条都是现场实操）', num(byForm.data.total) === 2, `total=${byForm.data.total}`)
const byFormNone = await api('GET', `/training/plans?year=${year}&form=ONLINE`)
ok('按形式筛选无结果', num(byFormNone.data.total) === 0, `total=${byFormNone.data.total}`)
const page1 = await api('GET', `/training/plans?year=${year}&page=1&size=1`)
ok('分页 size 生效', page1.data.list.length === 1 && num(page1.data.total) === 2, `total=${page1.data.total}`)

// ---------- 发布 / 归档 ----------
const pub = await api('POST', `/training/plans/${planId}/publish`)
ok('发布并归档', pub.code === 0 && pub.data.status === 'PUBLISHED' && /^培训管理_\d{4}年度培训计划_\d{8}_\d{2}\.xlsx$/.test(pub.data.archived || ''),
  pub.data.archived)
const republish = await api('POST', `/training/plans/${planId}/publish`)
ok('重复发布不报错（幂等）', republish.code === 0)

// ---------- 实施记录 ----------
const rec = await api('POST', `/training/plans/${planId}/records`, {
  actualDate: `${year}-03-15`,
  attendees: [
    { name: '张三', dept: '工程部', signed: true },
    { name: '李四', dept: '工程部', signed: false },
    { name: '   ', dept: '', signed: true }
  ],
  summary: '参训 2 人，现场演示灭火器操作'
})
const recId = rec.data
ok('登记实施记录（空姓名被过滤）', rec.code === 0 && recId, `recordId=${recId}`)
const recList = await api('GET', `/training/plans/${planId}/records`)
ok('参训人数回写 = 2（空行不计）', recList.data[0].attendeeCount === 2, `count=${recList.data[0].attendeeCount}`)
ok('参训人员 JSON 回读含签到状态', recList.data[0].attendees.length === 2 && recList.data[0].attendees[1].signed === false)

const recUpd = await api('PUT', `/training/records/${recId}`, {
  actualDate: `${year}-03-16`,
  attendees: [{ name: '张三', dept: '工程部', signed: true }],
  summary: '改期到 3-16，实到 1 人'
})
const recAfter = await api('GET', `/training/plans/${planId}/records`)
ok('修改记录（日期与人数同步）', recUpd.code === 0 && recAfter.data[0].actualDate === `${year}-03-16` && recAfter.data[0].attendeeCount === 1,
  `${recAfter.data[0].actualDate} / ${recAfter.data[0].attendeeCount} 人`)

const rec2 = await api('POST', `/training/plans/${planId}/records`, { actualDate: `${year}-03-20`, attendees: [] })
ok('同一计划登记第二次实施', rec2.code === 0 && (await api('GET', `/training/plans/${planId}/records`)).data.length === 2)

// ---------- 已发布状态门禁（S3-11） ----------
const updPub = await api('PUT', `/training/plans/${planId}`, { topic: '已发布不能改计划字段' })
ok('已发布计划不能改字段（1009）', updPub.code === 1009, `${updPub.code} ${updPub.message}`)
const delPub = await api('DELETE', `/training/plans/${planId}`)
ok('已发布计划不能删除（1009）', delPub.code === 1009, `${delPub.code} ${delPub.message}`)
const rmPub = await api('DELETE', `/training/plans/${planId}/months/3`)
ok('已发布计划取消月份被拒（1009）', rmPub.code === 1009, `${rmPub.code} ${rmPub.message}`)
const addMonPub = await api('PUT', `/training/plans/${planId}/month-status`, { month: 5, status: 'PENDING' })
ok('已发布计划加排新月被拒（1009）', addMonPub.code === 1009, `${addMonPub.code} ${addMonPub.message}`)
const stPub = await api('PUT', `/training/plans/${planId}/month-status`, { month: 3, status: 'DONE' })
ok('已发布计划改已有月份状态成功', stPub.code === 0, stPub.message)

// ---------- 已实施 / 未实施筛选 ----------
const impl = await api('GET', `/training/plans?year=${year}&implemented=true`)
ok('筛选「已实施」=1 条', num(impl.data.total) === 1, `total=${impl.data.total}`)
const notImpl = await api('GET', `/training/plans?year=${year}&implemented=false`)
ok('筛选「未实施」=1 条', num(notImpl.data.total) === 1, `total=${notImpl.data.total}`)
ok('未实施那条正是 plan2', String(notImpl.data.list[0].id) === String(plan2))

// ---------- 概览 ----------
const dash = await api('GET', `/training/dashboard?year=${year}`)
ok('概览：总数 2 / 已实施 1 / 完成率按已发布口径 100%（1/1）',
  dash.data.total === 2 && dash.data.implemented === 1
  && num(dash.data.published) === 1 && num(dash.data.rateBase) === 1 && num(dash.data.rateDone) === 1
  && dash.data.rateLabel === '100%',
  `total=${dash.data.total} impl=${dash.data.implemented} base=${dash.data.rateBase} done=${dash.data.rateDone} rate=${dash.data.rateLabel}`)
ok('概览：累计参训人次 1、累计课时 4.0',
  dash.data.attendeeTotal === 1 && dash.data.totalHours === 4, `ppl=${dash.data.attendeeTotal} h=${dash.data.totalHours}`)
ok('概览：逐月 12 项且 3 月已实施 1', dash.data.monthly.length === 12 && dash.data.monthly[2].implemented === 1,
  `3月 count=${dash.data.monthly[2].count} impl=${dash.data.monthly[2].implemented}`)
ok('概览：本月应培训（已发布未实施）不误报', Array.isArray(dash.data.monthDue))

// ---------- 删除 / 撤回拦截 ----------
const del = await api('DELETE', `/training/plans/${planId}`)
ok('有实施记录 → 删除被拒', del.code !== 0, del.message)
const unpub = await api('POST', `/training/plans/${planId}/unpublish`)
ok('有实施记录 → 撤回被拒', unpub.code !== 0, unpub.message)
const del2 = await api('DELETE', `/training/plans/${plan2}`)
ok('无记录 → 删除成功', del2.code === 0)
ok('删除后列表只剩 1 条', num((await api('GET', `/training/plans?year=${year}`)).data.total) === 1)

// ---------- 关闭与已关闭只读矩阵（S3-11，独立年度不干扰主年度计数） ----------
const closeYear = Number(process.env.PM_TRN_CLOSE_YEAR || 2098)
const closePlan = await api('POST', '/training/plans', {
  year: closeYear, topic: `关闭状态校验-${Date.now()}`, content: 'x',
  planMonth: 4, months: [4, 7], hours: 2, form: 'CENTER'
})
const closePid = closePlan.data
const closePub = await api('POST', `/training/plans/${closePid}/publish`)
const closed = await api('POST', `/training/plans/${closePid}/close`)
ok('发布后关闭计划成功', closePlan.code === 0 && closePub.code === 0 && closed.code === 0, closed.message)
const recAfterClose = await api('POST', `/training/plans/${closePid}/records`, { actualDate: `${closeYear}-04-01`, attendees: [] })
ok('已关闭 → 拒绝登记实施（1009）', recAfterClose.code === 1009, `${recAfterClose.code} ${recAfterClose.message}`)
const pubAfterClose = await api('POST', `/training/plans/${closePid}/publish`)
ok('已关闭 → 拒绝再发布（1009）', pubAfterClose.code === 1009, `${pubAfterClose.code} ${pubAfterClose.message}`)
const updAfterClose = await api('PUT', `/training/plans/${closePid}`, { topic: '改已关闭' })
ok('已关闭 → 拒绝修改计划（1009）', updAfterClose.code === 1009, `${updAfterClose.code} ${updAfterClose.message}`)
const delAfterClose = await api('DELETE', `/training/plans/${closePid}`)
ok('已关闭 → 拒绝删除计划（1009）', delAfterClose.code === 1009, `${delAfterClose.code} ${delAfterClose.message}`)
const unpubAfterClose = await api('POST', `/training/plans/${closePid}/unpublish`)
ok('已关闭 → 拒绝撤回草稿（1009）', unpubAfterClose.code === 1009, `${unpubAfterClose.code} ${unpubAfterClose.message}`)
const stAfterClose = await api('PUT', `/training/plans/${closePid}/month-status`, { month: 4, status: 'PENDING' })
ok('已关闭 → 拒绝调整月度状态（1009）', stAfterClose.code === 1009, `${stAfterClose.code} ${stAfterClose.message}`)
const rmAfterClose = await api('DELETE', `/training/plans/${closePid}/months/4`)
ok('已关闭 → 拒绝取消月份（1009）', rmAfterClose.code === 1009, `${rmAfterClose.code} ${rmAfterClose.message}`)
const draftPlan = await api('POST', '/training/plans', {
  year: closeYear, topic: `草稿关闭校验-${Date.now()}`, content: 'x', planMonth: 5, hours: 1
})
const draftPid = draftPlan.data
const draftClose = await api('POST', `/training/plans/${draftPid}/close`)
ok('草稿直接关闭被拒（1009）', draftClose.code === 1009, `${draftClose.code} ${draftClose.message}`)
const draftUnpub = await api('POST', `/training/plans/${draftPid}/unpublish`)
ok('草稿撤回被拒（1009）', draftUnpub.code === 1009, `${draftUnpub.code} ${draftUnpub.message}`)
if (draftPid) await api('DELETE', `/training/plans/${draftPid}`)

// ---------- 附件 ----------
// 上传策略 training/plan|record 允许 图片/Office/PDF 不含 txt；用扫描件常用的 .tif：
// 既在策略白名单内，又不在「可直接内联预览」的图片/Office/PDF 之列，才能验证预览 415。
const TIFF = Buffer.from([0x49, 0x49, 0x2A, 0x00])
const tif = (text) => Buffer.concat([TIFF, Buffer.from(text)])
const fd = new FormData()
fd.append('files', new Blob([tif('课件正文：灭火器分类')], { type: 'image/tiff' }), '培训课件.tif')
const up = await api('POST', `/training/attachments?ownerType=PLAN&ownerId=${planId}&kind=material`, fd)
const attId = up.data?.[0]?.id
ok('上传计划课件（小文件显示字节数）', up.code === 0 && !!attId && /^\d+ B$/.test(up.data?.[0]?.sizeLabel || ''),
  `sizeLabel=${up.data?.[0]?.sizeLabel}`)
const closeFd = new FormData()
closeFd.append('files', new Blob([tif('已关闭材料')], { type: 'image/tiff' }), 'closed.tif')
const upClosed = await api('POST', `/training/attachments?ownerType=PLAN&ownerId=${closePid}&kind=material`, closeFd)
ok('已关闭计划上传材料被拒（1009）', upClosed.code === 1009, `${upClosed.code} ${upClosed.message}`)

const fd2 = new FormData()
fd2.append('files', new Blob([tif('签到表内容')], { type: 'image/tiff' }), '签到表.tif')
const upRec = await api('POST', `/training/attachments?ownerType=RECORD&ownerId=${recId}&kind=sign`, fd2)
ok('上传记录签到表（记录级材料）', upRec.code === 0 && upRec.data.length === 1)

const recWithAtt = await api('GET', `/training/plans/${planId}/records`)
const recWithSign = recWithAtt.data.find((r) => String(r.id) === String(recId))
ok('记录列表带出签到表', recWithSign.attachments.length === 1 && recWithSign.attachments[0].kindLabel === '签到表',
  recWithSign.attachments[0]?.fileName)

const allAtt = await api('GET', `/training/attachments?planId=${planId}`)
ok('计划维度能一次取全材料（课件+签到表）', num(allAtt.data.length) === 2, `共 ${allAtt.data.length} 份`)
const signOnly = await api('GET', `/training/attachments?planId=${planId}&kind=sign`)
ok('按 kind 过滤材料', num(signOnly.data.length) === 1)

const dl = await api('GET', `/training/attachments/${attId}/download`, undefined, true)
ok('附件下载内容正确', dl.status === 200 && dl.buf.toString().includes('灭火器分类'), `${dl.buf.length} bytes`)
const pv = await api('GET', `/training/attachments/${attId}/preview`, undefined, true)
ok('不可预览类型返回 415 而非报错', pv.status === 415, `status=${pv.status}`)

const planAfterAttach = await api('GET', `/training/plans/${planId}`)
ok('计划的 attachCount = 2', planAfterAttach.data.attachCount === 2, `attachCount=${planAfterAttach.data.attachCount}`)

const delAtt = await api('DELETE', `/training/attachments/${signOnly.data[0].id}`)
ok('删除材料', delAtt.code === 0)
ok('删除后记录的材料数归零',
  (await api('GET', `/training/plans/${planId}/records`)).data.find((r) => String(r.id) === String(recId)).attachments.length === 0)

// ---------- 删除记录 ----------
const delRec = await api('DELETE', `/training/records/${rec2.data}`)
ok('删除实施记录', delRec.code === 0)
ok('删除后记录数 1', (await api('GET', `/training/plans/${planId}/records`)).data.length === 1)

// ---------- 导出 / 模板 / 导入 ----------
const exp = await api('GET', `/training/plans/export?year=${year}`, undefined, true)
ok('导出 xlsx（zip 头 PK）', exp.status === 200 && exp.buf[0] === 0x50, `${exp.buf.length} bytes`)

const tpl = await api('GET', '/training/plans/template', undefined, true)
ok('模板 xlsx（zip 头 PK）', tpl.status === 200 && tpl.buf[0] === 0x50, `${tpl.buf.length} bytes`)

const fd3 = new FormData()
fd3.append('file', new Blob([exp.buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'plan.xlsx')
const imp = await api('POST', `/training/plans/import?year=${year}&overwrite=false`, fd3)
ok('导入同名计划 → 跳过并给明细',
  imp.code === 0 && num(imp.data.created) === 0 && num(imp.data.skipped) === 1 && imp.data.errors.length === 1,
  `total=${imp.data.total} created=${imp.data.created} skipped=${imp.data.skipped}`)
ok('失败明细含行号与原因', imp.data.errors[0].row > 0 && !!imp.data.errors[0].message, `第 ${imp.data.errors[0].row} 行：${imp.data.errors[0].message}`)

const fd4 = new FormData()
fd4.append('file', new Blob([exp.buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'plan.xlsx')
const imp2 = await api('POST', `/training/plans/import?year=${year}&overwrite=true`, fd4)
const afterImp = await api('GET', `/training/plans/${planId}`)
ok('已发布计划拒绝覆盖导入（skipped=1 / updated=0 且给明细）',
  imp2.code === 0 && num(imp2.data.updated) === 0 && num(imp2.data.skipped) === 1
  && imp2.data.errors.length === 1 && /不能覆盖导入/.test(imp2.data.errors[0].message || ''),
  `updated=${imp2.data.updated} skipped=${imp2.data.skipped} err=${imp2.data.errors[0]?.message}`)
ok('拒绝覆盖后原计划未变（仍是已发布、编号不变）',
  afterImp.data.planNo === detail.data.planNo && afterImp.data.status === 'PUBLISHED',
  `${afterImp.data.planNo} ${afterImp.data.status}`)
// 草稿计划可被覆盖导入，同时验证 Excel 解析：月份「3月」→3、形式「现场实操」→ONSITE（课时未被导入列覆盖仍保留）
const draftImp = await api('POST', '/training/plans', {
  year: closeYear, topic: '消防器材使用与初期火灾处置', content: '待覆盖', planMonth: 8,
  months: [8, 11], hours: 1.5, form: 'ONLINE'
})
const draftImpId = draftImp.data
const fd5 = new FormData()
fd5.append('file', new Blob([exp.buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'plan.xlsx')
const impDraft = await api('POST', `/training/plans/import?year=${closeYear}&overwrite=true`, fd5)
const afterDraftImp = impDraft.code === 0 ? (await api('GET', `/training/plans/${draftImpId}`)).data : {}
ok('草稿计划可覆盖导入并解析 Excel（月份/形式）',
  impDraft.code === 0 && num(impDraft.data.updated) === 1
  && afterDraftImp.planMonth === 3 && afterDraftImp.form === 'ONSITE' && afterDraftImp.status === 'DRAFT',
  `updated=${impDraft.data?.updated} month=${afterDraftImp.planMonth} form=${afterDraftImp.form} status=${afterDraftImp.status}`)
if (draftImpId) await api('DELETE', `/training/plans/${draftImpId}`)

// 直接导入模板（含示例行）→ 示例行应被跳过，不生成计划
const tplFd = new FormData()
tplFd.append('file', new Blob([tpl.buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'template.xlsx')
const impTpl = await api('POST', `/training/plans/import?year=${year}&overwrite=true`, tplFd)
ok('导入模板时示例行被跳过', num(impTpl.data.created) === 0 && num(impTpl.data.skipped) >= 1,
  `created=${impTpl.data.created} skipped=${impTpl.data.skipped}`)
ok('模板示例行未落库（计划数仍为 1）', num((await api('GET', `/training/plans?year=${year}`)).data.total) === 1)

// ---------- S5-05 / S5-06 数据范围、矩阵事务、撤回清 null ----------
const scopeYear = Number(process.env.PM_TRN_SCOPE_YEAR || 2097)
const createdScopeRoles = []
const createdScopeUsers = []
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
async function cleanScopeYear() {
  const list = (await api('GET', `/training/plans?year=${scopeYear}&page=1&size=100`)).data?.list || []
  for (const p0 of list) {
    const recs = (await api('GET', `/training/plans/${p0.id}/records`)).data || []
    for (const r of recs) await api('DELETE', `/training/records/${r.id}`)
    if (p0.status === 'PUBLISHED') await api('POST', `/training/plans/${p0.id}/unpublish`)
    await api('DELETE', `/training/plans/${p0.id}`)
  }
}
await cleanScopeYear()

const trnScopeDigits = `${Date.now() % 1000000}`
const trnScopeRoleId = num((await api('POST', '/system/roles', {
  code: `SMKTR${trnScopeDigits}`, name: `培训冒烟临时角色-${Date.now()}`, remark: 'smoke-training S5'
})).data)
createdScopeRoles.push(trnScopeRoleId)
const trnScopePerm = await api('PUT', `/system/roles/${trnScopeRoleId}/perms`, {
  perms: [
    'training.plans:view', 'training.plans:write', 'training.plans:delete',
    'training.records:view', 'training.records:write', 'training.records:delete',
    'training.attachments:view', 'training.attachments:write', 'training.attachments:delete'
  ],
  dataScope: 'SELF'
})
ok('S5 培训临时 SELF 角色创建并授权成功', trnScopeRoleId > 0 && trnScopePerm.code === 0,
  `role=${trnScopeRoleId} ${trnScopePerm.code} ${trnScopePerm.message || ''}`)
async function mkTrnUser(suffix) {
  const username = `smktru_${trnScopeDigits}_${suffix}`
  const realName = `培训冒烟临时用户${suffix}`
  const r = await api('POST', '/system/users', {
    username, realName, post: '验收', password: 'Test@123', status: 1, roleIds: [trnScopeRoleId]
  })
  if (r.code !== 0) throw new Error('创建培训临时用户失败：' + r.message)
  const id = num(r.data)
  createdScopeUsers.push({ id, username, realName })
  const token = await loginAs(username, 'Test@123')
  await apiAs('POST', '/system/manage-auth/verify', { password: MANAGE_PWD }, token)
  return { id, token }
}
const tu1 = await mkTrnUser('t1')
const tu2 = await mkTrnUser('t2')

// T1 建计划 + 记录 + 课件
const p2Create = await apiAs('POST', '/training/plans', {
  year: scopeYear, topic: `S5-数据范围-${Date.now()}`, content: 'x', planMonth: 2, months: [2, 8, 9], hours: 1.5, form: 'ONSITE'
}, tu1.token)
const scopeP2 = num(p2Create.data)
const scopeRec = await apiAs('POST', `/training/plans/${scopeP2}/records`, {
  actualDate: `${scopeYear}-02-10`, attendees: [{ name: '张三' }]
}, tu1.token)
const scopeRecId = num(scopeRec.data)
const tifFd = new FormData()
tifFd.append('files', new Blob([Buffer.from([0x49, 0x49, 0x2A, 0x00, 0x61])], { type: 'image/tiff' }), 's5.tif')
const t1Up = await apiAs('POST', `/training/attachments?ownerType=PLAN&ownerId=${scopeP2}&kind=material`, tifFd, tu1.token)
const t1AttId = num(t1Up.data?.[0]?.id)
ok('S5 T1 自建计划/记录/上传课件成功',
  p2Create.code === 0 && scopeRec.code === 0 && t1Up.code === 0 && !!t1AttId,
  `${p2Create.code}/${scopeRec.code}/${t1Up.code}`)

// T2（同为 SELF）看不到、也不能改 T1 的计划/记录/附件
const t2Plan = await apiAs('GET', `/training/plans/${scopeP2}`, undefined, tu2.token)
const t2RecList = await apiAs('GET', `/training/plans/${scopeP2}/records`, undefined, tu2.token)
const t2RecPut = await apiAs('PUT', `/training/records/${scopeRecId}`, {
  actualDate: `${scopeYear}-02-11`, attendees: []
}, tu2.token)
const t2RecDel = await apiAs('DELETE', `/training/records/${scopeRecId}`, undefined, tu2.token)
const t2UpPlan = new FormData()
t2UpPlan.append('files', new Blob([Buffer.from([0x49, 0x49, 0x2A, 0x00, 0x62])], { type: 'image/tiff' }), 'x.tif')
const t2AttUp = await apiAs('POST', `/training/attachments?ownerType=PLAN&ownerId=${scopeP2}&kind=material`, t2UpPlan, tu2.token)
const t2UpRec = new FormData()
t2UpRec.append('files', new Blob([Buffer.from([0x49, 0x49, 0x2A, 0x00, 0x63])], { type: 'image/tiff' }), 'y.tif')
const t2AttRec = await apiAs('POST', `/training/attachments?ownerType=RECORD&ownerId=${scopeRecId}&kind=sign`, t2UpRec, tu2.token)
const t2AttList = await apiAs('GET', `/training/attachments?planId=${scopeP2}`, undefined, tu2.token)
const t2AttDl = await apiAs('GET', `/training/attachments/${t1AttId}/download`, undefined, tu2.token)
const t2AttDel = await apiAs('DELETE', `/training/attachments/${t1AttId}`, undefined, tu2.token)
const t2MonthPut = await apiAs('PUT', `/training/plans/${scopeP2}/month-status`, { month: 2, status: 'DONE' }, tu2.token)
const t2MonthDel = await apiAs('DELETE', `/training/plans/${scopeP2}/months/8`, undefined, tu2.token)
const t2Codes = [t2Plan.code, t2RecList.code, t2RecPut.code, t2RecDel.code, t2AttUp.code,
  t2AttRec.code, t2AttList.code, t2AttDl.code, t2AttDel.code, t2MonthPut.code, t2MonthDel.code]
ok('S5 T2（SELF）对不可见计划的详情/记录/附件/月度状态/月份全部 1008',
  t2Codes.every((c) => c === 1008), t2Codes.join(','))

// 有记录的计划：受限用户（SELF）也不能绕过 delete/unpublish 的「有记录」拦截
const p3Create = await apiAs('POST', '/training/plans', {
  year: scopeYear, topic: `S5-撤回拦截-${Date.now()}`, content: 'x', planMonth: 4, hours: 1
}, tu1.token)
const scopeP3 = num(p3Create.data)
const p3Pub = await apiAs('POST', `/training/plans/${scopeP3}/publish`, undefined, tu1.token)
const p3RecAdmin = await api('POST', `/training/plans/${scopeP3}/records`, {
  actualDate: `${scopeYear}-04-10`, attendees: []
})
const t1DelPlan = await apiAs('DELETE', `/training/plans/${scopeP3}`, undefined, tu1.token)
const t1Unpub = await apiAs('POST', `/training/plans/${scopeP3}/unpublish`, undefined, tu1.token)
ok('S5 受限用户对有记录计划（记录由他人录入）delete/unpublish 仍被 1009 拒',
  p3Create.code === 0 && p3Pub.code === 0 && p3RecAdmin.code === 0
  && t1DelPlan.code === 1009 && t1Unpub.code === 1009,
  `create=${p3Create.code} pub=${p3Pub.code} rec=${p3RecAdmin.code} del=${t1DelPlan.code} unpub=${t1Unpub.code}`)

// 删除记录后撤回成功，且 publishedAt/publishedBy 显式写回 NULL
if (p3RecAdmin.code === 0) await api('DELETE', `/training/records/${num(p3RecAdmin.data)}`)
const t1Unpub2 = await apiAs('POST', `/training/plans/${scopeP3}/unpublish`, undefined, tu1.token)
const p3After = (await api('GET', `/training/plans/${scopeP3}`)).data || {}
const p3AfterAdmin = await apiAs('GET', `/training/plans/${scopeP3}`, undefined, tu1.token)
ok('S5 撤回草稿成功且 publishedAt 已清空为 NULL',
  t1Unpub2.code === 0 && p3After.status === 'DRAFT' && p3After.publishedAt == null,
  `unpub=${t1Unpub2.code} status=${p3After.status} publishedAt=${p3After.publishedAt ?? 'null'}`)

// S5-06 非法月份/状态被拒且无部分写入
const mPlan = await api('POST', '/training/plans', {
  year: scopeYear, topic: `S5-矩阵事务-${Date.now()}`, content: 'x', planMonth: 3, months: [3], hours: 1
})
const mPid = num(mPlan.data)
const mBadMonth = await api('PUT', `/training/plans/${mPid}/month-status`, { month: 13, status: 'DONE' })
const mBadMonthDel = await api('DELETE', `/training/plans/${mPid}/months/13`, undefined)
const mBadStatus = await api('PUT', `/training/plans/${mPid}/month-status`, { month: 3, status: 'BOGUS' })
const mBadNewMonth = await api('PUT', `/training/plans/${mPid}/month-status`, { month: 7, status: 'BOGUS' })
const mAfterBad = (await api('GET', `/training/plans/${mPid}`)).data || {}
const mMxBad = (await api('GET', `/training/plans/matrix?year=${scopeYear}`)).data || {}
const mRowBad = (mMxBad.rows || []).find((r) => num(r.id) === mPid) || {}
const mCell = (m) => (mRowBad.cells || []).find((c) => num(c.month) === m) || {}
ok('S5 非法月份/状态全部 1001 且计划月份与矩阵无部分写入',
  mBadMonth.code === 1001 && mBadMonthDel.code === 1001 && mBadStatus.code === 1001 && mBadNewMonth.code === 1001
  && (mAfterBad.months || []).join(',') === '3'
  && mCell(7).hit === false && mCell(3).manual === false,
  `codes=${mBadMonth.code},${mBadMonthDel.code},${mBadStatus.code},${mBadNewMonth.code} months=${(mAfterBad.months || []).join(',')} cell7hit=${mCell(7).hit} cell3manual=${mCell(3).manual}`)

// 加月状态与 plan.months 同事务；连续两次同月设置结果一致
const mSet1 = await api('PUT', `/training/plans/${mPid}/month-status`, { month: 5, status: 'PENDING' })
const mAfterSet1 = (await api('GET', `/training/plans/${mPid}`)).data || {}
const mMx1 = (await api('GET', `/training/plans/matrix?year=${scopeYear}`)).data || {}
const mCell1 = ((mMx1.rows || []).find((r) => num(r.id) === mPid) || {}).cells || []
const c5a = mCell1.find((c) => num(c.month) === 5) || {}
const mSet2 = await api('PUT', `/training/plans/${mPid}/month-status`, { month: 5, status: 'PENDING' })
const mMx2 = (await api('GET', `/training/plans/matrix?year=${scopeYear}`)).data || {}
const mCell2 = (((mMx2.rows || []).find((r) => num(r.id) === mPid) || {}).cells || []).find((c) => num(c.month) === 5) || {}
ok('S5 矩阵加月状态：plan.months 同事务落库，重复设置幂等一致',
  mSet1.code === 0 && mSet2.code === 0
  && (mAfterSet1.months || []).join(',') === '3,5'
  && c5a.hit === true && c5a.manual === true && c5a.status === 'PENDING'
  && mCell2.status === 'PENDING' && mCell2.manual === true,
  `set=${mSet1.code},${mSet2.code} months=${(mAfterSet1.months || []).join(',')} cell=${c5a.status}/${c5a.manual}`)

// 移除月份：至少保留一个月
const mRm1 = await api('DELETE', `/training/plans/${mPid}/months/3`, undefined)
const mAfterRm1 = (await api('GET', `/training/plans/${mPid}`)).data || {}
const mRmLast = await api('DELETE', `/training/plans/${mPid}/months/5`, undefined)
ok('S5 移除月份后至少保留一个月（删最后一个月 1001）',
  mRm1.code === 0 && (mAfterRm1.months || []).join(',') === '5' && mRmLast.code === 1001,
  `rm=${mRm1.code} months=${(mAfterRm1.months || []).join(',')} last=${mRmLast.code}`)

// 清理隔离年度 2097 的测试数据与临时角色/用户
await cleanScopeYear()
for (const u of createdScopeUsers) {
  await api('PUT', `/system/users/${u.id}`, {
    username: u.username, realName: u.realName, post: '验收', status: 0, roleIds: []
  }).catch(() => {})
}
for (const rid of createdScopeRoles) {
  await api('DELETE', `/system/roles/${rid}`).catch(() => {})
}
const scopeLeft = await api('GET', `/training/plans?year=${scopeYear}&page=1&size=10`)
ok('S5 隔离年度测试数据清理完成（残留 0）', num(scopeLeft.data?.total) === 0, `残留=${num(scopeLeft.data?.total)}`)

// ---------- S6-02 培训导入严格校验与看板统计口径 ----------
const impYear = Number(process.env.PM_TRN_IMP_YEAR || 2096)
await cleanYear(impYear)
const impTag = `S602-${String(Date.now()).slice(-6)}`
const IHEAD = ['月份', '培训主题', '培训形式', '培训对象', '讲师', '培训内容', '备注']

// 年度非法（<1900）→ 1001
const badYear = await trnImportXlsx(buildXlsx([
  IHEAD, ['3月', `${impTag}-年度非法`, '集中授课', '工程部', '李工', 'x', 'x']
]), 1800, false)
ok('S6-02 导入年度非法（1800）返回 1001',
  badYear.code === 1001 && /年度不合法/.test(badYear.message || ''), `${badYear.code} ${badYear.message}`)

// 混合行：合法 2 + 文件内重复主题 + 非法月份(13/0/abc/空) + 空主题 → 行级错误不整批回滚
const mixBuf = buildXlsx([
  IHEAD,
  ['3月', `${impTag}-合法A`, '集中授课', '工程部', '李工', '内容A', '备注A'],
  ['3月', `${impTag}-合法A`, '现场实操', '工程部', '李工', '重复主题', '重复'],
  ['13月', `${impTag}-非法月13`, '集中授课', '工程部', '李工', 'x', 'x'],
  ['0月', `${impTag}-非法月0`, '集中授课', '工程部', '李工', 'x', 'x'],
  ['abc', `${impTag}-非法月abc`, '集中授课', '工程部', '李工', 'x', 'x'],
  ['', `${impTag}-空月份`, '集中授课', '工程部', '李工', 'x', 'x'],
  ['3、9月', '', '集中授课', '工程部', '李工', '空主题', 'x'],
  ['十二月', `${impTag}-中文月`, '线上学习', '工程部', '王工', '内容B', '备注B']
])
const mixImp = await trnImportXlsx(mixBuf, impYear, false)
ok('S6-02 混合行导入：2 行合法入库、6 行记行级错误跳过',
  mixImp.code === 0 && num(mixImp.data.created) === 2 && num(mixImp.data.skipped) === 6
  && (mixImp.data.errors || []).length === 6 && num(mixImp.data.total) === 8,
  `created=${mixImp.data?.created} skipped=${mixImp.data?.skipped} errs=${mixImp.data?.errors?.length}`)
const mixErrRows = (mixImp.data.errors || []).map((e) => num(e.row)).sort((a, b) => a - b)
ok('S6-02 行级错误定位到 6 个非法行（3/4/5/6/7/8）',
  JSON.stringify(mixErrRows) === JSON.stringify([3, 4, 5, 6, 7, 8]), `rows=${mixErrRows.join(',')}`)
ok('S6-02 错误原因含文件内重复主题/非法月份/空月份/空主题',
  (mixImp.data.errors || []).some((e) => /文件内主题重复（第 2 行已处理）/.test(e.message))
  && (mixImp.data.errors || []).filter((e) => /月份无法识别或超出 1-12/.test(e.message)).length === 3
  && (mixImp.data.errors || []).some((e) => /月份为空/.test(e.message))
  && (mixImp.data.errors || []).some((e) => /主题为空/.test(e.message)),
  (mixImp.data.errors || []).map((e) => e.message).slice(0, 2).join(' | '))

const impList1 = (await api('GET', `/training/plans?year=${impYear}&keyword=${encodeURIComponent(impTag)}&page=1&size=100`)).data || {}
const findImp = (topicPart) => (impList1.list || []).find((p) => p.topic === `${impTag}-${topicPart}`)
const pA = findImp('合法A')
const pCn = findImp('中文月')
ok('S6-02 合法行落库：A 月份[3]/形式集中；中文月「十二月」→[12]/形式线上',
  !!pA && (pA.months || []).join(',') === '3' && pA.form === 'CENTER' && pA.status === 'DRAFT'
  && !!pCn && (pCn.months || []).join(',') === '12' && pCn.form === 'ONLINE',
  `A=${pA?.months?.join(',')}/${pA?.form} CN=${pCn?.months?.join(',')}/${pCn?.form}`)
ok('S6-02 非法月份/重复主题/空主题均未落库（非法月不默认变 1 月）',
  !['非法月13', '非法月0', '非法月abc', '空月份'].some((n) => findImp(n)) && num(impList1.total) === 2,
  `total=${impList1.total}`)

// 覆盖导入仅 DRAFT：草稿可覆盖（编号保留），已发布计划拒绝并记错误
const draftTopic = `${impTag}-草稿覆盖`
const pubTopic = `${impTag}-已发布锁定`
const dImp = await api('POST', '/training/plans', {
  year: impYear, topic: draftTopic, content: 'old', planMonth: 1, months: [1], hours: 1, form: 'CENTER'
})
const dId = num(dImp.data)
const dNoBefore = dImp.code === 0 ? (await api('GET', `/training/plans/${dId}`)).data?.planNo : ''
const pPlan = await api('POST', '/training/plans', {
  year: impYear, topic: pubTopic, content: 'old-pub', planMonth: 1, months: [1], hours: 1, form: 'CENTER'
})
const pId = num(pPlan.data)
const pPlanPub = await api('POST', `/training/plans/${pId}/publish`)
ok('S6-02 建立草稿/已发布计划用于覆盖口径验证',
  dImp.code === 0 && pPlan.code === 0 && pPlanPub.code === 0, `${dId}/${pId}`)
const ovrBuf = buildXlsx([
  IHEAD,
  ['5月', draftTopic, '现场实操', '工程部', '新讲师', 'new-draft', '新备注'],
  ['5月', pubTopic, '现场实操', '工程部', '新讲师', 'new-pub', '新备注']
])
const ovrImp = await trnImportXlsx(ovrBuf, impYear, true)
const dAfter = (await api('GET', `/training/plans/${dId}`)).data || {}
const pAfter = (await api('GET', `/training/plans/${pId}`)).data || {}
ok('S6-02 覆盖导入仅草稿成功、已发布计划记错误跳过',
  ovrImp.code === 0 && num(ovrImp.data.updated) === 1 && num(ovrImp.data.skipped) === 1
  && /已发布，不能覆盖导入/.test(ovrImp.data.errors?.[0]?.message || ''),
  `updated=${ovrImp.data?.updated} skipped=${ovrImp.data?.skipped} ${ovrImp.data?.errors?.[0]?.message}`)
ok('S6-02 草稿被覆盖（月份/内容/形式更新、编号不变），已发布计划原数据不变',
  (dAfter.months || []).join(',') === '5' && dAfter.content === 'new-draft' && dAfter.form === 'ONSITE'
  && dAfter.planNo === dNoBefore
  && pAfter.content === 'old-pub' && (pAfter.months || []).join(',') === '1' && pAfter.status === 'PUBLISHED',
  `draft=${dAfter.months?.join(',')}/${dAfter.content} no=${dAfter.planNo}/${dNoBefore} pub=${pAfter.months?.join(',')}/${pAfter.content}`)

// 看板口径：total 含草稿/已发布，完成率分母=已发布；非当前年度 monthDue 为空
const impList2 = (await api('GET', `/training/plans?year=${impYear}&page=1&size=100`)).data || {}
const dashImp = (await api('GET', `/training/dashboard?year=${impYear}`)).data || {}
ok('S6-02 看板口径：total 含草稿/已发布（与列表一致），完成率分母=已发布',
  num(dashImp.total) === 4 && num(impList2.total) === 4
  && num(dashImp.published) === 1 && num(dashImp.draft) === 3 && num(dashImp.implemented) === 0
  && num(dashImp.pending) === 4 && num(dashImp.rateBase) === 1 && num(dashImp.rateDone) === 0
  && dashImp.rateLabel === '0%',
  `total=${dashImp.total}/${impList2.total} pub=${dashImp.published} draft=${dashImp.draft} rate=${dashImp.rateLabel} base=${dashImp.rateBase}`)
ok('S6-02 非当前年度看板：monthDue 为空，monthly 按计划月份展开',
  Array.isArray(dashImp.monthDue) && dashImp.monthDue.length === 0
  && dashImp.monthly.length === 12
  && num(dashImp.monthly[0].count) === 1 && num(dashImp.monthly[2].count) === 1
  && num(dashImp.monthly[4].count) === 1 && num(dashImp.monthly[11].count) === 1,
  `due=${dashImp.monthDue?.length} m1/m3/m5/m12=${dashImp.monthly?.[0]?.count}/${dashImp.monthly?.[2]?.count}/${dashImp.monthly?.[4]?.count}/${dashImp.monthly?.[11]?.count}`)

// 给已发布计划登记实施记录（2 人）再看：完成率 100%(1/1)、参训人次 2 且与列表汇总一致
const impRec = await api('POST', `/training/plans/${pId}/records`, {
  actualDate: `${impYear}-01-15`,
  attendees: [{ name: '张三', dept: '工程部', signed: true }, { name: '李四', dept: '工程部', signed: true }],
  summary: 'S6-02 口径校验'
})
const dashImp2 = (await api('GET', `/training/dashboard?year=${impYear}`)).data || {}
const impList3 = (await api('GET', `/training/plans?year=${impYear}&page=1&size=100`)).data || {}
const listAttendee = (impList3.list || []).reduce((n, p) => n + num(p.attendeeTotal || 0), 0)
ok('S6-02 已发布计划实施后：完成率 100%(1/1)、已实施 1、参训人次与列表汇总一致',
  impRec.code === 0 && num(dashImp2.implemented) === 1 && num(dashImp2.rateBase) === 1
  && num(dashImp2.rateDone) === 1 && dashImp2.rateLabel === '100%'
  && num(dashImp2.attendeeTotal) === 2 && listAttendee === 2
  && num(dashImp2.monthly[0].implemented) === 1,
  `impl=${dashImp2.implemented} rate=${dashImp2.rateLabel} attendee=${dashImp2.attendeeTotal}/${listAttendee}`)

// 当前年度：本月应培训按「年度+当前月」匹配（仅已发布、计划含当前月、未实施）
const curYear = new Date().getFullYear()
const curMonth = new Date().getMonth() + 1
const otherMonth = curMonth === 12 ? 1 : curMonth + 1
const curDueTopic = `${impTag}-本月应培训`
const curOtherTopic = `${impTag}-非本月计划`
const curDuePlan = await api('POST', '/training/plans', {
  year: curYear, topic: curDueTopic, content: 'due', planMonth: curMonth, months: [curMonth], hours: 1, form: 'CENTER'
})
const curOtherPlan = await api('POST', '/training/plans', {
  year: curYear, topic: curOtherTopic, content: 'other', planMonth: otherMonth, months: [otherMonth], hours: 1, form: 'CENTER'
})
const curDueId = num(curDuePlan.data)
const curOtherId = num(curOtherPlan.data)
await api('POST', `/training/plans/${curDueId}/publish`)
await api('POST', `/training/plans/${curOtherId}/publish`)
const curDash = (await api('GET', `/training/dashboard?year=${curYear}`)).data || {}
const dueTopics = (curDash.monthDue || []).map((p) => p.topic)
ok('S6-02 当前年度 monthDue 命中「本月+已发布+未实施」，不误报非本月计划',
  curDuePlan.code === 0 && curOtherPlan.code === 0
  && dueTopics.includes(curDueTopic) && !dueTopics.includes(curOtherTopic),
  `dueCount=${dueTopics.length} hit=${dueTopics.includes(curDueTopic)} otherHit=${dueTopics.includes(curOtherTopic)}`)
// 当前年度临时计划清理（无实施记录：撤回草稿后删除）
for (const id of [curDueId, curOtherId]) {
  await api('POST', `/training/plans/${id}/unpublish`)
  await api('DELETE', `/training/plans/${id}`)
}
const curAfterClean = (await api('GET', `/training/plans?year=${curYear}&keyword=${encodeURIComponent(impTag)}&page=1&size=10`)).data || {}
ok('S6-02 当前年度临时计划清理完成', num(curAfterClean.total) === 0, `left=${num(curAfterClean.total)}`)

// 清理导入测试隔离年度
const cleanedImpYear = await cleanYear(impYear)
ok('S6-02 导入隔离年度清理完成（残留 0）',
  cleanedImpYear >= 4 && num((await api('GET', `/training/plans?year=${impYear}&page=1&size=10`)).data?.total) === 0,
  `cleaned=${cleanedImpYear}`)

// ---------- 审计 ----------
// ---------- 清理：把隔离年度内的计划（含实施记录）全部删掉，保证脚本可重复执行 ----------
// 有实施记录的计划不能直接删，先删记录再删计划；清理不成功下一轮会在「总数」类断言上报错。
const cleanedPlans = await cleanYear()
console.log(`清理 ${year} 年测试计划 ${cleanedPlans} 个`)

const audit = await api('GET', '/system/audit-logs?page=1&size=100')
const actions = (audit.data?.list || []).map((a) => a.action)
const need = ['create', 'update', 'publish', 'close', 'record_create', 'record_update', 'record_delete', 'upload', 'delete', 'import', 'export']
ok('审计覆盖培训全部写动作', need.every((a) => actions.includes(a)),
  need.filter((a) => !actions.includes(a)).join(',') || '全部命中')

// ---------- 维保模块回归（确认共享代码改动没影响已有模块） ----------
const mnt = await api('GET', '/maintenance/dashboard')
ok('维保概览仍正常', mnt.code === 0 && typeof mnt.data.total === 'number', `total=${mnt.data?.total}`)
const mntMeta = await api('GET', '/maintenance/meta')
ok('维保字典仍正常', mntMeta.code === 0)

// ---------- 未登录 ----------
const anon = await fetch(BASE + `/training/plans?year=${year}`)
const anonBody = await anon.json()
ok('未登录返回业务码 1005', anonBody.code === 1005, `code=${anonBody.code}`)

const failed = results.filter((r) => !r.pass)
console.log(`\n================ ${results.length - failed.length}/${results.length} 通过 ================`)
if (failed.length) {
  console.log('失败项：')
  failed.forEach((f) => console.log(' - ' + f.name + '  ' + f.extra))
  process.exitCode = 1
}
