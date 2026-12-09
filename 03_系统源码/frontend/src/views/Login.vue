<template>
  <div class="login-page">
    <div class="login-box">
      <aside class="brand-panel">
        <div class="brand-top">
          <div class="brand-mark"><el-icon><School /></el-icon></div>
          <span>请假管理系统</span>
        </div>
        <div class="brand-main">
          <h1>高校学生请假<br />与审批管理</h1>
          <p>按校规逐级审批，请假、销假、查寝与归档在同一个系统里闭环。</p>
        </div>
        <ul class="brand-points">
          <li><el-icon><CircleCheck /></el-icon>逐级累加审批，规则可配置</li>
          <li><el-icon><CircleCheck /></el-icon>按个人课表自动计算影响课程</li>
          <li><el-icon><CircleCheck /></el-icon>全程留痕，敏感信息加密存储</li>
        </ul>
      </aside>

      <section class="form-panel">
        <h2>登录</h2>
        <p class="form-desc">学生可用学号登录，教职工可用工号登录</p>

        <el-form :model="form" label-position="top" @submit.prevent>
          <el-form-item label="账号">
            <el-input v-model="form.username" size="large" placeholder="学号 / 工号" autocomplete="off" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" size="large" type="password" show-password
                      placeholder="请输入密码" autocomplete="new-password" @keyup.enter="onLogin" />
          </el-form-item>
          <el-button type="primary" size="large" class="submit" :loading="loading" @click="onLogin">
            登录
          </el-button>
        </el-form>

        <div class="demo">
          <div class="demo-title">演示账号</div>
          <div class="chips">
            <el-tag
              v-for="a in accounts"
              :key="a.username"
              class="chip"
              :type="form.username === a.username ? 'primary' : 'info'"
              effect="plain"
              @click="fill(a)"
            >{{ a.label }}</el-tag>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '../api/leave'
import { useUserStore } from '../store/user'

const router = useRouter()
const store = useUserStore()
const form = reactive({ username: '', password: '' })
const loading = ref(false)

/** 演示账号：学生用学号登录，所有账号默认密码均为 12345678。 */
const DEFAULT_PASSWORD = '12345678'
const accounts = [
  { label: '学生', username: '2024001001' },
  { label: '学生(2班)', username: '2024001002' },
  { label: '辅导员', username: 'teacher1' },
  { label: '学院领导', username: 'leader1' },
  { label: '院长', username: 'dean1' },
  { label: '党政联席会', username: 'committee1' },
  { label: '任课教师', username: 'teacher3' },
  { label: '查寝人员', username: 'dorm1' },
  { label: '管理员', username: 'admin1' }
]

function fill(account) {
  form.username = account.username
  form.password = DEFAULT_PASSWORD
}

async function onLogin() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  loading.value = true
  try {
    const res = await login(form)
    store.setLogin(res.data)
    if (res.data?.mustChangePassword) {
      ElMessage.warning('首次登录请先修改密码')
      router.push('/profile')
      return
    }
    ElMessage.success('登录成功')
    router.push('/')
  } catch (e) {
    // 具体错误信息已由 axios 拦截器统一提示，这里只保证按钮恢复可用
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: radial-gradient(1200px 600px at 10% 0%, #e8efff 0%, #f4f6f9 45%, #f4f6f9 100%);
}

.login-box {
  width: 920px;
  max-width: 100%;
  min-height: 520px;
  display: flex;
  background: #fff;
  border: 1px solid var(--app-border);
  border-radius: 16px;
  box-shadow: 0 12px 40px rgba(16, 24, 40, 0.08);
  overflow: hidden;
}

/* ---------- 左侧品牌 ---------- */
.brand-panel {
  width: 46%;
  padding: 36px 32px;
  background: linear-gradient(160deg, #2f6fed 0%, #1c46b8 100%);
  color: #fff;
  display: flex;
  flex-direction: column;
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15px;
  font-weight: 600;
}

.brand-mark {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.18);
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-main {
  margin-top: auto;
}

.brand-main h1 {
  font-size: 26px;
  line-height: 1.45;
  margin: 0 0 12px;
  font-weight: 600;
}

.brand-main p {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: rgba(255, 255, 255, 0.82);
}

.brand-points {
  margin: 24px 0 0;
  padding: 0;
  list-style: none;
}

.brand-points li {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.88);
  margin-bottom: 10px;
}

/* ---------- 右侧表单 ---------- */
.form-panel {
  flex: 1;
  padding: 48px 44px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.form-panel h2 {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 600;
}

.form-desc {
  margin: 0 0 24px;
  color: var(--app-text-3);
  font-size: 13px;
}

.submit {
  width: 100%;
  margin-top: 4px;
}

.demo {
  margin-top: 28px;
  padding-top: 20px;
  border-top: 1px solid #f0f2f6;
}

.demo-title {
  font-size: 12px;
  color: var(--app-text-3);
  margin-bottom: 10px;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.chip {
  cursor: pointer;
}

@media (max-width: 760px) {
  .brand-panel {
    display: none;
  }

  .login-box {
    width: 100%;
    min-height: auto;
  }
}
</style>
