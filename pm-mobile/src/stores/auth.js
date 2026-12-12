import { defineStore } from 'pinia'
import { fetchMe, login as loginApi, logout as logoutApi } from '@/api'
import { PROFILE_KEY, TOKEN_KEY } from '@/utils/http'

/**
 * 现场账号态。与 PC 端同一套 `/api/system/auth/login`（**不是** `/api/auth/login`），
 * token 落 localStorage，Capacitor 壳与浏览器共用一份逻辑。
 */
export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    profile: JSON.parse(localStorage.getItem(PROFILE_KEY) || 'null')
  }),
  getters: {
    isLogin: (s) => !!s.token,
    realName: (s) => (s.profile && s.profile.realName) || '',
    perms: (s) => (s.profile && s.profile.perms) || [],
    myId: (s) => {
      const id = s.profile && s.profile.userId
      return id == null ? null : Number(id)
    }
  },
  actions: {
    async login(form) {
      const data = await loginApi(form)
      this.token = data.token
      this.profile = data
      localStorage.setItem(TOKEN_KEY, data.token)
      localStorage.setItem(PROFILE_KEY, JSON.stringify(data))
      return data
    },
    async loadMe() {
      const data = await fetchMe()
      this.profile = data
      localStorage.setItem(PROFILE_KEY, JSON.stringify(data))
      return data
    },
    /** 是否具备点检某动作权限（与后端 LoginUser.hasPerm 同序，superAdmin 全通过） */
    hasPerm(module, action) {
      if (!this.profile) return false
      if (this.profile.superAdmin) return true
      const list = this.perms || []
      return (
        list.includes('*:*') ||
        list.includes(`${module}:*`) ||
        list.includes(`${module}:${action}`) ||
        list.includes(`${module}:manage`)
      )
    },
    async logout() {
      try {
        await logoutApi()
      } catch (e) {
        /* 离线也要能退出：本地清掉即可 */
      }
      this.token = ''
      this.profile = null
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(PROFILE_KEY)
    }
  }
})
