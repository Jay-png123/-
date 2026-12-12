import axios from 'axios'
import { ElMessage } from 'element-plus'

const request = axios.create({
  baseURL: '/api',
  timeout: 15000
})

request.interceptors.request.use((config) => {
  const token = localStorage.getItem('token')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

request.interceptors.response.use(
  (resp) => {
    const body = resp.data
    if (body && body.code !== undefined && body.code !== 0) {
      if (body.code === 401) {
        localStorage.removeItem('token')
        localStorage.removeItem('user')
        window.location.href = '/login'
      }
      // 后台选项/徽标轮询等可静默请求：失败不弹全局提示。
      if (!resp.config?.silent) ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    let message = error.response?.data?.message || error.message || '网络错误'
    const silent = error.config?.silent === true
    // blob 响应在错误时也可能是二进制流，尝试读出其中的 JSON 中文提示。
    const data = error.response?.data
    if (data instanceof Blob && data.type && data.type.includes('json')) {
      data.text().then((text) => {
        try {
          const parsed = JSON.parse(text)
          if (parsed?.message && !silent) ElMessage.error(parsed.message)
        } catch (e) { /* 解析失败走兜底文案 */ }
      }).catch(() => { if (!silent) ElMessage.error(message) })
    } else if (status === 401) {
      const isLoginRequest = /\/auth\/login$/.test(error.response.config?.url || '')
      if (isLoginRequest) {
        // 登录接口的 401 是账号或密码错误：只提示，不清登录态、不整页跳转。
        ElMessage.error(message || '账号或密码错误')
      } else {
        localStorage.removeItem('token')
        localStorage.removeItem('user')
        ElMessage.error('登录已过期，请重新登录')
        window.location.href = '/login'
      }
    } else if (status === 428) {
      ElMessage.warning('首次登录请先修改密码')
      window.location.href = '/profile'
    } else if (!silent) {
      ElMessage.error(message)
    }
    return Promise.reject(error)
  }
)

export default request
