import { createPinia, defineStore } from 'pinia'

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    user: JSON.parse(localStorage.getItem('user') || 'null')
  }),
  getters: {
    role: (s) => s.user?.role || '',
    isLoggedIn: (s) => !!s.token
  },
  actions: {
    setLogin({ token, ...user }) {
      this.token = token
      this.user = user
      localStorage.setItem('token', token)
      localStorage.setItem('user', JSON.stringify(user))
    },
    setToken(token) {
      this.token = token
      localStorage.setItem('token', token)
    },
    /** 清掉“首次登录需改密”标记（改密成功后调用）。 */
    clearMustChange() {
      if (this.user) {
        this.user = { ...this.user, mustChangePassword: false }
        localStorage.setItem('user', JSON.stringify(this.user))
      }
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem('token')
      localStorage.removeItem('user')
    }
  }
})

export const pinia = createPinia()
