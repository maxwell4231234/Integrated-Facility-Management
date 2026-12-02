import { defineStore } from 'pinia'
import { manageVerify } from '@/api/system'

/**
 * 管理密码弹窗状态机。
 * request 层遇到 1002 时调用 requestVerify()，用户验证通过后原请求自动重放。
 */
export const useManageAuthStore = defineStore('manageAuth', {
  state: () => ({
    visible: false,
    loading: false,
    error: '',
    expireAt: '',
    resolver: null
  }),
  actions: {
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
