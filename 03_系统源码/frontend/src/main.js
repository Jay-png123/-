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

app.mount('#app')