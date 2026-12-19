import request, { download } from '@/utils/request'

export const meta = () => request.get('/project/meta')
export const dashboard = () => request.get('/project/dashboard')

export const page = (params) => request.get('/project/projects', { params })
export const get = (id) => request.get(`/project/projects/${id}`)
export const create = (data) => request.post('/project/projects', data)
export const update = (id, data) => request.put(`/project/projects/${id}`, data)
export const remove = (id) => request.delete(`/project/projects/${id}`)
/** 验收：已完工 → 已验收（终态），无需回传整张表单 */
export const accept = (id) => request.post(`/project/projects/${id}/accept`)

export const exportLedger = (params) => download('/project/projects/export', params, '工程台账.xlsx')

/** 进度上报：只能递增，返回 {progress, status, versionNo, archived} */
export const reportProgress = (id, data) => request.post(`/project/projects/${id}/progress`, data)
/** 进度回退：需管理密码 + 原因 */
export const adjustProgress = (id, data) => request.post(`/project/projects/${id}/progress/adjust`, data)
export const progressList = (id) => request.get(`/project/projects/${id}/progress`)

/** 现场照片：先上传拿相对路径，再随上报提交 */
export const uploadPhoto = (id, file) => {
  const form = new FormData()
  form.append('file', file)
  return request.post(`/project/projects/${id}/photos`, form)
}

/** 照片 / 资料预览与下载要走鉴权头，统一用 blob 转 objectURL，调用方负责 revoke */
export async function photoUrl(id, path) {
  const resp = await request.get(`/project/projects/${id}/photos`, {
    params: { path },
    responseType: 'blob'
  })
  return URL.createObjectURL(resp.data)
}

export const docList = (id) => request.get(`/project/projects/${id}/docs`)
export const missingDocs = (id) => request.get(`/project/projects/${id}/docs/missing`)

export const uploadDoc = (id, { category, remark, file }) => {
  const form = new FormData()
  form.append('category', category)
  if (remark) form.append('remark', remark)
  form.append('file', file)
  return request.post(`/project/projects/${id}/docs`, form)
}
export const removeDoc = (id, docId) => request.delete(`/project/projects/${id}/docs/${docId}`)

export async function docBlobUrl(id, docId, preview = false) {
  const resp = await request.get(
    `/project/projects/${id}/docs/${docId}${preview ? '/preview' : '/file'}`,
    { responseType: 'blob' }
  )
  return URL.createObjectURL(resp.data)
}
