import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import * as Icons from '@element-plus/icons-vue'
import { pinia } from './store/user'
import router from './router'
import App from './App.vue'

const app = createApp(App)
app.use(pinia)
app.use(router)
app.use(ElementPlus)
for (const [name, comp] of Object.entries(Icons)) app.component(name, comp)
app.mount('#app')
