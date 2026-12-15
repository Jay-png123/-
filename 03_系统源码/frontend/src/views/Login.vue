<template>
  <div class="login-page">
    <!--
      v4 登录页：左右两栏合成一张完整画面。

      v3 把它砍成了「400px 小卡片浮在大片空白里」，解决了旧版 space-between 造成的
      中部留白带，却正好落在"小气"的定义上——盒子越小、空白越多，观感越局促。
      这次的方向不是回到旧版的拉伸式分栏，而是：
        1. 整卡宽度接近一屏的一半以上，两栏共享同一张卡面（不再有"漂浮的卡片"）；
        2. 高度由内容决定（min-height 兜底），两栏各自居中，永远不出现空白带；
        3. 品牌栏用系统真实能力点填充，而不是标语——留白由内容消化，不靠边框分割；
        4. 外层用 margin:auto 居中，内容高于视口时贴顶而不裁切（v2 的老坑）。
    -->
    <main class="login-shell">
      <!-- 左：品牌与系统能力 -->
      <section class="brand-pane">
        <div class="brand-inner">
          <div class="brand-mark"><AppLogo /></div>
          <h1 class="brand-name">高校请假系统</h1>
          <p class="brand-sub">学生请假 · 分级审批 · 销假核验</p>

          <ul class="feature-list">
            <li v-for="f in features" :key="f.title">
              <span class="feature-icon"><el-icon><component :is="f.icon" /></el-icon></span>
              <span class="feature-body">
                <b>{{ f.title }}</b>
                <span>{{ f.desc }}</span>
              </span>
            </li>
          </ul>
        </div>
        <!-- 装饰：巨大的水印标识，撑住左栏的体量感 -->
        <div class="brand-watermark" aria-hidden="true"><AppLogo /></div>
      </section>

      <!-- 右：登录表单 -->
      <section class="form-pane">
        <div class="form-inner">
          <h2 class="form-title">登录</h2>
          <p class="form-hint">学生使用学号，教职工使用工号</p>

          <el-form :model="form" label-position="top" @submit.prevent="onLogin">
            <el-form-item label="账号">
              <el-input v-model="form.username" size="large" placeholder="学号 / 工号" autocomplete="username">
                <template #prefix><el-icon><User /></el-icon></template>
              </el-input>
            </el-form-item>
            <el-form-item label="密码">
              <el-input v-model="form.password" size="large" type="password" show-password
                        placeholder="请输入密码" autocomplete="current-password">
                <template #prefix><el-icon><Lock /></el-icon></template>
              </el-input>
            </el-form-item>
            <el-button type="primary" size="large" class="submit" :loading="loading" native-type="submit">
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
        </div>
      </section>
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

/** 品牌栏的三条能力点：写系统真实具备的功能，不写标语。 */
const features = [
  { icon: 'Checked', title: '分级审批', desc: '辅导员、学院领导、院长逐级签批，审批链与字段可见性均可按规则配置' },
  { icon: 'Clock', title: '销假核验', desc: '离校、返校、销假全流程留痕，逾期未确认自动提醒并升级' },
  { icon: 'Tickets', title: '职责下钻', desc: '按学院、专业、班级逐层查看在册、在假与待审名单' }
]

