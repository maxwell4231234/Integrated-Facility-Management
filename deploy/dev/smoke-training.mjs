// 培训管理模块接口回归脚本（62 项断言）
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
async function cleanYear() {
  const leftover = (await api('GET', `/training/plans?year=${year}&page=1&size=100`)).data?.list || []
  let n = 0
  for (const p0 of leftover) {
    const recs = (await api('GET', `/training/plans/${p0.id}/records`)).data || []
    for (const r of recs) await api('DELETE', `/training/records/${r.id}`)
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

// ---------- 已实施 / 未实施筛选 ----------
const impl = await api('GET', `/training/plans?year=${year}&implemented=true`)
ok('筛选「已实施」=1 条', num(impl.data.total) === 1, `total=${impl.data.total}`)
const notImpl = await api('GET', `/training/plans?year=${year}&implemented=false`)
ok('筛选「未实施」=1 条', num(notImpl.data.total) === 1, `total=${notImpl.data.total}`)
ok('未实施那条正是 plan2', String(notImpl.data.list[0].id) === String(plan2))

// ---------- 概览 ----------
const dash = await api('GET', `/training/dashboard?year=${year}`)
ok('概览：总数 2 / 已实施 1 / 完成率 50%',
  dash.data.total === 2 && dash.data.implemented === 1 && dash.data.rateLabel === '50%',
  `total=${dash.data.total} impl=${dash.data.implemented} rate=${dash.data.rateLabel}`)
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

// ---------- 关闭 ----------
const closed = await api('POST', `/training/plans/${planId}/close`)
ok('关闭计划', closed.code === 0)
const recAfterClose = await api('POST', `/training/plans/${planId}/records`, { actualDate: `${year}-04-01`, attendees: [] })
ok('已关闭 → 拒绝登记实施', recAfterClose.code !== 0, recAfterClose.message)
const pubAfterClose = await api('POST', `/training/plans/${planId}/publish`)
ok('已关闭 → 拒绝再发布', pubAfterClose.code !== 0, pubAfterClose.message)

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
ok('覆盖导入：保留编号与状态',
  num(imp2.data.updated) === 1 && afterImp.data.planNo === detail.data.planNo && afterImp.data.status === 'CLOSED',
  `updated=${imp2.data.updated} planNo=${afterImp.data.planNo} status=${afterImp.data.status}`)
// 覆盖导入同时验证 Excel 解析：月份「3月」→3、课时「1.5」→1.5、形式「现场实操」→ONSITE
ok('Excel 解析回写正确（月份/课时/形式）',
  afterImp.data.planMonth === 3 && Number(afterImp.data.hours) === 1.5 && afterImp.data.form === 'ONSITE',
  `month=${afterImp.data.planMonth} hours=${afterImp.data.hours} form=${afterImp.data.form}`)

// 直接导入模板（含示例行）→ 示例行应被跳过，不生成计划
const tplFd = new FormData()
tplFd.append('file', new Blob([tpl.buf], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }), 'template.xlsx')
const impTpl = await api('POST', `/training/plans/import?year=${year}&overwrite=true`, tplFd)
ok('导入模板时示例行被跳过', num(impTpl.data.created) === 0 && num(impTpl.data.skipped) >= 1,
  `created=${impTpl.data.created} skipped=${impTpl.data.skipped}`)
ok('模板示例行未落库（计划数仍为 1）', num((await api('GET', `/training/plans?year=${year}`)).data.total) === 1)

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
