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
 *
 * 两种运行形态的 API 基址不同：
 * - H5（挂在 `/m/`）：同源相对路径 `/api`
 * - Capacitor 壳：页面来自 `https://localhost`，必须写死部署机地址
 *   （`VITE_API_BASE=http://192.168.1.63:18183/api npm run build:apk`）。
 *   后端 `WebConfig` 已 `allowedOriginPatterns("*")` + 允许 Authorization 头，跨域可用。
 */
const API_BASE = import.meta.env.VITE_API_BASE || '/api'

const http = axios.create({
  baseURL: API_BASE,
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
  const base = import.meta.env.BASE_URL || '/'
  const here = location.pathname + location.search
  if (!location.pathname.includes('/login')) {
    location.replace(`${base}login?redirect=${encodeURIComponent(here)}`)
  }
}

/**
 * HTTP 层错误一律换成人话。
 *
 * 为什么不直接弹 `err.message`：现场看到的是 `Request failed with status code 404`
 * 这种英文报文（2026-12-13 无头浏览器实测），既看不懂也不知道下一步做什么。
 * 后端业务错误走的是上面 `code !== 0` 分支，这里的 message 本来就是中文，不覆盖。
 */
const HTTP_HINT = {
  400: '请求内容有误，请返回重试',
  401: '登录已失效，请重新登录',
  403: '没有这个操作的权限',
  404: '服务器上找不到这个接口，可能后端版本过旧',
  405: '接口调用方式不对，请升级 App',
  408: '请求超时，请重试',
  413: '上传内容太大，请换一张照片',
  429: '操作太频繁，请稍后再试',
  500: '服务器内部错误，请联系管理员',
  502: '服务器网关异常，请联系管理员',
  503: '服务暂时不可用，请稍后再试',
  504: '服务器响应超时，请稍后再试'
}

function friendlyMessage(err) {
  if (err && err.friendly) return err.friendly
  if (!err.response) {
    if (err.code === 'ECONNABORTED' || /timeout/i.test(err.message || '')) {
      return '请求超时，请检查网络后重试'
    }
    return '网络不可用，填写内容已保留'
  }
  const status = err.response.status
  if (HTTP_HINT[status]) return HTTP_HINT[status]
  if (status >= 500) return '服务器出错，请稍后再试'
  return '请求失败，请重试'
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
    const message = friendlyMessage(err)
    showToast({ message, position: 'bottom' })
    // 页面 catch 里要能拿到中文话术，不必再判断 AxiosError 的形状
    err.friendly = message
    throw err
  }
)

export default http
