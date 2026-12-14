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
     * 是否具备某模块/子模块的某动作（superAdmin 全通过）。
     *
     * 判定顺序与后端 LoginUser.hasPerm 保持一致：
     *   *:*  >  code:*  >  code:action  >  code:manage（蕴含 write 与 delete）
     *   >  父级 module:* / module:action 覆盖 module.sub
     *   >  反向聚合：请求模块级能力时，任一 module.sub 有同一动作也算有
     *
     * 反向聚合是必须的：界面上按子模块授的权，页面/菜单却按模块问，
     * 少了这条「勾了点检任务却没看到点检菜单」这种问题会反复出现。
     */
    hasPerm(module, action) {
      if (!this.profile) return false
      const perms = this.profile.perms || []
      if (perms.includes('*:*')) return true
      const exact = (code) => {
        if (perms.includes(`${code}:*`)) return true
        if (perms.includes(`${code}:${action}`)) return true
        if (action !== 'manage' && perms.includes(`${code}:manage`)) {
          return action === 'write' || action === 'delete'
        }
        return false
      }
      if (exact(module)) return true
      if (!module.includes('.')) {
        const prefix = `${module}.`
        return perms.some((p) => p.startsWith(prefix) && exact(p.slice(0, p.lastIndexOf(':'))))
      }
      // 子模块请求回退到父模块（父级授权覆盖子模块）
      return exact(module.split('.')[0])
    }
  }
})
