<template>
  <el-container class="layout">
    <el-aside class="sider" :class="{ collapsed, 'mobile-open': mobileOpen }">
      <div class="brand">
        <div class="brand-mark"><AppLogo /></div>
        <div v-show="!collapsed" class="brand-copy">
          <span class="brand-text">请假管理</span>
          <span class="brand-sub">Leave Approval</span>
        </div>
      </div>

      <el-menu :default-active="active" router :collapse="collapsed" class="menu">
        <el-menu-item index="/dashboard">
          <el-icon><HomeFilled /></el-icon><span>工作台</span>
        </el-menu-item>

        <template v-if="isStudent">
          <div class="menu-group">学生办理</div>
          <el-menu-item index="/apply">
            <el-icon><EditPen /></el-icon><span>新建请假</span>
          </el-menu-item>
          <el-menu-item index="/my">
            <el-icon><Document /></el-icon><span>我的请假</span>
          </el-menu-item>
        </template>

        <template v-if="isApprover">
          <div class="menu-group">审批办理</div>
          <el-menu-item index="/pending">
            <el-icon><Checked /></el-icon>
            <span>审批中心</span>
            <span v-if="badges.pending" class="dot">{{ badges.pending }}</span>
          </el-menu-item>
        </template>

        <template v-if="isCounselor">
          <el-menu-item index="/check-in-pending">
            <el-icon><Clock /></el-icon>
            <span>销假待办</span>
            <span v-if="checkInBadge" class="dot">{{ checkInBadge }}</span>
          </el-menu-item>
        </template>

        <template v-if="isScopeBoard">
          <div class="menu-group">职责查看</div>
          <el-menu-item index="/scope-board">
            <el-icon><Tickets /></el-icon><span>班级名册</span>
          </el-menu-item>
          <el-menu-item v-if="isCounselor" index="/leave-analysis">
            <el-icon><DataAnalysis /></el-icon><span>请假分析</span>
          </el-menu-item>
        </template>

        <template v-if="isLecturer">
          <div class="menu-group">教学查看</div>
          <el-menu-item index="/teacher-schedule">
            <el-icon><Reading /></el-icon><span>我的课程</span>
          </el-menu-item>
        </template>

        <template v-if="isDorm">
          <div class="menu-group">查寝查看</div>
          <el-menu-item index="/dorm">
            <el-icon><House /></el-icon><span>查寝名单</span>
          </el-menu-item>
        </template>

        <template v-if="isAttendance">
          <div class="menu-group">考勤查看</div>
          <el-menu-item index="/attendance">
            <el-icon><Calendar /></el-icon><span>考勤查询</span>
          </el-menu-item>
        </template>

        <template v-if="isManager">
          <div class="menu-group">学院管理</div>
          <el-menu-item index="/manager-stats">
            <el-icon><DataAnalysis /></el-icon><span>学院统计</span>
          </el-menu-item>
        </template>

        <template v-if="isAdmin">
          <div class="menu-group">系统管理</div>
          <el-menu-item index="/admin">
            <el-icon><Setting /></el-icon><span>管理后台</span>
            <span v-if="badges.archivable" class="dot">{{ badges.archivable }}</span>
          </el-menu-item>
        </template>
      </el-menu>

      <div class="sider-foot">
        <span v-if="!collapsed" class="env-badge">演示环境</span>
        <el-tooltip v-if="collapsed" content="演示环境，数据均为虚构" placement="right">
          <el-icon class="env-dot"><InfoFilled /></el-icon>
        </el-tooltip>
      </div>
    </el-aside>

    <div v-if="mobileOpen" class="sider-mask" @click="mobileOpen = false" />

    <el-container class="main">
      <el-header class="header">
        <div class="header-left">
          <span class="mobile-brand"><AppLogo /></span>
          <el-icon class="icon-btn" role="button" tabindex="0" aria-label="折叠侧栏"
                   @click="toggleCollapse" @keydown.enter="toggleCollapse" @keydown.space.prevent="toggleCollapse">
            <Expand v-if="collapsed" /><Fold v-else />
          </el-icon>
          <!--
            全局「返回上一级」：顶栏常驻，位置固定，肌肉记忆一致。
            判定：优先走路由历史（Vue Router 的 history.state.back 只记录站内来源）；
            没有站内历史时，回落到该页面声明的父级（meta.parent），再没有就回工作台。
          -->
          <el-tooltip :content="backTooltip" placement="bottom">
            <button v-if="backTarget" class="icon-btn back-btn" type="button" aria-label="返回上一级"
                    @click="goBack">
              <el-icon><ArrowLeft /></el-icon>
            </button>
          </el-tooltip>
          <span class="title">{{ route.meta?.group || '校园请假审批' }}</span>
        </div>
        <div class="header-right">
          <el-tooltip content="站内通知" placement="bottom">
            <el-badge :value="badges.notifications" :hidden="!badges.notifications" :max="99" :offset="[0, 2]" class="bell">
              <el-icon class="icon-btn" role="button" tabindex="0" aria-label="通知"
                       @click="router.push('/notifications')"
                       @keydown.enter="router.push('/notifications')"
                       @keydown.space.prevent="router.push('/notifications')"><Bell /></el-icon>
            </el-badge>
          </el-tooltip>
          <span class="header-divider" />
          <el-dropdown trigger="click" @command="onCommand">
            <span class="user-entry" role="button" tabindex="0" aria-haspopup="menu" aria-label="用户菜单">
              <el-avatar :size="28" class="avatar">{{ initial }}</el-avatar>
              <span class="user-copy">
                <span class="user-name">{{ user?.realName }}</span>
                <span class="user-role">{{ roleLabel(store.role) }}</span>
              </span>
              <el-icon class="arrow"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人中心
                </el-dropdown-item>
                <el-dropdown-item command="logout" divided>
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main ref="contentRef" class="content">
        <div class="page">
          <router-view v-slot="{ Component, route: current }">
            <Transition name="view-fade" mode="out-in">
              <component :is="Component" :key="current.path" />
            </Transition>
          </router-view>
        </div>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '../store/user'
