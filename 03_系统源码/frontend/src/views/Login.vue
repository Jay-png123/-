<template>
  <div class="login-page">
    <!--
      单栏居中卡片：登录页只有一个动作，左右分栏会切碎视觉重心，
      品牌板用 space-between 撑满高度还会在中部留出大片空白。这里改成一张卡片，
      品牌标识在顶部、表单居中、演示账号在下方，任何屏幕尺寸都不会出现空白带。
    -->
    <main class="login-card">
      <header class="login-brand">
        <div class="brand-mark"><AppLogo /></div>
        <h1 class="brand-name">请假管理系统</h1>
        <p class="brand-sub">学生请假与分级审批</p>
      </header>

      <div class="login-divider" />

      <h2 class="form-title">登录</h2>
      <p class="form-hint">学生使用学号，教职工使用工号</p>

      <el-form :model="form" label-position="top" @submit.prevent>
        <el-form-item label="账号">
          <el-input v-model="form.username" size="large" placeholder="学号 / 工号" autocomplete="off"
                    @keyup.enter="onLogin">
            <template #prefix><el-icon><User /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" size="large" type="password" show-password
                    placeholder="请输入密码" autocomplete="new-password" @keyup.enter="onLogin">
            <template #prefix><el-icon><Lock /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-button type="primary" size="large" class="submit" :loading="loading" @click="onLogin">
          登录
        </el-button>
      </el-form>

      <div class="demo" v-if="showDemo">
        <div class="demo-head">
          <span class="demo-title">演示账号</span>
          <span class="demo-hint">密码 {{ defaultPassword }}，点击角色自动填入</span>
        </div>
        <div class="chips">
          <button
            v-for="a in accounts"
            :key="a.username"
            type="button"
            class="chip"
            :class="{ active: form.username === a.username }"
            :title="a.username"
            @click="fill(a)"
          >
            <el-icon v-if="form.username === a.username" class="chip-check"><Check /></el-icon>
            {{ a.label }}
          </button>
        </div>
      </div>

      <p class="form-foot">
        <el-icon><InfoFilled /></el-icon>
        演示环境，账号与数据均为虚构，请勿填写真实个人信息
      </p>
    </main>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login } from '../api/leave'
import { useUserStore } from '../store/user'
import AppLogo from '../components/AppLogo.vue'

const router = useRouter()
const store = useUserStore()
const form = reactive({ username: '', password: '' })
const loading = ref(false)

/** 演示账号：只在开发环境显示；生产构建不打包管理员账号与默认口令。 */
const demo = import.meta.env.DEV
  ? {
      password: '12345678',
      accounts: [
        { label: '学生', username: '2024001001' },
        { label: '学生（2班）', username: '2024001002' },
        { label: '辅导员', username: 'teacher1' },
        { label: '学院领导', username: 'leader1' },
        { label: '院长', username: 'dean1' },
        { label: '党政联席会', username: 'committee1' },
        { label: '任课教师', username: 'teacher3' },
        { label: '查寝人员', username: 'dorm1' },
        { label: '考勤人员', username: 'attendance1' },
        { label: '学院管理', username: 'manager1' },
        { label: '管理员', username: 'admin1' }
      ]
    }
  : null
const showDemo = !!demo
const defaultPassword = demo?.password
const accounts = demo?.accounts || []

function fill(account) {
  form.username = account.username
  form.password = defaultPassword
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
    // 回跳登录前试图访问的地址；无 redirect 时回首页。
    const redirect = router.currentRoute.value.query.redirect
    router.push(typeof redirect === 'string' && redirect.startsWith('/') ? redirect : '/')
  } catch (e) {
    // 具体错误信息已由 axios 拦截器统一提示，这里只保证按钮恢复可用
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
/* 整页单栏：内容垂直居中，四周只留呼吸空间，不做左右色块切割 */
.login-page {
  min-height: 100vh;
  display: flex;
  padding: 40px 20px;
  background:
    radial-gradient(1100px 520px at 50% -10%, rgba(207, 106, 77, .10), transparent 62%),
    var(--bg-app);
}

.login-card {
  /* margin:auto 居中：内容高于视口时自动贴顶，不会把上半截裁掉 */
  margin: auto;
  width: 100%;
  max-width: 400px;
  padding: 34px 32px 26px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 16px;
  box-shadow: 0 20px 48px rgba(26, 34, 48, .09);
  animation: rise 320ms var(--ease) both;
}

/* 品牌区：标识、名称、定位三行紧挨在一起，不再上下分置 */
.login-brand { text-align: center; }
.brand-mark {
  width: 46px;
  height: 46px;
  margin: 0 auto 12px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--brand-gradient);
  color: #fff;
}
.brand-mark :deep(.app-logo) { width: 24px; height: 24px; }
.brand-name { margin: 0; font-size: 19px; font-weight: 700; letter-spacing: -.02em; color: var(--ink-900); }
.brand-sub { margin: 5px 0 0; font-size: 13px; color: var(--ink-500); }

.login-divider {
  height: 1px;
  margin: 22px 0 20px;
  background: var(--line-light);
}

.form-title { margin: 0; font-size: 18px; font-weight: 700; color: var(--ink-900); }
.form-hint { margin: 5px 0 18px; font-size: 13px; color: var(--ink-500); }

:deep(.el-form-item__label) { font-size: 12px; font-weight: 600; color: var(--ink-600); padding-bottom: 6px; }
:deep(.el-form-item) { margin-bottom: 16px; }
:deep(.el-input__wrapper) {
  height: 46px;
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: 0 0 0 1px var(--line) inset;
}
:deep(.el-input__wrapper:hover) { box-shadow: 0 0 0 1px #cfc9bf inset; }
:deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 1px var(--brand-500) inset, 0 0 0 4px var(--brand-50); }
:deep(.el-input__prefix) { color: var(--ink-300); font-size: 15px; }

.submit { width: 100%; margin-top: 4px; height: 46px; font-size: 14.5px; font-weight: 650; }

/* 演示账号：调试辅助，保持克制 */
.demo { margin-top: 22px; padding-top: 18px; border-top: 1px solid var(--line-light); }
.demo-head { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; margin-bottom: 10px; }
.demo-title { font-size: 11.5px; font-weight: 650; color: var(--ink-600); }
.demo-hint { font-size: 11px; color: var(--ink-400); }
.chips { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px; }
.chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 9px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface);
  color: var(--ink-600);
  font-size: 11.5px;
  font-family: inherit;
  cursor: pointer;
  transition: border-color var(--dur) var(--ease), color var(--dur) var(--ease), background var(--dur) var(--ease);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.chip:hover { border-color: var(--brand-200); color: var(--brand-700); background: var(--brand-50); }
.chip.active { border-color: var(--brand-500); color: var(--brand-700); background: var(--brand-50); font-weight: 650; }
.chip-check { font-size: 10px; }

.form-foot {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 18px 0 0;
  font-size: 11px;
  color: var(--ink-400);
  line-height: 1.6;
}

@media (max-width: 480px) {
  .login-page { padding: 20px 14px; }
  .login-card { padding: 26px 20px 20px; border-radius: 14px; }
}
</style>
