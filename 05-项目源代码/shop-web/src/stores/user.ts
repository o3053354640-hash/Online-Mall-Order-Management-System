import { defineStore } from 'pinia'
import { authApi } from '../api'
import type { Role, UserInfo } from '../types'

interface UserState {
  token: string
  user: UserInfo | null
  menus: string[]
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    token: localStorage.getItem('shop_token') || '',
    user: null,
    menus: [],
  }),
  getters: {
    role(): Role | null {
      return this.user?.role || null
    },
    isLogin(): boolean {
      return !!this.token
    },
  },
  actions: {
    async login(username: string, password: string) {
      const data = await authApi.login(username, password)
      this.token = data.token
      this.user = data.user
      this.menus = data.menus
      localStorage.setItem('shop_token', data.token)
    },
    /** 自助注册：后端注册成功即签发 token，落地方式与登录一致 */
    async register(username: string, password: string, nickname?: string) {
      const data = await authApi.register(username, password, nickname)
      this.token = data.token
      this.user = data.user
      this.menus = data.menus
      localStorage.setItem('shop_token', data.token)
    },
    async fetchMe() {
      const data = await authApi.me()
      this.user = data.user
      this.menus = data.menus
    },
    logout() {
      this.token = ''
      this.user = null
      this.menus = []
      localStorage.removeItem('shop_token')
    },
    hasMenu(key: string): boolean {
      return this.menus.includes(key)
    },
  },
})
