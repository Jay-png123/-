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
        <el-menu-item index="/profile"><el-icon><User /></el-icon><span>个人中心</span></el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span>{{ user?.realName }}（{{ roleLabel }}）<span v-if="user?.studentNo" class="no"> {{ user.studentNo }}</span></span>
        <el-button text @click="onLogout">退出登录</el-button>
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
const roleLabel = computed(() => ({
  STUDENT: '学生',
  COUNSELOR: '辅导员',
  COLLEGE_LEADER: '学院分管领导',
  DEAN: '院长',
  PARTY_COMMITTEE: '党政联席会',
  ADMIN: '系统管理员',
  TEACHER: '任课教师',
  DORM: '查寝人员'
}[store.role] || store.role))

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

function onLogout() {
  store.logout()
  router.push('/login')
}
</script>

<style scoped>
.layout { height: 100vh; }
.aside { background: #1f2d3d; }
.logo { color: #fff; text-align: center; padding: 18px 0; font-weight: 600; }
.el-menu { border-right: none; }
.header { display: flex; justify-content: space-between; align-items: center; background: #fff; border-bottom: 1px solid #eee; }
.no { color: #909399; font-size: 13px; }
.badge { display: flex; align-items: center; }
:deep(.badge .el-badge__content) { top: 6px; right: 6px; }
</style>
