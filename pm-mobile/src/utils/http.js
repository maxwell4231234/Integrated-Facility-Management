import axios from 'axios'
import { showToast } from 'vant'

export const TOKEN_KEY = 'pm_m_token'
export const PROFILE_KEY = 'pm_m_profile'

/**
 * 移动端请求层。
 *
 * 与 PC 端 `utils/request.js` 的分工差别：
 * - PC 端遇到 1002（管理密码）会弹框重放，移动端**不做管理动作**，直接提示
 * - PC 端提示用 ElMessage，移动端用 Vant Toast（单手可读、位置靠下）
 */
const http = axios.create({
  baseURL: '/api',
  timeout: 30000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

function toLogin() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(PROFILE_KEY)
  const back = location.pathname + location.search
  if (!location.pathname.includes('/login')) {
    location.replace(`/m/login?redirect=${encodeURIComponent(back)}`)
  }
}

http.interceptors.response.use(
  (resp) => {
    // 二进制（照片预览 / 下载）直接把整个响应交回去
    if (resp.config && resp.config.responseType === 'blob') {
      return resp
    }
    const data = resp.data
    if (!data || typeof data !== 'object' || !('code' in data)) {
      return data
    }
    if (data.code === 0) {
      return data.data
    }
    if (data.code === 1005) {
      toLogin()
      throw new Error(data.message || '登录已失效')
    }
    showToast({ message: data.message || '请求失败', position: 'bottom' })
    throw new Error(data.message || '请求失败')
  },
  (err) => {
    if (err.response && err.response.status === 401) {
      toLogin()
      throw err
    }
    // 现场弱网：断网/timeout 给一句人话，页面据此保留草稿
    const offline = !err.response
    showToast({
      message: offline ? '网络不可用，填写内容已保留' : (err.message || '网络异常'),
      position: 'bottom'
    })
    throw err
  }
)

export default http
