import request, { download } from '@/utils/request'

// ---------- 枚举字典 ----------
export const meta = () => request.get('/equipment/meta')

// ---------- 位置树 ----------
export const locationTree = (activeOnly) => request.get('/equipment/locations/tree', { params: { activeOnly } })
export const locationOptions = () => request.get('/equipment/locations/options')
export const locationCreate = (data) => request.post('/equipment/locations', data)
export const locationUpdate = (id, data) => request.put(`/equipment/locations/${id}`, data)
export const locationDelete = (id) => request.delete(`/equipment/locations/${id}`)

// ---------- 分类树 ----------
export const categoryTree = (activeOnly) => request.get('/equipment/categories/tree', { params: { activeOnly } })
export const categoryCreate = (data) => request.post('/equipment/categories', data)
export const categoryUpdate = (id, data) => request.put(`/equipment/categories/${id}`, data)
export const categoryDelete = (id) => request.delete(`/equipment/categories/${id}`)

// ---------- 设备台账 ----------
export const assetPage = (params) => request.get('/equipment/assets', { params })
export const assetOptions = (keyword) => request.get('/equipment/assets/options', { params: { keyword } })
export const assetStats = () => request.get('/equipment/assets/stats')
export const assetGet = (id) => request.get(`/equipment/assets/${id}`)
export const assetCreate = (data) => request.post('/equipment/assets', data)
export const assetUpdate = (id, data) => request.put(`/equipment/assets/${id}`, data)
export const assetDelete = (id) => request.delete(`/equipment/assets/${id}`)
export const assetChangeStatus = (id, data) => request.put(`/equipment/assets/${id}/status`, data)
export const assetMove = (id, data) => request.put(`/equipment/assets/${id}/move`, data)
export const assetMarkQr = (ids) => request.post('/equipment/assets/qr-printed', ids)

// ---------- 导入导出 / 反推 ----------
export const assetExport = (params) => download('/equipment/assets/export', params, '设备台账.xlsx')
export const assetTemplate = () => download('/equipment/assets/template', {}, '设备台账导入模板.xlsx')
export const assetImport = (file, overwrite) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/equipment/assets/import', form, { params: { overwrite } })
}
export const assetDerive = (data) => request.post('/equipment/assets/derive', data)

// ---------- 附件 ----------
export const attachList = (assetId, kind) => request.get('/equipment/attachments', { params: { assetId, kind } })
export const attachUpload = (assetId, files, kind) => {
  const form = new FormData()
  Array.from(files).forEach((f) => form.append('files', f))
  return request.post('/equipment/attachments', form, { params: { assetId, kind } })
}
export const attachDelete = (id) => request.delete(`/equipment/attachments/${id}`)

/** 附件预览 / 下载走鉴权头，用 blob 转 objectURL */
export async function attachBlobUrl(id, preview = false) {
  const resp = await request.get(`/equipment/attachments/${id}/${preview ? 'preview' : 'download'}`, {
    responseType: 'blob'
  })
  return URL.createObjectURL(resp.data)
}

export async function attachDownload(id, fileName = 'attachment') {
  const resp = await request.get(`/equipment/attachments/${id}/download`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}
