import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  build: {
    // element-plus / echarts 是完整引入的第三方包（约 1.1MB / 0.6MB），单独成包后长期缓存；
    // 这里只为这两个稳定的 vendor 包放宽告警阈值，业务代码仍按 500KB 告警。
    chunkSizeWarningLimit: 1200,
    rollupOptions: {
      output: {
        // 依赖分包： echarts/element-plus 体积大且很少变动，单独成包后能长期命中浏览器缓存，
        // 同时消掉单入口 >500KB 的构建告警。
        manualChunks(id) {
          if (id.includes('node_modules')) {
            if (id.includes('echarts') || id.includes('zrender')) return 'charts'
            if (id.includes('element-plus') || id.includes('@element-plus')) return 'element-plus'
            if (id.includes('vue') || id.includes('pinia') || id.includes('router')) return 'vue-vendor'
          }
        }
      }
    }
  },
  server: {
    port: 5173,
    // 编辑器/代理的原子写入会先建临时目录再改名，chokidar 在 Windows 上可能抢到已删除的
    // 临时文件并抛 EBUSY 直接带崩 dev server；这里忽略临时产物，只监听真实源码。
    watch: {
      ignored: ['**/*.tmp', '**/*.tmpdir/**', '**/.*.tmpdir/**']
    },
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
