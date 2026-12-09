<template>
  <el-container class="layout">
    <el-aside width="216px" class="sider">
      <div class="brand">
        <div class="brand-mark"><el-icon><School /></el-icon></div>
        <span class="brand-text">请假管理系统</span>
      </div>

      <el-menu :default-active="active" router class="menu">
        <el-menu-item index="/dashboard">
          <el-icon><HomeFilled /></el-icon><span>首页</span>
        </el-menu-item>

        <template v-if="isStudent">
          <el-menu-item index="/apply">
            <el-icon><EditPen /></el-icon><span>新建请假</span>
          </el-menu-item>
          <el-menu-item index="/my">
            <el-icon><Document /></el-icon><span>我的请假</span>
          </el-menu-item>
        </template>

        <template v-if="isApprover">
          <el-menu-item index="/pending">
            <el-icon><Checked /></el-icon>
            <span>审批待办</span>
            <span v-if="badges.pending" class="dot">{{ badges.pending }}</span>
          </el-menu-item>
          <el-menu-item index="/handled">
            <el-icon><DocumentChecked /></el-icon><span>已办</span>
          </el-menu-item>
        </template>

        <template v-if="isCounselor">
          <el-menu-item index="/check-in-pending">
            <el-icon><Clock /></el-icon>
            <span>销假待办</span>
            <span v-if="checkInBadge" class="dot">{{ checkInBadge }}</span>
          </el-menu-item>
        </template>

        <template v-if="isAdmin">
          <el-menu-item index="/admin">
            <el-icon><Setting /></el-icon>
            <span>管理</span>
            <span v-if="badges.archivable" class="dot">{{ badges.archivable }}</span>
          </el-menu-item>
        </template>

        <template v-if="isLecturer">
          <el-menu-item index="/teacher-schedule">
            <el-icon><Reading /></el-icon><span>我的课程</span>
          </el-menu-item>
        </template>

        <template v-if="isDorm">
          <el-menu-item index="/dorm">
            <el-icon><House /></el-icon><span>查寝</span>
          </el-menu-item>
        </template>

        <el-menu-item index="/profile">
          <el-icon><User /></el-icon><span>个人中心</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container class="main">
      <el-header class="header">
        <div class="header-left">
          <span class="header-title">{{ pageTitle }}</span>
        </div>
        <div class="header-right">
          <el-dropdown trigger="click" @command="onCommand">
            <span class="user-entry">
              <el-avatar :size="30" class="avatar">{{ initial }}</el-avatar>
              <span class="user-name">{{ user?.realName }}</span>
              <el-icon class="arrow"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">个人中心</el-dropdown-item>
                <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="content">
        <div class="page"><router-view /></div>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '../store/user'
import { getBadges } from '../api/profile'

const store = useUserStore()
const router = useRouter()
const route = useRoute()
const user = computed(() => store.user)
const isStudent = computed(() => store.role === 'STUDENT')
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isAdmin = computed(() => store.role === 'ADMIN')
const isLecturer = computed(() => store.role === 'TEACHER')
const isDorm = computed(() => store.role === 'DORM')
const active = computed(() => route.path)
const initial = computed(() => (user.value?.realName || '?').slice(0, 1))
const pageTitle = computed(() => route.meta?.title || '首页')

/** 红点计数：一次请求拿到全部数字，60 秒刷新，页面不可见时暂停。 */
const badges = reactive({ pending: 0, checkIn: 0, overdue: 0, archivable: 0 })
const checkInBadge = computed(() => badges.checkIn + badges.overdue)

let timer = null

async function loadBadges() {
  if (document.visibilityState === 'hidden') return
  try {
    const res = await getBadges()
    Object.assign(badges, res.data || {})
  } catch (e) {
    // 红点失败不影响主流程
  }
}

onMounted(() => {
  loadBadges()
  timer = setInterval(loadBadges, 60000)
})

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
})

function onCommand(command) {
  if (command === 'profile') {
    router.push('/profile')
  } else if (command === 'logout') {
    store.logout()
    router.push('/login')
  }
}
</script>

<style scoped>
.layout {
  height: 100vh;
  background: var(--app-bg);
}

/* ---------- 侧栏 ---------- */
.sider {
  background: var(--app-surface);
  border-right: 1px solid var(--app-border);
  display: flex;
  flex-direction: column;
}

.brand {
  height: 56px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 16px;
  border-bottom: 1px solid #f0f2f6;
}

.brand-mark {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: var(--app-primary-soft);
  color: var(--app-primary);
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-text {
  font-size: 15px;
  font-weight: 600;
  color: var(--app-text);
}

.menu {
  border-right: none;
  padding: 8px;
  flex: 1;
  overflow-y: auto;
}

.menu :deep(.el-menu-item) {
  position: relative;
  height: 42px;
  line-height: 42px;
  border-radius: 8px;
  margin-bottom: 4px;
  color: var(--app-text-2);
  font-size: 14px;
}

.menu :deep(.el-menu-item:hover) {
  background: #f4f6fa;
  color: var(--app-text);
}

.menu :deep(.el-menu-item.is-active) {
  background: var(--app-primary-soft);
  color: var(--app-primary);
  font-weight: 600;
}

.menu :deep(.el-menu-item .el-icon) {
  margin-right: 10px;
  font-size: 17px;
}

.dot {
  position: absolute;
  right: 12px;
  top: 50%;
  transform: translateY(-50%);
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--app-danger);
  color: #fff;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}

/* ---------- 顶栏 ---------- */
.header {
  height: 56px;
  background: var(--app-surface);
  border-bottom: 1px solid var(--app-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
}

.header-title {
  font-size: 15px;
  font-weight: 600;
}

.user-entry {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 8px;
}

.user-entry:hover {
  background: #f4f6fa;
}

.avatar {
  background: var(--app-primary);
  font-size: 13px;
}

.user-name {
  font-size: 14px;
  color: var(--app-text);
}

.arrow {
  color: var(--app-text-3);
  font-size: 12px;
}

/* ---------- 内容 ---------- */
.content {
  padding: 20px 24px;
  overflow-y: auto;
}
</style>
