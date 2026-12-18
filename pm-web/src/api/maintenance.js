import request, { download } from '@/utils/request'

// ---------- 枚举字典 ----------
export const meta = () => request.get('/maintenance/meta')

// ---------- 首页概览 ----------
export const dashboard = (year) => request.get('/maintenance/dashboard', { params: { year } })

// ---------- 项目库 ----------
export const itemPage = (params) => request.get('/maintenance/items', { params })
export const itemGet = (id, year) => request.get(`/maintenance/items/${id}`, { params: { year } })
export const itemOptions = () => request.get('/maintenance/items/options')
export const itemCreate = (data) => request.post('/maintenance/items', data)
export const itemUpdate = (id, data) => request.put(`/maintenance/items/${id}`, data)
export const itemDelete = (id) => request.delete(`/maintenance/items/${id}`)
export const itemToggle = (id) => request.post(`/maintenance/items/${id}/toggle`)
export const itemExport = (params) => download('/maintenance/items/export', params, '年度维保计划.xlsx')
export const itemTemplate = () => download('/maintenance/items/template', {}, '年度维保计划导入模板.xlsx')

/** 排程预览：改周期/起始月/基准日时先看落点，不落库 */
export const schedulePreview = (params) => request.get('/maintenance/items/schedule-preview', { params })

// ---------- Excel 导入向导 ----------
export const importPreview = (file, year) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/maintenance/items/import/preview', form, { params: { year } })
}
export const importCommit = (data) => request.post('/maintenance/items/import/commit', data)

// ---------- 年度矩阵 ----------
export const matrix = (params) => request.get('/maintenance/schedule/matrix', { params })
export const updateCell = (data) => request.post('/maintenance/schedule/cell', data)
/** 清空某月排程：只清空白未开始作业，已完成/已登记保留；需管理密码（前端会自动弹管理密码框） */
export const clearCell = (data) => request.post('/maintenance/schedule/cell/clear', data)
export const autoSchedule = (data) => request.post('/maintenance/schedule/auto', data)

// ---------- 月度维保计划 / 作业 ----------
export const monthWorks = (params) => request.get('/maintenance/works/month', { params })
export const workGet = (id) => request.get(`/maintenance/works/${id}`)
export const workSave = (id, data) => request.put(`/maintenance/works/${id}`, data)
export const workComplete = (id, data) => request.post(`/maintenance/works/${id}/complete`, data || {})
export const workDelay = (id, data) => request.post(`/maintenance/works/${id}/delay`, data || {})
export const workUndo = (id) => request.post(`/maintenance/works/${id}/undo`)
export const workMoveWeek = (id, week) =>
  request.post(`/maintenance/works/${id}/week`, null, { params: { week } })
export const workLogs = (id) => request.get(`/maintenance/works/${id}/logs`)
export const workExport = (params) => download('/maintenance/works/export', params, '月度维保计划.xlsx')
export const dueWorks = (year, days = 7) => request.get('/maintenance/works/due', { params: { year, days } })

// ---------- 附件 ----------
export const attachList = (workId) => request.get(`/maintenance/works/${workId}/attachments`)
export const attachUpload = (workId, files, kind = 'photo') => {
  const form = new FormData()
  Array.from(files).forEach((f) => form.append('files', f))
  return request.post(`/maintenance/works/${workId}/attachments`, form, { params: { kind } })
}
export const attachDelete = (id) => request.delete(`/maintenance/work-attachments/${id}`)

/** 附件需要带 token，图片/PDF 预览走 blob，避免 <img> 无法带鉴权头 */
export async function attachBlobUrl(id) {
  const resp = await request.get(`/maintenance/work-attachments/${id}/preview`, { responseType: 'blob' })
  return URL.createObjectURL(resp.data)
}

export async function attachDownload(id, fileName = 'attachment') {
  const resp = await request.get(`/maintenance/work-attachments/${id}/download`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}
