import request from '@/utils/request'

// ---------- 元数据（字典 / 下拉 / 角标） ----------
export const insDicts = () => request.get('/inspection/meta/dicts')
export const insGroupOptions = () => request.get('/inspection/meta/groups')
export const insTemplateOptions = () => request.get('/inspection/meta/templates')
export const insItemOptions = (itemType) => request.get('/inspection/meta/items', { params: { itemType } })
export const insTodoCount = () => request.get('/inspection/meta/todo-count')

// ---------- 分组 ----------
export const insGroupPage = (params) => request.get('/inspection/groups', { params })
export const insGroupGet = (id) => request.get(`/inspection/groups/${id}`)
export const insGroupCreate = (data) => request.post('/inspection/groups', data)
export const insGroupUpdate = (id, data) => request.put(`/inspection/groups/${id}`, data)
export const insGroupDelete = (id) => request.delete(`/inspection/groups/${id}`)

// ---------- 项目库 ----------
export const insItemPage = (params) => request.get('/inspection/items', { params })
export const insItemGet = (id) => request.get(`/inspection/items/${id}`)
export const insItemCreate = (data) => request.post('/inspection/items', data)
export const insItemUpdate = (id, data) => request.put(`/inspection/items/${id}`, data)
export const insItemDisable = (id) => request.put(`/inspection/items/${id}/disable`)
export const insItemEnable = (id) => request.put(`/inspection/items/${id}/enable`)
export const insItemDelete = (id) => request.delete(`/inspection/items/${id}`)

// ---------- 模板与版本 ----------
export const insTplPage = (params) => request.get('/inspection/templates', { params })
export const insTplGet = (id) => request.get(`/inspection/templates/${id}`)
export const insTplCreate = (data) => request.post('/inspection/templates', data)
export const insTplUpdate = (id, data) => request.put(`/inspection/templates/${id}`, data)
export const insTplDelete = (id) => request.delete(`/inspection/templates/${id}`)
export const insTplVersions = (tplId) => request.get(`/inspection/templates/${tplId}/versions`)
export const insTplCreateVersion = (tplId) => request.post(`/inspection/templates/${tplId}/versions`)
export const insVerItems = (verId) => request.get(`/inspection/templates/versions/${verId}/items`)
export const insVerSaveItems = (verId, items) => request.put(`/inspection/templates/versions/${verId}/items`, items)
export const insVerPublish = (verId, data) => request.post(`/inspection/templates/versions/${verId}/publish`, data)
export const insVerArchive = (verId) => request.post(`/inspection/templates/versions/${verId}/archive`)

// ---------- 计划 ----------
export const insPlanPage = (params) => request.get('/inspection/plans', { params })
export const insPlanOptions = () => request.get('/inspection/plans/options')
export const insPlanGet = (id) => request.get(`/inspection/plans/${id}`)
export const insPlanCreate = (data) => request.post('/inspection/plans', data)
export const insPlanUpdate = (id, data) => request.put(`/inspection/plans/${id}`, data)
export const insPlanSetActive = (id, active) => request.put(`/inspection/plans/${id}/active`, null, { params: { active } })
export const insPlanDelete = (id) => request.delete(`/inspection/plans/${id}`)

// ---------- 任务 ----------
export const insTaskPage = (params) => request.get('/inspection/tasks', { params })
export const insTaskGet = (id) => request.get(`/inspection/tasks/${id}`)
/** 手工补跑生成（幂等，重复调不会重复建） */
export const insTaskGenerate = (date) => request.post('/inspection/tasks/generate', null, { params: { date } })
export const insTaskCountByPlan = (date) => request.get('/inspection/tasks/count-by-plan', { params: { date } })