/** 演示账号：只在开发环境显示；生产构建不打包管理员账号与默认口令。 */
const demo = import.meta.env.DEV
  ? {
      password: '12345678',
      accounts: [
        { label: '学生', username: '2024000001' },
        { label: '学生（2班）', username: '2024000002' },
        { label: '辅导员', username: 'counselor1' },
        { label: '学院领导', username: 'leader1' },
        { label: '院长', username: 'dean1' },
        { label: '党政联席会', username: 'committee1' },
        { label: '任课教师', username: 'teacher1' },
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
  if (loading.value) return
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
/* 整页底色：暖白 + 顶部一团品牌色柔光，营造纵深而不是纯平的白 */
.login-page {
  min-height: 100vh;
  display: flex;
  padding: 40px 24px;
  background:
    radial-gradient(1200px 620px at 50% -14%, rgba(207, 106, 77, .14), transparent 60%),
    radial-gradient(900px 500px at 88% 108%, rgba(189, 83, 53, .07), transparent 62%),
    var(--bg-app);
}

/* 合成卡面：两栏共处一张卡片，不再是"小盒子浮在空白里" */
.login-shell {
  /* margin:auto 居中：内容高于视口时自动贴顶，不会把上半截裁掉 */
  margin: auto;
  width: 100%;
  max-width: 1060px;
  min-height: 580px;
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 22px;
  overflow: hidden;
  box-shadow: 0 30px 70px rgba(26, 34, 48, .14);
  animation: rise 340ms var(--ease) both;
}

/* ---------- 左：品牌栏 ---------- */
.brand-pane {
  position: relative;
  overflow: hidden;
  display: flex;
  align-items: center;
  padding: 48px 46px;
  background:
    radial-gradient(760px 420px at 12% 8%, rgba(221, 127, 97, .38), transparent 60%),
    linear-gradient(155deg, #232b36 0%, #1d232c 46%, #2a1f1b 100%);
  color: #fff;
}

.brand-inner { position: relative; z-index: 1; }

.brand-mark {
  width: 60px;
  height: 60px;
  margin-bottom: 22px;
  border-radius: 17px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--brand-gradient);
  color: #fff;
  box-shadow: 0 10px 26px rgba(189, 83, 53, .40);
}
.brand-mark :deep(.app-logo) { width: 30px; height: 30px; }

.brand-name {
  margin: 0;
  font-size: 29px;
  font-weight: 700;
  letter-spacing: -.02em;
  line-height: 1.25;
}
.brand-sub {
  margin: 10px 0 0;
  font-size: 14.5px;
  color: rgba(255, 255, 255, .62);
  letter-spacing: .02em;
}

/* 能力点：左栏的留白由内容消化，不靠色块分割 */
.feature-list {
  list-style: none;
  margin: 34px 0 0;
  padding: 26px 0 0;
  border-top: 1px solid rgba(255, 255, 255, .14);
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.feature-list li { display: flex; gap: 13px; align-items: flex-start; }
.feature-icon {
  width: 32px;
  height: 32px;
  flex: none;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: rgba(255, 255, 255, .10);
  color: #f0a184;
  font-size: 16px;
}
.feature-body { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.feature-body b { font-size: 15px; font-weight: 650; color: #fff; }
.feature-body span { font-size: 13.5px; line-height: 1.65; color: rgba(255, 255, 255, .58); }

/* 装饰水印：撑住左栏的体量，不参与阅读 */
.brand-watermark {
  position: absolute;
  right: -52px;
  bottom: -52px;
  width: 240px;
  height: 240px;
  color: #fff;
  opacity: .05;
  transform: rotate(-12deg);
  pointer-events: none;
}
.brand-watermark :deep(.app-logo) { width: 100%; height: 100%; }

/* ---------- 右：表单栏 ---------- */
.form-pane {
  display: flex;
  align-items: center;
  padding: 48px 52px;
  background: var(--surface);
}
.form-inner { width: 100%; }

.form-title { margin: 0; font-size: 25px; font-weight: 700; letter-spacing: -.02em; color: var(--ink-900); }
.form-hint { margin: 8px 0 26px; font-size: 14.5px; color: var(--ink-500); }

:deep(.el-form-item__label) { font-size: 14px; font-weight: 600; color: var(--ink-700); padding-bottom: 7px; }
:deep(.el-form-item) { margin-bottom: 20px; }
:deep(.el-input__wrapper) {
  height: 50px;
  border-radius: var(--radius-sm);
  background: var(--surface);
  box-shadow: 0 0 0 1px var(--line) inset;
}
:deep(.el-input__wrapper:hover) { box-shadow: 0 0 0 1px #cfc9bf inset; }
:deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 1px var(--brand-500) inset, 0 0 0 4px var(--brand-50); }
:deep(.el-input__prefix) { color: var(--ink-300); font-size: 16px; }

.submit { width: 100%; margin-top: 4px; height: 50px; font-size: 16px; font-weight: 650; }

/* 演示账号：调试辅助，保持克制但不能小到看不清 */
.demo { margin-top: 26px; padding-top: 22px; border-top: 1px solid var(--line-light); }
.demo-head { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; margin-bottom: 12px; }
.demo-title { font-size: 13px; font-weight: 650; color: var(--ink-700); }
.demo-hint { font-size: 12.5px; color: var(--ink-400); }
.chips { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 7px; }
.chip {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 34px;
  padding: 0 8px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface);
  color: var(--ink-600);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  transition: border-color var(--dur) var(--ease), color var(--dur) var(--ease), background var(--dur) var(--ease);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.chip:hover { border-color: var(--brand-200); color: var(--brand-700); background: var(--brand-50); }
.chip.active { border-color: var(--brand-500); color: var(--brand-700); background: var(--brand-50); font-weight: 650; }
.chip-check { font-size: 11px; }

.form-foot {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 22px 0 0;
  font-size: 12.5px;
  color: var(--ink-400);
  line-height: 1.6;
}

/* 窄屏：品牌栏收成顶部条，表单占满 */
@media (max-width: 900px) {
  .login-page { padding: 20px 14px; }
  .login-shell { grid-template-columns: 1fr; min-height: 0; }
  .brand-pane { padding: 30px 26px; }
  .brand-mark { width: 46px; height: 46px; margin-bottom: 16px; border-radius: 13px; }
  .brand-mark :deep(.app-logo) { width: 24px; height: 24px; }
  .brand-name { font-size: 23px; }
  .feature-list { margin-top: 22px; padding-top: 18px; gap: 12px; }
  .feature-body span { font-size: 12.5px; }
  .form-pane { padding: 30px 26px 32px; }
  .chips { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (max-width: 480px) {
  .login-page { padding: 14px 10px; }
  .login-shell { border-radius: 16px; }
  .form-title { font-size: 22px; }
}
</style>
