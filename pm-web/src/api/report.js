import request from '@/utils/request'

// ---------- 维保报告 ----------
export const reportPage = (params) => request.get('/maintenance/reports', { params })
export const reportGet = (id) => request.get(`/maintenance/reports/${id}`)
export const reportOptions = () => request.get('/maintenance/reports/options')
export const reportCreate = (data) => request.post('/maintenance/reports', data)
export const reportUpdate = (id, data) => request.put(`/maintenance/reports/${id}`, data)
export const reportDelete = (id) => request.delete(`/maintenance/reports/${id}`)
export const reportStatus = (id, status) =>
  request.post(`/maintenance/reports/${id}/status`, null, { params: { status } })
export const reportDuplicate = (id) => request.post(`/maintenance/reports/${id}/duplicate`)
export const reportPrefillByWork = (workId) => request.get(`/maintenance/reports/prefill/work/${workId}`)

// ---------- 设备模板 ----------
export const tplList = () => request.get('/maintenance/report-templates')
export const tplGet = (id) => request.get(`/maintenance/report-templates/${id}`)
export const tplCreate = (data) => request.post('/maintenance/report-templates', data)
export const tplUpdate = (id, data) => request.put(`/maintenance/report-templates/${id}`, data)
export const tplDelete = (id) => request.delete(`/maintenance/report-templates/${id}`)
export const tplReset = () => request.post('/maintenance/report-templates/reset')
