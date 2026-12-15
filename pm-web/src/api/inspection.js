import request, { download } from '@/utils/request'

// ---------- 元数据（字典 / 下拉 / 角标） ----------
export const insDicts = () => request.get('/inspection/meta/dicts')
export const insGroupOptions = () => request.get('/inspection/meta/groups')
export const insTemplateOptions = () => request.get('/inspection/meta/templates')
export const insItemOptions = (itemType) => request.get('/inspection/meta/items', { params: { itemType } })
export const insTodoCount = () => request.get('/inspection/meta/todo-count')

// ---------- 分组 ----------
export const insGroupPage = (params) => request.get('/inspection/groups', { params })
export const insGroupGet = (id) => request.get(`/inspection/groups/${id}`)
export const insGroupCreate = (data) => request.post('/inspection/groups', data)
export const insGroupUpdate = (id, data) => request.put(`/inspection/groups/${id}`, data)
export const insGroupDelete = (id) => request.delete(`/inspection/groups/${id}`)

// ---------- 项目库 ----------
export const insItemPage = (params) => request.get('/inspection/items', { params })
export const insItemGet = (id) => request.get(`/inspection/items/${id}`)
export const insItemCreate = (data) => request.post('/inspection/items', data)
export const insItemUpdate = (id, data) => request.put(`/inspection/items/${id}`, data)
export const insItemDisable = (id) => request.put(`/inspection/items/${id}/disable`)
export const insItemEnable = (id) => request.put(`/inspection/items/${id}/enable`)
export const insItemDelete = (id) => request.delete(`/inspection/items/${id}`)

// ---------- 模板与版本 ----------
export const insTplPage = (params) => request.get('/inspection/templates', { params })
export const insTplGet = (id) => request.get(`/inspection/templates/${id}`)
export const insTplCreate = (data) => request.post('/inspection/templates', data)
export const insTplUpdate = (id, data) => request.put(`/inspection/templates/${id}`, data)
export const insTplDelete = (id) => request.delete(`/inspection/templates/${id}`)
export const insTplVersions = (tplId) => request.get(`/inspection/templates/${tplId}/versions`)
export const insTplCreateVersion = (tplId) => request.post(`/inspection/templates/${tplId}/versions`)
export const insVerItems = (verId) => request.get(`/inspection/templates/versions/${verId}/items`)
export const insVerSaveItems = (verId, items) => request.put(`/inspection/templates/versions/${verId}/items`, items)
export const insVerPublish = (verId, data) => request.post(`/inspection/templates/versions/${verId}/publish`, data)
export const insVerArchive = (verId) => request.post(`/inspection/templates/versions/${verId}/archive`)

// ---------- 计划 ----------
export const insPlanPage = (params) => request.get('/inspection/plans', { params })
export const insPlanOptions = () => request.get('/inspection/plans/options')
export const insPlanGet = (id) => request.get(`/inspection/plans/${id}`)
export const insPlanCreate = (data) => request.post('/inspection/plans', data)
export const insPlanUpdate = (id, data) => request.put(`/inspection/plans/${id}`, data)
export const insPlanSetActive = (id, active) => request.put(`/inspection/plans/${id}/active`, null, { params: { active } })
export const insPlanDelete = (id) => request.delete(`/inspection/plans/${id}`)

// ---------- 任务 ----------
export const insTaskPage = (params) => request.get('/inspection/tasks', { params })
export const insTaskGet = (id) => request.get(`/inspection/tasks/${id}`)
/** 手工补跑生成（幂等，重复调不会重复建） */
export const insTaskGenerate = (date) => request.post('/inspection/tasks/generate', null, { params: { date } })
export const insTaskCountByPlan = (date) => request.get('/inspection/tasks/count-by-plan', { params: { date } })
/** 现场手工发起任务：plan_id 为空、source=MANUAL */
export const insTaskCreate = (data) => request.post('/inspection/tasks', data)
export const insTaskClaim = (id) => request.post(`/inspection/tasks/${id}/claim`)
export const insTaskTransfer = (id, toUserId, note) =>
  request.post(`/inspection/tasks/${id}/transfer`, null, { params: { toUserId, note } })
