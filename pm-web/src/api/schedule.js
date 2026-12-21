import request, { download } from '@/utils/request'

// ============================================================ 元数据
export const getMeta = () => request.get('/schedule/meta')
export const getLabels = () => request.get('/schedule/meta/labels')

// ============================================================ 基础资料
export const teamList = () => request.get('/schedule/teams')
export const teamCreate = (data) => request.post('/schedule/teams', data)
export const teamUpdate = (id, data) => request.put(`/schedule/teams/${id}`, data)
export const teamDelete = (id) => request.delete(`/schedule/teams/${id}`)

export const qualList = () => request.get('/schedule/qualifications')
export const qualCreate = (data) => request.post('/schedule/qualifications', data)
export const qualUpdate = (id, data) => request.put(`/schedule/qualifications/${id}`, data)
export const qualDelete = (id) => request.delete(`/schedule/qualifications/${id}`)

export const shiftList = (params) => request.get('/schedule/shifts', { params })
export const shiftCreate = (data) => request.post('/schedule/shifts', data)
export const shiftUpdate = (id, data) => request.put(`/schedule/shifts/${id}`, data)
export const shiftDelete = (id) => request.delete(`/schedule/shifts/${id}`)

export const positionList = (params) => request.get('/schedule/positions', { params })
export const positionCreate = (data) => request.post('/schedule/positions', data)
export const positionUpdate = (id, data) => request.put(`/schedule/positions/${id}`, data)
export const positionDelete = (id) => request.delete(`/schedule/positions/${id}`)

export const personList = (params) => request.get('/schedule/persons', { params })
export const personGet = (id) => request.get(`/schedule/persons/${id}`)
export const personCreate = (data) => request.post('/schedule/persons', data)
export const personUpdate = (id, data) => request.put(`/schedule/persons/${id}`, data)
export const personDelete = (id) => request.delete(`/schedule/persons/${id}`)
export const userOptions = () => request.get('/schedule/persons/user-options')
export const personTemplate = () => download('/schedule/persons/template', {}, '排班人员导入模板.xlsx')

export function personImport(file, overwrite = false) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/schedule/persons/import', form, { params: { overwrite } })
}

// ============================================================ 规则
export const ruleList = (scope) => request.get('/schedule/rules', { params: { scope } })
export const ruleCreate = (data) => request.post('/schedule/rules', data)
export const ruleUpdate = (id, data) => request.put(`/schedule/rules/${id}`, data)
export const ruleDelete = (id) => request.delete(`/schedule/rules/${id}`)
export const ruleTest = (data) => request.post('/schedule/rules/test', data)
export const ruleWeights = () => request.get('/schedule/rules/weights')
export const ruleWeightsSave = (data) => request.put('/schedule/rules/weights', data)

// ============================================================ 覆盖需求 / 节假日
export const demandList = (params) => request.get('/schedule/demands', { params })
export const demandCreate = (data) => request.post('/schedule/demands', data)
export const demandUpdate = (id, data) => request.put(`/schedule/demands/${id}`, data)
export const demandDelete = (id) => request.delete(`/schedule/demands/${id}`)
export const demandTemplate = () => download('/schedule/demands/template', {}, '覆盖需求导入模板.xlsx')

export function demandImport(file, overwrite = false) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/schedule/demands/import', form, { params: { overwrite } })
}

export const holidayList = (year) => request.get('/schedule/holidays', { params: { year } })
export const holidayCreate = (data) => request.post('/schedule/holidays', data)
export const holidayDelete = (id) => request.delete(`/schedule/holidays/${id}`)

