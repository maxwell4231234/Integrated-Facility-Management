import axios from 'axios'
import { ElMessage } from 'element-plus'

export const TOKEN_KEY = 'pm_token'

let manageAuthHandler = null

/** 由 main.js 注入管理密码弹窗，避免 request <-> store 循环依赖 */
export function setManageAuthHandler(fn) {
  manageAuthHandler = fn
}

const service = axios.create({
  baseURL: '/api',
  timeout: 120000
})

service.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

function redirectLogin() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem('pm_profile')
  if (!location.pathname.endsWith('/login')) {
    location.href = '/login'
  }
}

service.interceptors.response.use(
  async (resp) => {
    const cfg = resp.config || {}
    if (cfg.responseType === 'blob') {
      return resp
    }
    const data = resp.data
    if (!data || typeof data !== 'object' || !('code' in data)) {
      return data
    }
    if (data.code === 0) {
      return data.data
    }
    if (data.code === 1002) {
      if (!cfg.__manageRetry && manageAuthHandler) {
        cfg.__manageRetry = true
        const passed = await manageAuthHandler()
        if (passed) {
          return service(cfg)
        }
        throw new Error('未通过管理密码校验')
      }
      ElMessage.warning(data.message || '该操作需要管理密码验证')
      throw new Error(data.message)
    }
    if (data.code === 1005) {
      ElMessage.error(data.message || '登录已失效，请重新登录')
      redirectLogin()
      throw new Error(data.message)
    }
    // 1009 冲突（乐观锁）：调用方可能要给用户「重新加载」的选项，所以带上 code 再抛
    if (data.code === 1009) {
      const e = new Error(data.message || '数据已被他人修改，请刷新后重试')
      e.code = 1009
      ElMessage.error(e.message)
      throw e
    }
    ElMessage.error(data.message || '请求失败')
    throw new Error(data.message || '请求失败')
  },
  (err) => {
    if (err.response && err.response.status === 401) {
      redirectLogin()
    }
    ElMessage.error(err.message || '网络异常')
    return Promise.reject(err)
  }
)

/** 文件下载：解析 Content-Disposition，兼容后端返回 JSON 错误体 */
export async function download(url, params, fallbackName = 'download.xlsx') {
  const resp = await service.get(url, { params, responseType: 'blob' })
  const blob = resp.data
  if (blob && blob.type && blob.type.includes('application/json')) {
    const text = await blob.text()
    let msg = '下载失败'
    try {
      msg = JSON.parse(text).message || msg
    } catch (e) {
      /* ignore */
    }
    ElMessage.error(msg)
    throw new Error(msg)
  }
  const cd = resp.headers['content-disposition'] || ''
  let name = fallbackName
  const match = /filename\*=UTF-8''([^;]+)/i.exec(cd) || /filename="?([^";]+)"?/i.exec(cd)
  if (match && match[1]) {
    name = decodeURIComponent(match[1])
  }
  const truncated = resp.headers['x-export-truncated'] === 'true'
  if (truncated) {
    const all = resp.headers['x-export-total']
    ElMessage.warning(`数据共${all ? ' ' + all + ' ' : ''}条，本次仅导出前 2000 条，请缩小筛选范围后再导出`)
  }
  const link = document.createElement('a')
  const href = URL.createObjectURL(blob)
  link.href = href
  link.download = name
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(href)
}

export default service
