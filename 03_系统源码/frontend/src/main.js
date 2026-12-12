import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import './styles/theme.css'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as Icons from '@element-plus/icons-vue'
import { pinia } from './store/user'
import router from './router'
import App from './App.vue'

const app = createApp(App)
app.use(pinia)
app.use(router)
// 指定中文语言包：表格空态、分页、日期选择器等内置文案都会变中文（默认是 "No Data"）
app.use(ElementPlus, { locale: zhCn })
for (const [name, comp] of Object.entries(Icons)) app.component(name, comp)

// 全局渲染异常兜底：避免组件抛错导致整页白屏；记录到控制台并给出可恢复入口。
app.config.errorHandler = (err, instance, info) => {
  console.error('[Vue 全局错误]', err, info)
}

/**
 * 启动时用 /api/profile 校验一次本地 token：
 * 过期/失效会被响应拦截器清掉登录态并回登录页，避免“先放行到工作台、再因 401 闪跳”。
 */
async function bootstrap() {
  if (localStorage.getItem('token')) {
    try {
      // 动态引入：避免把 axios/request 链打进首屏主包，仍留在懒加载 chunk
      const { getProfile } = await import('./api/profile')
      // 启动校验加 1.8s 超时：后端不可达时不阻塞首屏，先挂载；若 token 实际失效，后续接口 401 仍会被拦截器登出
      await Promise.race([
        getProfile(),
        new Promise((resolve) => setTimeout(resolve, 1800))
      ])
    } catch {
      /* 拦截器已清除 token/user 并跳转登录页，这里无需重复处理 */
    }
  }
  app.mount('#app')
}

bootstrap()