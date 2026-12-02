import request, { download } from '@/utils/request'

// ---------- 枚举字典 ----------
export const meta = () => request.get('/training/meta')

// ---------- 概览 ----------
export const dashboard = (year) => request.get('/training/dashboard', { params: { year } })

// ---------- 年度培训计划 ----------
export const planPage = (params) => request.get('/training/plans', { params })
export const planGet = (id) => request.get(`/training/plans/${id}`)
export const planCreate = (data) => request.post('/training/plans', data)
export const planUpdate = (id, data) => request.put(`/training/plans/${id}`, data)
export const planDelete = (id) => request.delete(`/training/plans/${id}`)

/** 发布：置「已发布」并归档当年计划 */
export const planPublish = (id) => request.post(`/training/plans/${id}/publish`)
export const planClose = (id) => request.post(`/training/plans/${id}/close`)
export const planUnpublish = (id) => request.post(`/training/plans/${id}/unpublish`)

export const planExport = (params) => download('/training/plans/export', params, '年度培训计划.xlsx')
export const planTemplate = () => download('/training/plans/template', {}, '年度培训计划导入模板.xlsx')

// ---------- 排期矩阵（主题 × 12 月） ----------
/** 年度培训计划矩阵：一次返回全年所有行 + 逐月汇总 */
export const planMatrix = (params) => request.get('/training/plans/matrix', { params })

/**
 * 改某计划某月的状态。
 * status 传 '' 表示恢复自动推导（有记录=完成，月份已过=逾期，未到=待开始）。
 */
export const planUpdateMonthStatus = (id, data) => request.put(`/training/plans/${id}/month-status`, data)

/** 把某个月从计划的培训月份里摘掉（至少保留一个月） */
export const planRemoveMonth = (id, month) => request.delete(`/training/plans/${id}/months/${month}`)

/** 导入：一次上传直接落库，返回 {created, updated, skipped, total, errors[]} */
export const planImport = (file, year, overwrite = false) => {
  const form = new FormData()
  form.append('file', file)
  return request.post('/training/plans/import', form, { params: { year, overwrite } })
}

// ---------- 实施记录 ----------
export const recordList = (planId) => request.get(`/training/plans/${planId}/records`)
export const recordCreate = (planId, data) => request.post(`/training/plans/${planId}/records`, data)
export const recordUpdate = (id, data) => request.put(`/training/records/${id}`, data)
export const recordDelete = (id) => request.delete(`/training/records/${id}`)

// ---------- 材料（课件 / 签到表 / 照片） ----------
export const attachList = (planId, kind) => request.get('/training/attachments', { params: { planId, kind } })

/**
 * 上传。ownerType=PLAN 时 ownerId 传计划 id；ownerType=RECORD 时传记录 id。
 */
export const attachUpload = (ownerType, ownerId, files, kind = 'other') => {
  const form = new FormData()
  Array.from(files).forEach((f) => form.append('files', f))
  return request.post('/training/attachments', form, { params: { ownerType, ownerId, kind } })
}

export const attachDelete = (id) => request.delete(`/training/attachments/${id}`)

/** 预览/下载要带 token，走 blob，避免 <img> 无法附加鉴权头 */
export async function attachBlobUrl(id) {
  const resp = await request.get(`/training/attachments/${id}/preview`, { responseType: 'blob' })
  return URL.createObjectURL(resp.data)
}

export async function attachDownload(id, fileName = 'attachment') {
  const resp = await request.get(`/training/attachments/${id}/download`, { responseType: 'blob' })
  const link = document.createElement('a')
  const href = URL.createObjectURL(resp.data)
  link.href = href
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}
