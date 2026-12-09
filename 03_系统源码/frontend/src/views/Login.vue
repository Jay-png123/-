<template>
  <div class="login-wrap">
    <el-card class="login-card">
      <h2 class="title">高校学生请假管理系统</h2>
      <el-form :model="form" label-width="80px" @submit.prevent>
        <el-form-item label="账号">
          <el-input v-model="form.username" placeholder="请输入账号" autocomplete="off" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password placeholder="请输入密码"
                    autocomplete="new-password" @keyup.enter="onLogin" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" style="width:100%" @click="onLogin">登录</el-button>
        </el-form-item>
      </el-form>

      <el-divider content-position="left">
        <span class="divider-text">演示账号（点击自动填入）</span>
      </el-divider>
      <div class="chips">
        <el-tag
          v-for="a in accounts"
          :key="a.username"
          class="chip"
          :type="form.username === a.username ? 'primary' : 'info'"
          effect="plain"
          @click="fill(a)"
        >{{ a.label }} {{ a.username }}</el-tag>
      </div>
    </el-card>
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
.login-wrap { height: 100vh; display: flex; align-items: center; justify-content: center; background: linear-gradient(135deg, #e0eafc, #cfdef3); }
.login-card { width: 420px; }
.title { text-align: center; margin: 0 0 24px; }
.divider-text { font-size: 12px; color: #909399; }
.chips { display: flex; flex-wrap: wrap; gap: 8px; }
.chip { cursor: pointer; }
.tip { margin: 12px 0 0; font-size: 12px; color: #a8abb2; }
</style>
