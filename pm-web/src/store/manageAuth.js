import { defineStore } from 'pinia'
import { manageStatus, manageVerify } from '@/api/system'

/**
 * 管理密码弹窗状态机。
 * request 层遇到 1002 时调用 requestVerify()，用户验证通过后原请求自动重放。
 *
 * 管理态本身记在服务端、按「登录会话」隔离（30 分钟），前端这份 `verified / expireAt`
 * 只是服务端状态的镜像：页面挂载时 refresh() 拉一次，用来决定「修订」这类管理动作
 * 是直接可点、还是先要弹密码框。
 */
export const useManageAuthStore = defineStore('manageAuth', {
  state: () => ({
    visible: false,
    loading: false,
    error: '',
    verified: false,
    expireAt: '',
    resolver: null
  }),
  actions: {
    /** 与服务端对齐一次管理态（换账号、页面刷新、超过 30 分钟后都靠它） */
    async refresh() {
      try {
        const data = await manageStatus()
        this.verified = !!(data && data.verified)
        this.expireAt = (data && data.expireAt) || ''
      } catch (e) {
        // 拿不到状态就按未验证处理：宁可多问一次密码，也不能放开管理动作
        this.verified = false
        this.expireAt = ''
      }
      return this.verified
    },
    requestVerify() {
      if (this.visible) {
        return new Promise((resolve) => {
          const prev = this.resolver
          this.resolver = (ok) => {
            if (prev) prev(ok)
            resolve(ok)
          }
        })
      }
      this.visible = true
      this.error = ''
      return new Promise((resolve) => {
        this.resolver = resolve
      })
    },
    async submit(password) {
      this.loading = true
      this.error = ''
      try {
        const data = await manageVerify(password)
        this.verified = true
        this.expireAt = data.expireAt
        this.close(true)
        return true
      } catch (e) {
        this.error = e.message || '验证失败'
        return false
      } finally {
        this.loading = false
      }
    },
    close(ok) {
      this.visible = false
      const fn = this.resolver
      this.resolver = null
      if (fn) fn(!!ok)
    }
  }
})
