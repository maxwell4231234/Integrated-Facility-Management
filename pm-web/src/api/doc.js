import request, { download } from '@/utils/request'

export const meta = () => request.get('/doc/meta')
export const dashboard = () => request.get('/doc/dashboard')

// ---------------------------------------------------------------- 文件夹

export const folderTree = () => request.get('/doc/folders/tree')
export const folderCreate = (data) => request.post('/doc/folders', data)
export const folderUpdate = (id, data) => request.put(`/doc/folders/${id}`, data)
export const folderMove = (id, parentId) => request.put(`/doc/folders/${id}/move`, { parentId })
export const folderRemove = (id) => request.delete(`/doc/folders/${id}`)

// ---------------------------------------------------------------- 文件类别

export const categoryList = (all = false) => request.get('/doc/categories', { params: all ? { all: true } : {} })
export const categoryCreate = (data) => request.post('/doc/categories', data)
export const categoryUpdate = (id, data) => request.put(`/doc/categories/${id}`, data)
export const categoryRemove = (id) => request.delete(`/doc/categories/${id}`)

// ---------------------------------------------------------------- 文件台账

export const page = (params) => request.get('/doc/files', { params })
export const get = (id) => request.get(`/doc/files/${id}`)
export const create = (data) => request.post('/doc/files', data)
export const update = (id, data) => request.put(`/doc/files/${id}`, data)
export const remove = (id) => request.delete(`/doc/files/${id}`)

/** 批量移动文件到目标文件夹（folderId = 0 为根目录/未分类） */
export const moveFiles = (ids, folderId) => request.post('/doc/files/move', { ids, folderId })

export const exportLedger = (params) => download('/doc/files/export', params, '文件管理台账.xlsx')

/** 版本：列表 / 上传（版本号自动递增）/ 下载 */
export const versions = (id) => request.get(`/doc/files/${id}/versions`)

export const uploadVersion = (id, { file, changeNote }) => {
  const form = new FormData()
  form.append('file', file)
  if (changeNote) form.append('changeNote', changeNote)
  return request.post(`/doc/files/${id}/versions`, form)
}

export const downloadVersion = (id, versionId, fileName) =>
  download(`/doc/files/${id}/versions/${versionId}/file`, {}, fileName || '文件')

/** 发布（需管理密码，自动弹窗）/ 作废 */
export const publish = (id, data) => request.post(`/doc/files/${id}/publish`, data)
export const obsolete = (id, data) => request.post(`/doc/files/${id}/obsolete`, data)

/** 与维保作业匹配（预留） */
export const match = (params) => request.get('/doc/match', { params })

/**
 * 预览地址：PDF / 图片直接内联，Office 后端转 PDF。
 * 后端转换不可用时返回 204（空内容），返回 null 由调用方提示下载；
 * 独立超时 180s：Office 首次转换最多排队 30s + 转换 120s，全局 120s 会提前掐断。
 */
export async function previewBlob(id, versionId) {
  const resp = await request.get(`/doc/files/${id}/versions/${versionId}/preview`, {
    responseType: 'blob',
    timeout: 180000
  })
  const blob = resp.data
  if (!blob || blob.size === 0) {
    return null
  }
  return URL.createObjectURL(new Blob([blob], { type: blob.type || 'application/pdf' }))
}
