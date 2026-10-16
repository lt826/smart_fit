import { defineStore } from 'pinia'
import { getMe, login as loginApi, logout as logoutApi } from '@/api/auth'
import { TOKEN_KEY } from '@/api/request'
import { useQaStore } from '@/stores/qa'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) || '',
    userInfo: null,
  }),
  actions: {
    /** 登录成功后同时持有token与用户信息 */
    async login(form) {
      const data = await loginApi(form)
      this.token = data.token
      this.userInfo = data.user
      localStorage.setItem(TOKEN_KEY, data.token)
    },
    /** 刷新当前用户信息(页面刷新后store重建时调用) */
    async fetchUserInfo() {
      this.userInfo = await getMe()
    },
    async logout() {
      // 退出登录:把进行中的问答会话归档到该用户的历史对话
      try {
        useQaStore().archive()
      } catch { /* 归档失败不阻断登出 */ }
      try {
        await logoutApi()
      } finally {
        this.reset()
      }
    },
    reset() {
      this.token = ''
      this.userInfo = null
      localStorage.removeItem(TOKEN_KEY)
    },
  },
})
