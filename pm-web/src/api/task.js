import request, { download } from '@/utils/request'

// ---------- 枚举字典 ----------
export const meta = () => request.get('/task/meta')

// ---------- 概览 ----------
export const dashboard = () => request.get('/task/dashboard')

// ---------- 任务台账 ----------
export const taskPage = (params) => request.get('/task/tasks', { params })
export const taskGet = (id) => request.get(`/task/tasks/${id}`)
export const taskCreate = (data) => request.post('/task/tasks', data)
export const taskUpdate = (id, data) => request.put(`/task/tasks/${id}`, data)
export const taskDelete = (id) => request.delete(`/task/tasks/${id}`)
export const taskStart = (id) => request.post(`/task/tasks/${id}/start`)
export const taskProgress = (id, data) => request.post(`/task/tasks/${id}/progress`, data)
export const taskRollback = (id, data) => request.post(`/task/tasks/${id}/progress-rollback`, data)
export const taskComplete = (id) => request.post(`/task/tasks/${id}/complete`)
export const taskCancel = (id, reason) => request.post(`/task/tasks/${id}/cancel`, null, { params: { reason } })
export const taskExpiring = (days) => request.get('/task/tasks/expiring', { params: { days } })

export const taskExport = (params) => download('/task/tasks/export', params, '工程任务台账.xlsx')
export const taskTemplate = () => download('/task/tasks/template', {}, '工程任务导入模板.xlsx')
export const taskImport = (file, overwrite = false) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/task/tasks/import', form, { params: { overwrite } })
}

// ---------- 交付物 ----------
export const deliverableList = (taskId) => request.get(`/task/tasks/${taskId}/deliverables`)
export const deliverableCreate = (taskId, data) => request.post(`/task/tasks/${taskId}/deliverables`, data)
export const deliverableUpdate = (id, data) => request.put(`/task/deliverables/${id}`, data)
export const deliverableDelete = (id) => request.delete(`/task/deliverables/${id}`)
export const deliverableSubmit = (id, file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/task/deliverables/${id}/submit`, form)
}
export const deliverableAccept = (id) => request.post(`/task/deliverables/${id}/accept`)
export const deliverableReject = (id) => request.post(`/task/deliverables/${id}/reject`)

/** 预览要带 token，走 blob，避免 <img> 无法附加鉴权头 */
export async function deliverableBlobUrl(id) {
  const resp = await request.get(`/task/deliverables/${id}/preview`, { responseType: 'blob' })
  return URL.createObjectURL(resp.data)
}

export async function deliverableDownload(id, fileName = 'deliverable') {
  const resp = await request.get(`/task/deliverables/${id}/download`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}
