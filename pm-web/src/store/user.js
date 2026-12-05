import { defineStore } from 'pinia'
import { login as loginApi, fetchMe, logout as logoutApi } from '@/api/auth'
import { TOKEN_KEY } from '@/utils/request'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    profile: JSON.parse(localStorage.getItem('pm_profile') || 'null')
  }),
  getters: {
    isLogin: (s) => !!s.token,
    perms: (s) => (s.profile && s.profile.perms) || [],
    realName: (s) => (s.profile && s.profile.realName) || '',
    superAdmin: (s) => !!(s.profile && s.profile.superAdmin)
  },
  actions: {
    async login(form) {
      const data = await loginApi(form)
      this.token = data.token
      localStorage.setItem(TOKEN_KEY, data.token)
      this.profile = data
      localStorage.setItem('pm_profile', JSON.stringify(data))
      return data
    },
    async loadMe() {
      const data = await fetchMe()
      this.profile = data
      localStorage.setItem('pm_profile', JSON.stringify(data))
      return data
    },
    restore() {
      const cached = localStorage.getItem('pm_profile')
      if (cached && this.token) {
        try {
          this.profile = JSON.parse(cached)
        } catch (e) {
          this.profile = null
        }
      }
    },
    async logout() {
      try {
        await logoutApi()
      } catch (e) {
        /* ignore */
      }
      this.token = ''
      this.profile = null
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem('pm_profile')
    },
    /**
     * 是否具备某模块某动作权限（superAdmin 全通过）。
     *
     * 判定顺序与后端 LoginUser.hasPerm 保持一致：
     *   *:*  >  module:*  >  module:action  >  module:manage（蕴含 write 与 delete）
     * 最后一条是为了兼容老库里只有 manage 的授权记录。
     */
    hasPerm(module, action) {
      if (!this.profile) return false
      const perms = this.profile.perms || []
      if (perms.includes('*:*') || perms.includes(`${module}:*`)) return true
      if (perms.includes(`${module}:${action}`)) return true
      if (action !== 'manage' && perms.includes(`${module}:manage`)) {
        return action === 'write' || action === 'delete'
      }
      return false
    }
  }
})