import { getBadges } from '../api/profile'
import { roleLabel } from '../utils/format'
import AppLogo from '../components/AppLogo.vue'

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
const isAttendance = computed(() => store.role === 'ATTENDANCE')
// ADMIN 不在此列：管理员只做归档、账号/组织维护与审计，不进入业务名册
const isScopeBoard = computed(() => ['COUNSELOR', 'ATTENDANCE', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'].includes(store.role))
const isManager = computed(() => store.role === 'MANAGER')
const active = computed(() => route.path)
const initial = computed(() => (user.value?.realName || '?').slice(0, 1))

/**
 * 返回上一级的目标。
 *
 * <p>应用是侧栏驱动的单层 SPA，"上一层"有三种来源，优先级从高到低：
 *  1. 站内路由历史（Vue Router 的 history.state.back 只记录站内跳转，不会把外部页算进来）；
 *  2. 该页面在路由 meta 里声明的 parent（如个人中心、站内通知 → 工作台）；
 *  3. 都没有 → 工作台首页。
 * 返回目标为空（首页自己）时不显示按钮，避免出现点了没反应的"死按钮"。
 */
const backTarget = computed(() => {
  if (route.path === '/dashboard') return null
  const st = router.options.history?.state
  if (st?.back) return { type: 'history' }
  if (route.meta?.parent) return { type: 'path', path: route.meta.parent }
  return { type: 'path', path: '/dashboard' }
})

const backTooltip = computed(() => {
  if (backTarget.value?.type === 'history') return '返回上一页'
  return '回到工作台'
})

function goBack() {
  const target = backTarget.value
  if (!target) return
  if (target.type === 'history') router.back()
  else router.push(target.path)
}

/** 侧栏折叠状态。 */
const collapsed = ref(false)
const mobileOpen = ref(false)
const isMobile = ref(false)
const contentRef = ref(null)
let mediaQuery = null

function onMediaChange(e) {
  isMobile.value = e.matches
  if (!e.matches) mobileOpen.value = false
  else collapsed.value = false
}

function toggleCollapse() {
  if (isMobile.value) mobileOpen.value = !mobileOpen.value
  else collapsed.value = !collapsed.value
}

/** 切页时收起移动端抽屉，并把内容区滚回顶部（否则长列表跳转会停在中间）。 */
watch(() => route.fullPath, async () => {
  mobileOpen.value = false
  await nextTick()
  if (contentRef.value?.$el) contentRef.value.$el.scrollTop = 0
}, { immediate: true })

/** 红点计数：一次请求拿到全部数字，60 秒刷新，页面不可见时暂停。 */
const badges = reactive({ pending: 0, checkIn: 0, overdue: 0, archivable: 0, notifications: 0 })
const checkInBadge = computed(() => badges.checkIn + badges.overdue)

let timer = null

async function loadBadges() {
  if (document.visibilityState === 'hidden') return
  // 首次登录未改密时只放行个人中心，轮询红点只会反复 428。
  if (store.user?.mustChangePassword) return
  try {
    const res = await getBadges()
    Object.assign(badges, res.data || {})
  } catch (e) {
    // 红点失败不影响主流程
  }
}

onMounted(() => {
  loadBadges()
  window.addEventListener('badge:refresh', loadBadges)
  timer = setInterval(loadBadges, 60000)
  // 窄屏改为抽屉式侧栏，避免 236px 侧栏挤占手机内容区。
  mediaQuery = window.matchMedia('(max-width: 900px)')
  isMobile.value = mediaQuery.matches
  mediaQuery.addEventListener('change', onMediaChange)
})

onBeforeUnmount(() => {
  window.removeEventListener('badge:refresh', loadBadges)
  if (timer) clearInterval(timer)
  mediaQuery?.removeEventListener('change', onMediaChange)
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
.layout { height: 100vh; background: var(--bg-app); }

/* ---------- 侧栏：深色但不抢戏，分组弱化 ---------- */
.sider {
  width: var(--sider-w);
  background: #1d232c;
  border-right: 0;
  display: flex;
  flex-direction: column;
  transition: width 220ms var(--ease), transform 220ms var(--ease);
  z-index: 10;
}
.sider.collapsed { width: var(--sider-w-collapsed); }

.brand {
  height: var(--header-h);
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 16px;
  flex: none;
  overflow: hidden;
}
.sider.collapsed .brand { justify-content: center; padding: 0; }
.brand-mark {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  background: var(--brand-gradient);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}
.brand-mark :deep(.app-logo) { width: 17px; height: 17px; }
.brand-copy { display: flex; flex-direction: column; line-height: 1.2; min-width: 0; }
.brand-text { color: #f3f4f6; font-size: 14.5px; font-weight: 650; letter-spacing: .01em; white-space: nowrap; }
.brand-sub { color: rgba(255,255,255,.40); font-size: 11px; letter-spacing: .16em; text-transform: uppercase; white-space: nowrap; margin-top: 3px; }

.menu { border-right: none; padding: 10px 10px 16px; flex: 1; overflow-y: auto; overflow-x: hidden; background: transparent; }
.menu :deep(.el-menu-item) {
  position: relative;
  height: 40px;
  line-height: 40px;
  border-radius: 9px;
  margin: 2px 0;
  color: rgba(226, 231, 238, .68);
  font-size: 14px;
  font-weight: 500;
  transition: background 150ms var(--ease), color 150ms var(--ease);
}
.menu :deep(.el-menu-item:hover) { background: rgba(255,255,255,.06); color: #fff; }
.menu :deep(.el-menu-item.is-active) { background: rgba(255,255,255,.10); color: #fff; font-weight: 600; }
.menu :deep(.el-menu-item.is-active)::before {
  content: '';
  position: absolute;
  left: -10px;
  top: 9px;
  bottom: 9px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--brand-500);
}
.menu :deep(.el-menu-item .el-icon) { margin-right: 10px; font-size: 16px; color: currentColor; }
.menu-group {
  margin: 16px 10px 5px;
  color: rgba(214, 224, 236, .36);
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: .12em;
}
.menu-group:first-of-type { margin-top: 4px; }
.sider.collapsed .menu-group { display: none; }
.sider.collapsed .menu :deep(.el-menu-item) { justify-content: center; padding: 0; }
.sider.collapsed .menu :deep(.el-menu-item .el-icon) { margin-right: 0; font-size: 17px; }

.dot {
  position: absolute;
  right: 8px;
  top: 50%;
  transform: translateY(-50%);
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--brand-500);
  color: #fff;
  font-size: 11.5px;
  font-weight: 700;
  line-height: 18px;
  text-align: center;
}
.sider.collapsed .dot { display: none; }

.sider-foot { flex: none; padding: 12px 14px; display: flex; align-items: center; }
.sider.collapsed .sider-foot { justify-content: center; padding: 12px 0; }
.env-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  color: rgba(235,240,248,.56);
  background: rgba(255,255,255,.05);
  border-radius: 999px;
  padding: 4px 9px;
}
.env-badge::before { content: ''; width: 5px; height: 5px; border-radius: 50%; background: #5fd0a4; }
.env-dot { font-size: 15px; color: rgba(255,255,255,.42); }

/* ---------- 顶栏：只放页面标题与全局入口，不再重复面包屑层级 ---------- */
.header {
  height: var(--header-h);
  background: rgba(255,255,255,.86);
  backdrop-filter: saturate(150%) blur(10px);
  border-bottom: 1px solid var(--line);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 0 24px;
  flex: none;
  position: relative;
  z-index: 5;
}
.header-left { display: flex; align-items: center; gap: 10px; min-width: 0; }
.mobile-brand {
  display: none;
  width: 28px; height: 28px; border-radius: 8px;
  background: var(--brand-gradient); color: #fff;
  align-items: center; justify-content: center; flex: none;
}
.mobile-brand :deep(.app-logo) { width: 15px; height: 15px; }

.icon-btn {
  font-size: 17px;
  color: var(--ink-500);
  cursor: pointer;
  width: 32px;
  height: 32px;
  padding: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  transition: background 150ms var(--ease), color 150ms var(--ease);
}
.icon-btn:hover { background: var(--bg-hover); color: var(--ink-900); }

/* 返回上一级：与折叠按钮同规格，但用描边框区分，避免被误认成折叠 */
.back-btn {
  border: 1px solid var(--line);
  background: var(--surface);
  color: var(--ink-600);
}
.back-btn:hover { border-color: #cfc9bf; color: var(--brand-700); background: var(--brand-50); }

.title-block { display: flex; align-items: baseline; gap: 8px; min-width: 0; }
.title-group { font-size: 13px; color: var(--ink-400); white-space: nowrap; }
.title-group::after { content: '/'; margin-left: 8px; color: var(--ink-300); }
.title {
  margin: 0;
  font-size: 16px;
  font-weight: 650;
  color: var(--ink-900);
  letter-spacing: -.01em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.header-right { display: flex; align-items: center; gap: 6px; flex: none; }
.header-divider { width: 1px; height: 16px; background: var(--line); margin: 0 4px; }
.bell { cursor: pointer; display: inline-flex; }
.user-entry {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 3px 8px 3px 3px;
  border-radius: 999px;
  transition: background 150ms var(--ease);
  outline: none;
}
.user-entry:hover { background: var(--bg-hover); }
.avatar { background: var(--brand-gradient); font-size: 12px; font-weight: 650; flex: none; }
.user-copy { display: flex; flex-direction: column; line-height: 1.2; }
.user-name { font-size: 13.5px; font-weight: 650; color: var(--ink-800); }
.user-role { font-size: 12px; color: var(--ink-500); margin-top: 1px; }
.arrow { color: var(--ink-300); font-size: 12px; margin-left: 1px; }

/* ---------- 内容区 ---------- */
.content {
  padding: 24px 28px 40px;
  overflow-y: auto;
  background: var(--bg-app);
}
.page { width: 100%; max-width: var(--page-max); margin: 0 auto; }

@media (max-width: 900px) {
  .sider {
    position: fixed; left: 0; top: 0; bottom: 0;
    width: var(--sider-w);
    transform: translateX(-100%);
    transition: transform 220ms var(--ease);
    z-index: 70;
    box-shadow: 0 0 40px rgba(15,23,42,.28);
  }
  .sider.mobile-open { transform: none; }
  .sider.collapsed { width: var(--sider-w); }
  .sider-mask { position: fixed; inset: 0; background: rgba(15,23,42,.40); z-index: 65; animation: fade 160ms var(--ease); }
  .main { width: 100%; min-width: 0; }
  .mobile-brand { display: inline-flex; }
  .content { padding: 18px 16px 32px; }
  .header { padding: 0 14px; }
  .title-group { display: none; }
}
@media (max-width: 720px) {
  .user-copy { display: none; }
  .title { font-size: 14px; }
}
</style>
