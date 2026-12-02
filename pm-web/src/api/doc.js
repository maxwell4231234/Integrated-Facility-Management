import request, { download } from '@/utils/request'

export const meta = () => request.get('/doc/meta')
export const dashboard = () => request.get('/doc/dashboard')

export const page = (params) => request.get('/doc/files', { params })
export const get = (id) => request.get(`/doc/files/${id}`)
export const create = (data) => request.post('/doc/files', data)
export const update = (id, data) => request.put(`/doc/files/${id}`, data)
export const remove = (id) => request.delete(`/doc/files/${id}`)

export const exportLedger = (params) => download('/doc/files/export', params, '作业文件台账.xlsx')

/** 版本：列表 / 上传（版本号自动递增）/ 下载 */
export const versions = (id) => request.get(`/doc/files/${id}/versions`)

export const uploadVersion = (id, { file, changeNote }) => {
  const form = new FormData()
  form.append('file', file)
  if (changeNote) form.append('changeNote', changeNote)
  return request.post(`/doc/files/${id}/versions`, form)
}

export const downloadVersion = (id, versionId, fileName) =>
  download(`/doc/files/${id}/versions/${versionId}/file`, {}, fileName || '作业文件')

/** 发布（需管理密码，自动弹窗）/ 作废 */
export const publish = (id, data) => request.post(`/doc/files/${id}/publish`, data)
export const obsolete = (id, data) => request.post(`/doc/files/${id}/obsolete`, data)

/** 与维保作业匹配（预留） */
export const match = (params) => request.get('/doc/match', { params })

/**
 * 预览地址：PDF / 图片直接内联，Office 后端转 PDF。
 * 后端转换不可用时返回 204（空内容），调用方按 blob.size 判断并提示下载。
 */
export async function previewBlob(id, versionId) {
  const resp = await request.get(`/doc/files/${id}/versions/${versionId}/preview`, {
    responseType: 'blob'
  })
  const blob = resp.data
  if (!blob || blob.size === 0) {
    return null
  }
  return URL.createObjectURL(new Blob([blob], { type: blob.type || 'application/pdf' }))
}
