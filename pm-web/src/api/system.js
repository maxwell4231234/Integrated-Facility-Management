import request from '@/utils/request'

export const dictAll = () => request.get('/system/dict/all')

export const userPage = (params) => request.get('/system/users', { params })
export const userOptions = () => request.get('/system/users/options')
export const roleList = () => request.get('/system/users/roles')
export const createUser = (data) => request.post('/system/users', data)
export const updateUser = (id, data) => request.put(`/system/users/${id}`, data)
export const resetUserPwd = (id, password) => request.put(`/system/users/${id}/password`, { password })
export const toggleUserStatus = (id, status) => request.put(`/system/users/${id}/status`, { status })

// 部门（/system/depts）
export const deptTree = () => request.get('/system/depts')
export const deptOptions = () => request.get('/system/depts/options')
export const createDept = (data) => request.post('/system/depts', data)
export const updateDept = (id, data) => request.put(`/system/depts/${id}`, data)
export const deleteDept = (id) => request.delete(`/system/depts/${id}`)

export const auditPage = (params) => request.get('/system/audit-logs', { params })
export const archivePage = (params) => request.get('/system/archives', { params })
export const jobLogPage = (params) => request.get('/system/job-logs', { params })

// 角色与权限配置（/system/roles）
export const roleMeta = () => request.get('/system/roles/meta')
export const roleWithCount = () => request.get('/system/roles')
export const rolePerms = (id) => request.get(`/system/roles/${id}/perms`)
export const saveRolePerms = (id, perms, dataScope) =>
  request.put(`/system/roles/${id}/perms`, { perms, dataScope })
export const roleDataScopes = () => request.get('/system/roles/data-scopes')
export const createRole = (data) => request.post('/system/roles', data)
export const updateRole = (id, data) => request.put(`/system/roles/${id}`, data)
export const deleteRole = (id) => request.delete(`/system/roles/${id}`)

export const manageVerify = (password) => request.post('/system/manage-auth/verify', { password })
export const manageStatus = () => request.get('/system/manage-auth/status')