// ============================================================ 排班计划与版本
export const planList = (params) => request.get('/schedule/plans', { params })
export const planDetail = (id) => request.get(`/schedule/plans/${id}`)
export const planGenerate = (data) => request.post('/schedule/plans/generate', data)
export const planValidate = (id) => request.get(`/schedule/plans/${id}/validate`)
export const planSubmit = (id) => request.post(`/schedule/plans/${id}/submit`)
export const planApprove = (id, data) => request.post(`/schedule/plans/${id}/approve`, data)
export const planPublish = (id, data) => request.post(`/schedule/plans/${id}/publish`, data || {})
export const planArchive = (id) => request.post(`/schedule/plans/${id}/archive`)
export const planDelete = (id) => request.delete(`/schedule/plans/${id}`)
export const planDiff = (leftId, rightId) => request.get('/schedule/plans/diff', { params: { leftId, rightId } })
export const planExport = (id, name = '排班表.xlsx') => download(`/schedule/plans/${id}/export`, {}, name)

// ============================================================ 排班表（日历/表格）
export const board = (params) => request.get('/schedule/board', { params })
export const boardSaveCell = (data) => request.put('/schedule/board/cell', data)
export const boardLock = (data) => request.post('/schedule/board/lock', data)
export const boardExport = (planId, name = '排班表.xlsx') => download('/schedule/board/export', { planId }, name)

// ============================================================ 请假
export const leaveList = (params) => request.get('/schedule/leaves', { params })
export const leaveCreate = (data) => request.post('/schedule/leaves', data)
export const leaveApprove = (id, data) => request.post(`/schedule/leaves/${id}/approve`, data)
export const leaveCancel = (id) => request.post(`/schedule/leaves/${id}/cancel`)
export const leaveDelete = (id) => request.delete(`/schedule/leaves/${id}`)

// ============================================================ 调班
export const swapList = (params) => request.get('/schedule/swaps', { params })
export const swapPreview = (data) => request.post('/schedule/swaps/preview', data)
export const swapCreate = (data) => request.post('/schedule/swaps', data)
export const swapApprove = (id, data) => request.post(`/schedule/swaps/${id}/approve`, data)
export const swapCancel = (id) => request.post(`/schedule/swaps/${id}/cancel`)
export const swapDelete = (id) => request.delete(`/schedule/swaps/${id}`)

// ============================================================ 变更与重排
export const changeList = (params) => request.get('/schedule/changes', { params })
export const changeDetail = (id) => request.get(`/schedule/changes/${id}`)
export const changeCreate = (data) => request.post('/schedule/changes', data)
export const changeAnalyze = (id) => request.post(`/schedule/changes/${id}/analyze`)
export const changeReschedule = (id, data) => request.post(`/schedule/changes/${id}/reschedule`, data || {})
export const changeClose = (id) => request.post(`/schedule/changes/${id}/close`)
export const changeDetect = () => request.post('/schedule/changes/detect')
export const changeDelete = (id) => request.delete(`/schedule/changes/${id}`)

// ============================================================ 通知
export const noticeList = (params) => request.get('/schedule/notices', { params })
export const noticeSend = (data) => request.post('/schedule/notices', data)
export const noticeRead = (id) => request.post(`/schedule/notices/${id}/read`)
export const noticeReadAll = (params) => request.post('/schedule/notices/read-all', null, { params })

// ============================================================ 员工自助
export const selfProfile = () => request.get('/schedule/self/profile')
export const selfSchedules = (params) => request.get('/schedule/self/schedules', { params })
export const selfConfirm = (data) => request.post('/schedule/self/schedules/confirm', data)
export const selfLeaves = () => request.get('/schedule/self/leaves')
export const selfApplyLeave = (data) => request.post('/schedule/self/leaves', data)
export const selfCancelLeave = (id) => request.post(`/schedule/self/leaves/${id}/cancel`)
export const selfSwaps = () => request.get('/schedule/self/swaps')
export const selfPreviewSwap = (data) => request.post('/schedule/self/swaps/preview', data)
export const selfCreateSwap = (data) => request.post('/schedule/self/swaps', data)
export const selfCancelSwap = (id) => request.post(`/schedule/self/swaps/${id}/cancel`)
export const selfNotices = () => request.get('/schedule/self/notices')
export const selfReadNotice = (id) => request.post(`/schedule/self/notices/${id}/read`)
export const selfReadAllNotices = () => request.post('/schedule/self/notices/read-all')
