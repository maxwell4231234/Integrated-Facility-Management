import request, { download } from '@/utils/request'

export const meta = () => request.get('/contract/meta')
export const dashboard = () => request.get('/contract/dashboard')

export const page = (params) => request.get('/contract/contracts', { params })
export const get = (id) => request.get(`/contract/contracts/${id}`)
export const create = (data) => request.post('/contract/contracts', data)
export const update = (id, data) => request.put(`/contract/contracts/${id}`, data)
export const remove = (id) => request.delete(`/contract/contracts/${id}`)

/** 终止：原因必填，落终止日期，并清空关联项目的合同反写 */
export const terminate = (id, data) => request.post(`/contract/contracts/${id}/terminate`, data)

/** 批量刷新到期状态，返回 {expired, revived, changed, message} */
export const refreshStatus = () => request.post('/contract/contracts/refresh-status')

/** 即将到期清单，days 默认 90 */
export const expiring = (days) => request.get('/contract/contracts/expiring', { params: { days } })

export const itemList = (id) => request.get(`/contract/contracts/${id}/items`)
export const saveItems = (id, itemIds) => request.put(`/contract/contracts/${id}/items`, { itemIds })

export const exportLedger = (params) => download('/contract/contracts/export', params, '合同台账.xlsx')

/** 扫描件：上传 / 删除 */
export const uploadFile = (id, file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/contract/contracts/${id}/file`, form)
}
export const deleteFile = (id) => request.delete(`/contract/contracts/${id}/file`)

/** 预览 / 下载要走鉴权头，用 blob 转 objectURL；调用方负责 revoke */
export async function fileBlobUrl(id, preview = false) {
  const resp = await request.get(`/contract/contracts/${id}/file${preview ? '/preview' : ''}`, {
    responseType: 'blob',
    // 204（Office 转 PDF 失败）/ 415（格式不支持）/ 404 不按网络异常处理，交由调用方提示「请下载查看」
    validateStatus: (s) => (s >= 200 && s < 300) || s === 404 || s === 415
  })
  // 204 无内容、格式不支持或空 blob 都无法预览：返回 null，避免把空白 blob 塞进 iframe
  if (!resp || resp.status === 204 || resp.status === 404 || resp.status === 415) return null
  const blob = resp.data
  if (!blob || blob.size === 0) return null
  return URL.createObjectURL(blob)
}

export async function fileDownload(id, fileName = 'contract') {
  const resp = await request.get(`/contract/contracts/${id}/file`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}
