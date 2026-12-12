import http from '@/utils/http'

// ---------------------------------------------------------------- 账号
export const login = (data) => http.post('/system/auth/login', data)
export const fetchMe = () => http.get('/system/auth/me')
export const logout = () => http.post('/system/auth/logout')

// ---------------------------------------------------------------- 任务
/**
 * 移动端任务三分类（待办 / 已完成 / 超时）。
 * 一次往返拿全三个桶，弱网下少一轮就少一次转圈（后端 `/inspection/mobile/tasks`）。
 */
export const myTasks = () => http.get('/inspection/mobile/tasks')
export const taskDetail = (id) => http.get(`/inspection/tasks/${id}`)
export const taskStart = (id) => http.post(`/inspection/tasks/${id}/start`)
export const taskClaim = (id) => http.post(`/inspection/tasks/${id}/claim`)
/** 无任务时现场临时发起（plan_id 为空、source=MANUAL） */
export const createTask = (data) => http.post('/inspection/tasks', data)

// ---------------------------------------------------------------- 扫码与模板
export const scan = (code) => http.get('/inspection/mobile/scan', { params: { code } })
export const tplVersionItems = (verId) => http.get(`/inspection/templates/versions/${verId}/items`)

// ---------------------------------------------------------------- 照片与提交
export const uploadPhoto = (file, extra = {}) => {
  const form = new FormData()
  form.append('file', file)
  if (extra.takenAt) form.append('takenAt', extra.takenAt)
  if (extra.watermark) form.append('watermark', JSON.stringify(extra.watermark))
  return http.post('/inspection/photos', form, { headers: { 'Content-Type': 'multipart/form-data' } })
}

export const submitRecord = (data) => http.post('/inspection/records', data)

/** 照片预览要 Authorization 头，<img> 直连拿不到 → blob 转 objectURL（用完记得 revoke） */
export async function photoObjectUrl(photoId) {
  const resp = await http.get(`/inspection/photos/${photoId}`, { responseType: 'blob' })
  return URL.createObjectURL(resp.data)
}

// ---------------------------------------------------------------- 我的记录
export const myRecords = (params) => http.get('/inspection/records', { params })
export const recordDetail = (id) => http.get(`/inspection/records/${id}`)
