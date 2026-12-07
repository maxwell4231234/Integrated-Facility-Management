import request, { download } from '@/utils/request'

// ---------- 主档 ----------
export const supplierPage = (params) => request.get('/supplier/suppliers', { params })
export const supplierAll = (includeAll = false) => request.get('/supplier/suppliers/all', { params: { includeAll } })
export const supplierGet = (id) => request.get(`/supplier/suppliers/${id}`)
export const supplierCheck = (params) => request.get('/supplier/suppliers/check', { params })
export const supplierCreate = (data) => request.post('/supplier/suppliers', data)
export const supplierUpdate = (id, data) => request.put(`/supplier/suppliers/${id}`, data)
export const supplierDelete = (id) => request.delete(`/supplier/suppliers/${id}`)
export const supplierChangeStatus = (id, data) => request.post(`/supplier/suppliers/${id}/status`, data)
export const supplierStatusLogs = (id) => request.get(`/supplier/suppliers/${id}/status-logs`)
export const supplierContracts = (id) => request.get(`/supplier/suppliers/${id}/contracts`)

// ---------- 资质证照 ----------
export const qualList = (supplierId) => request.get('/supplier/qualifications', { params: { supplierId } })
export const qualGet = (id) => request.get(`/supplier/qualifications/${id}`)
export const qualCreate = (supplierId, data) => request.post('/supplier/qualifications', data, { params: { supplierId } })
export const qualUpdate = (id, data) => request.put(`/supplier/qualifications/${id}`, data)
export const qualDelete = (id) => request.delete(`/supplier/qualifications/${id}`)
export const qualUpload = (id, file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/supplier/qualifications/${id}/file`, form)
}
export const qualExpiring = (days = 30) => request.get('/supplier/expiring-qualifications', { params: { days } })

/** 预览/下载要带 token，走 blob 再开新窗口，不能用裸 <a href> */
export async function qualBlobUrl(id) {
  const resp = await request.get(`/supplier/qualifications/${id}/preview`, { responseType: 'blob' })
  return resp.data && resp.data.size > 0 ? URL.createObjectURL(resp.data) : null
}

export async function qualDownload(id, fileName = 'qualification') {
  const resp = await request.get(`/supplier/qualifications/${id}/download`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}

// ---------- 联系人 ----------
export const contactList = (supplierId) => request.get('/supplier/contacts', { params: { supplierId } })
export const contactCreate = (supplierId, data) => request.post('/supplier/contacts', data, { params: { supplierId } })
export const contactUpdate = (id, data) => request.put(`/supplier/contacts/${id}`, data)
export const contactSetPrimary = (id) => request.put(`/supplier/contacts/${id}/primary`)
export const contactDelete = (id) => request.delete(`/supplier/contacts/${id}`)

// ---------- 履约评价 ----------
export const evalList = (params) => request.get('/supplier/evaluations', { params })
export const evalCreate = (data) => request.post('/supplier/evaluations', data)
export const evalDelete = (id) => request.delete(`/supplier/evaluations/${id}`)

// ---------- 概览 / 导入导出 ----------
export const dashboard = () => request.get('/supplier/dashboard')
export const meta = () => request.get('/supplier/meta')
export const supplierExport = (params) => download('/supplier/export', params, '供应商台账.xlsx')
export const supplierTemplate = () => download('/supplier/template', {}, '供应商导入模板.xlsx')
export const supplierImport = (file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/supplier/import', form)
}
