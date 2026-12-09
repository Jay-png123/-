<template>
  <el-container class="layout">
    <el-aside width="210px" class="aside">
      <div class="logo">请假管理系统</div>
      <el-menu :default-active="active" router background-color="#1f2d3d" text-color="#cfd8dc" active-text-color="#409eff">
        <el-menu-item index="/dashboard"><el-icon><HomeFilled /></el-icon><span>首页</span></el-menu-item>
        <template v-if="isStudent">
          <el-menu-item index="/apply"><el-icon><EditPen /></el-icon><span>新建请假</span></el-menu-item>
          <el-menu-item index="/my"><el-icon><Document /></el-icon><span>我的请假</span></el-menu-item>
        </template>
        <template v-if="isApprover">
          <el-menu-item index="/pending">
            <el-badge :value="badges.pending" :hidden="!badges.pending" class="badge">
              <el-icon><Checked /></el-icon><span>审批待办</span>
            </el-badge>
          </el-menu-item>
          <el-menu-item index="/handled"><el-icon><DocumentChecked /></el-icon><span>已办</span></el-menu-item>
        </template>
        <template v-if="isCounselor">
          <el-menu-item index="/check-in-pending">
            <el-badge :value="checkInBadge" :hidden="!checkInBadge" class="badge">
              <el-icon><Clock /></el-icon><span>销假待办</span>
            </el-badge>
          </el-menu-item>
        </template>
        <template v-if="isAdmin">
          <el-menu-item index="/admin">
            <el-badge :value="badges.archivable" :hidden="!badges.archivable" class="badge">
              <el-icon><Setting /></el-icon><span>管理</span>
            </el-badge>
          </el-menu-item>
        </template>
        <template v-if="isLecturer">
          <el-menu-item index="/teacher-schedule"><el-icon><Reading /></el-icon><span>我的课程</span></el-menu-item>
        </template>
        <template v-if="isDorm">
          <el-menu-item index="/dorm"><el-icon><House /></el-icon><span>查寝</span></el-menu-item>
        </template>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <el-dropdown trigger="click" @command="onCommand">
          <div class="user-entry">
            <el-avatar :size="32" class="avatar">{{ initial }}</el-avatar>
            <span class="user-name">{{ user?.realName }}</span>
            <el-icon class="arrow"><ArrowDown /></el-icon>
          </div>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile"><el-icon><User /></el-icon>个人中心</el-dropdown-item>
              <el-dropdown-item command="logout" divided><el-icon><SwitchButton /></el-icon>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>
      <el-main><router-view /></el-main>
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
/** 审批角色：辅导员按所带班级，学院领导/院长/党政联席会按学院；管理员可查看但无审批节点。 */
const isApprover = computed(() => ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isCounselor = computed(() => store.role === 'COUNSELOR')
const isAdmin = computed(() => store.role === 'ADMIN')
const isLecturer = computed(() => store.role === 'TEACHER')
const isDorm = computed(() => store.role === 'DORM')
const active = computed(() => route.path)
const initial = computed(() => (user.value?.realName || '?').slice(0, 1))

/** 红点计数：一次请求拿到全部数字，60 秒刷新一次，页面不可见时暂停。 */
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
.layout { height: 100vh; }
.aside { background: #1f2d3d; }
.logo { color: #fff; text-align: center; padding: 18px 0; font-weight: 600; }
.el-menu { border-right: none; }
.header { display: flex; justify-content: flex-end; align-items: center; background: #fff; border-bottom: 1px solid #eee; }
.user-entry { display: flex; align-items: center; gap: 8px; cursor: pointer; padding: 4px 8px; border-radius: 8px; }
.user-entry:hover { background: #f5f7fa; }
.avatar { background: #409eff; font-size: 15px; }
.user-name { font-size: 14px; color: #303133; }
.arrow { color: #909399; font-size: 12px; }
.badge { display: flex; align-items: center; }
:deep(.badge .el-badge__content) { top: 6px; right: 6px; }
</style>
