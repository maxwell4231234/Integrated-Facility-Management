import request from '@/utils/request'

export const login = (data) => request.post('/system/auth/login', data)
export const fetchMe = () => request.get('/system/auth/me')
export const logout = () => request.post('/system/auth/logout')
