import request from '@/utils/request'

// ---------- 维保报告 ----------
export const reportPage = (params) => request.get('/maintenance/reports', { params })
export const reportGet = (id) => request.get(`/maintenance/reports/${id}`)
export const reportOptions = () => request.get('/maintenance/reports/options')
export const reportCreate = (data) => request.post('/maintenance/reports', data)
export const reportUpdate = (id, data) => request.put(`/maintenance/reports/${id}`, data)
export const reportDelete = (id) => request.delete(`/maintenance/reports/${id}`)
// 旧状态接口（保留兼容，新前端改用 finalize / reopen）
export const reportStatus = (id, status) =>
  request.post(`/maintenance/reports/${id}/status`, null, { params: { status } })
export const reportFinalize = (id) => request.post(`/maintenance/reports/${id}/finalize`)
export const reportReopen = (id) => request.post(`/maintenance/reports/${id}/reopen`)
// 复制报告：列表页入口已下线（改为「查看」打开归档 PDF），后端 /duplicate 接口仍保留可用
export const reportPrefillByWork = (workId) => request.get(`/maintenance/reports/prefill/work/${workId}`)

// ---------- 报告包（照片 / 项目 json / 导出 pdf 同目录） ----------
export const bundleFiles = (id) => request.get(`/maintenance/reports/${id}/bundle/files`)
export const bundlePhotos = (id) => request.get(`/maintenance/reports/${id}/bundle/photos`)
// 取包内文件二进制：拦截器对 responseType=blob 直接返回 axios response，调用方取 .data
// 注意后端鉴权失败是 HTTP 200 + {"code":1005} 的 JSON body，blob 拦截器不检查 code，
// 所以这里要把「拿回来是 JSON」识别成失败，避免把错误体当图片渲染成裂图。
export const bundleFileBlob = async (id, name) => {
  const resp = await request.get(
    `/maintenance/reports/${id}/bundle/files/${encodeURIComponent(name)}`,
    { responseType: 'blob' }
  )
  const blob = resp.data
  if (blob && blob.type && blob.type.includes('application/json')) {
    const text = await blob.text()
    let msg = '文件读取失败'
    try { msg = JSON.parse(text).message || msg } catch { /* 保留默认文案 */ }
    throw new Error(msg)
  }
  return blob
}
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
/**
 * 生成报告 PDF（后端渲染并归档，无请求体）。
 * PDF 由服务端按报告数据渲染，所以同一份报告在任何客户端生成的结果都一致。
 * 调用前必须先把报告、照片、json 存好。
 */
export const bundleGeneratePdf = (id) => request.post(`/maintenance/reports/${id}/bundle/pdf`)

// ---------- 设备模板 ----------
export const tplList = () => request.get('/maintenance/report-templates')
export const tplGet = (id) => request.get(`/maintenance/report-templates/${id}`)
export const tplCreate = (data) => request.post('/maintenance/report-templates', data)
export const tplUpdate = (id, data) => request.put(`/maintenance/report-templates/${id}`, data)
export const tplDelete = (id) => request.delete(`/maintenance/report-templates/${id}`)
export const tplReset = () => request.post('/maintenance/report-templates/reset')