export const insTaskStart = (id) => request.post(`/inspection/tasks/${id}/start`)
/** 作废 / 强制释放需管理态：后端返回 1002 时 request 层自动弹管理密码并重放 */
export const insTaskVoid = (id, reason) =>
  request.post(`/inspection/tasks/${id}/void`, null, { params: { reason } })
export const insTaskRelease = (id, note) =>
  request.post(`/inspection/tasks/${id}/release`, null, { params: { note } })

// ---------- 记录（S4-04 提交 / S4-07 查询与修订） ----------
/** 列表：默认只返回未被修订的最新版本，includeHistory=1 才带旧版 */
export const insRecordPage = (params) => request.get('/inspection/records', { params })
export const insRecordGet = (id) => request.get(`/inspection/records/${id}`)
/** 修订需管理态：后端返回 1002 时 request 层自动弹管理密码并重放 */
export const insRecordRevise = (id, data) => request.post(`/inspection/records/${id}/revise`, data)

/**
 * 照片预览地址。预览接口要 Authorization 头，`<img src>` 直连拿不到（会被 401 挡掉），
 * 所以先按 blob 拉回来再转 objectURL —— 与项目/合同的附件预览同一套做法。
 */
export async function insPhotoObjectUrl(photoId) {
  const resp = await request.get(`/inspection/photos/${photoId}`, { responseType: 'blob' })
  return URL.createObjectURL(resp.data)
}

// ---------- 二维码 ----------
export const insQrCode = (assetId) => request.get(`/inspection/qr/asset/${assetId}`)
export const insQrBatch = (assetIds) => request.post('/inspection/qr/batch', assetIds)
export const insQrScan = (code) => request.get('/inspection/qr/scan', { params: { code } })
export const insQrRegenerate = (assetId) => request.post(`/inspection/qr/asset/${assetId}/regenerate`)

// ---------- 后台作业（立刻跑一次） ----------
export const insJobRunOverdue = () => request.post('/inspection/jobs/overdue/run')
export const insJobRunDeviceSweep = () => request.post('/inspection/jobs/device-sweep/run')
/** 异常升级作业立刻跑一次：到期未关闭的异常单打 escalated_at 标（幂等） */
export const insJobRunIssueEscalate = () => request.post('/inspection/jobs/issues/run')

// ---------- 异常单（S6） ----------
export const insIssuePage = (params) => request.get('/inspection/issues', { params })
export const insIssueGet = (id) => request.get(`/inspection/issues/${id}`)
/** 人工上报：{ targetId, title, description, level }，source 固定 MANUAL */
export const insIssueCreate = (data) => request.post('/inspection/issues', data)

/** 状态机六个动作：ack / start / resolve / close / reject / cancel；非法迁移后端返回 13011 */
export const insIssueAck = (id, data) => request.post(`/inspection/issues/${id}/ack`, data || {})
export const insIssueStart = (id, data) => request.post(`/inspection/issues/${id}/start`, data || {})
export const insIssueResolve = (id, data) => request.post(`/inspection/issues/${id}/resolve`, data || {})
export const insIssueClose = (id, data) => request.post(`/inspection/issues/${id}/close`, data || {})
export const insIssueReject = (id, data) => request.post(`/inspection/issues/${id}/reject`, data || {})
export const insIssueCancel = (id, data) => request.post(`/inspection/issues/${id}/cancel`, data || {})

// ---------- 点检报表（S7） ----------
/** 5 张报表：completion / timeliness / abnormal / timeout / staff；返回 { columns, rows, summary } */
export const insReport = (type, params) => request.get(`/inspection/reports/${type}`, { params })
/** 导出 Excel：字段与列表同源（后端同一份列定义），文件名取响应头 */
export const insReportExport = (type, params, fallbackName) =>
  download(`/inspection/reports/${type}/export`, params, fallbackName || '点检报表.xlsx')
