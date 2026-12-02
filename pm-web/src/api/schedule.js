import request, { download } from '@/utils/request'

// ---------- 基础字典 ----------
export const meta = () => request.get('/schedule/meta')
export const labels = () => request.get('/schedule/meta/labels')

// ---------- 岗位 ----------
export const postList = (schedulableOnly) => request.get('/schedule/posts', { params: { schedulableOnly } })
export const postCreate = (data) => request.post('/schedule/posts', data)
export const postUpdate = (id, data) => request.put(`/schedule/posts/${id}`, data)
export const postDelete = (id) => request.delete(`/schedule/posts/${id}`)

// ---------- 人员 ----------
export const staffList = (params) => request.get('/schedule/staffs', { params })
export const staffCreate = (data) => request.post('/schedule/staffs', data)
export const staffUpdate = (id, data) => request.put(`/schedule/staffs/${id}`, data)
export const staffDelete = (id) => request.delete(`/schedule/staffs/${id}`)

// ---------- 班次 ----------
export const shiftList = () => request.get('/schedule/shifts')
export const shiftCreate = (data) => request.post('/schedule/shifts', data)
export const shiftUpdate = (id, data) => request.put(`/schedule/shifts/${id}`, data)
export const shiftDelete = (id) => request.delete(`/schedule/shifts/${id}`)

// ---------- 月度排班 ----------
/** 排班表矩阵：{year, month, dayCount, days[], shifts[], rows[], posts[], gaps[], pendingSubstitutes[], stats{}} */
export const matrix = (year, month) => request.get('/schedule/schedules', { params: { year, month } })

/**
 * 自动排班，返回 {created, needPersonDays, staffCount, postCount, gapCount, gapPeople, gaps[], rotation{}, message}
 * rotation 含 balanceShifts / shiftBlockSize / carryOverDays / carryOverApplied / carryOverCells /
 * switchCount / avgSwitch / shiftStdDev / shiftDistribution{}
 * 传 balanceShifts=true 开启白中夜均等 + 少倒班；carryOverDays>0 参考上月最后几天。
 */
export const generate = (data) => request.post('/schedule/schedules/generate', data)

/** 换班 / 置休：shiftId 传 null 表示置休 */
export const saveCell = (data) => request.put('/schedule/schedules/cell', data)

/** 替岗：请假/缺人那天，指定另一个人顶班 */
export const substitute = (data) => request.post('/schedule/schedules/substitute', data)

/** 确认当月排班 */
export const confirmMonth = (year, month) => request.post('/schedule/schedules/confirm', null, { params: { year, month } })

/** 清空当月排班（会先拍版本，可回滚） */
export const resetMonth = (year, month) => request.delete('/schedule/schedules', { params: { year, month } })

export const exportMonth = (year, month) => download('/schedule/schedules/export', { year, month }, `${year}年${month}月排班表.xlsx`)

// ---------- 版本 ----------
export const versionList = (year, month) => request.get('/schedule/versions', { params: { year, month } })
export const versionCompare = (leftId, rightId) => request.get('/schedule/versions/compare', { params: { leftId, rightId } })
export const versionRollback = (id) => request.post(`/schedule/versions/${id}/rollback`)
