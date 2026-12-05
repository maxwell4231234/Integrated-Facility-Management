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

// ---------- 报告包（照片 / 项目 json / 导出 pdf 同目录） ----------
export const bundleFiles = (id) => request.get(`/maintenance/reports/${id}/bundle/files`)
export const bundlePhotos = (id) => request.get(`/maintenance/reports/${id}/bundle/photos`)
export const bundleUploadPhoto = (id, pageNo, slotNo, file) => {
  const fd = new FormData()
  fd.append('file', file)
  return request.post(`/maintenance/reports/${id}/bundle/photos`, fd, {
    params: { pageNo, slotNo }
  })
}
export const bundleDeletePhoto = (id, pageNo, slotNo) =>
  request.delete(`/maintenance/reports/${id}/bundle/photos`, { params: { pageNo, slotNo } })
export const bundleSaveJson = (id, blob) => {
  const fd = new FormData()
  fd.append('file', blob, 'report.json')
  return request.post(`/maintenance/reports/${id}/bundle/json`, fd)
}
export const bundleSavePdf = (id, blob) => {
  const fd = new FormData()
  fd.append('file', blob, 'report.pdf')
  return request.post(`/maintenance/reports/${id}/bundle/pdf`, fd)
}

// ---------- 设备模板 ----------
export const tplList = () => request.get('/maintenance/report-templates')
export const tplGet = (id) => request.get(`/maintenance/report-templates/${id}`)
export const tplCreate = (data) => request.post('/maintenance/report-templates', data)
export const tplUpdate = (id, data) => request.put(`/maintenance/report-templates/${id}`, data)
export const tplDelete = (id) => request.delete(`/maintenance/report-templates/${id}`)
export const tplReset = () => request.post('/maintenance/report-templates/reset')
