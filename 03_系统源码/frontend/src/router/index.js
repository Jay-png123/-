import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../store/user'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue') },
  {
    path: '/',
    component: () => import('../layouts/MainLayout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '首页' } },
      { path: 'my', component: () => import('../views/MyRequests.vue'), meta: { title: '我的请假', group: '学生办理', roles: ['STUDENT'] } },
      { path: 'apply', component: () => import('../views/Apply.vue'), meta: { title: '新建请假', group: '学生办理', roles: ['STUDENT'] } },
      {
        path: 'pending',
        component: () => import('../views/ApprovalBoard.vue'),
        meta: { title: '审批中心', group: '审批办理', roles: ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'] }
      },
      { path: 'check-in-pending', component: () => import('../views/CheckInPending.vue'), meta: { title: '销假待办', group: '审批办理', roles: ['COUNSELOR'] } },
      { path: 'leave-analysis', component: () => import('../views/LeaveAnalysis.vue'), meta: { title: '请假分析', group: '职责查看', roles: ['COUNSELOR'] } },
      {
        path: 'handled',
        redirect: { path: '/pending', query: { tab: 'handled' } },
        meta: { roles: ['COUNSELOR', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'] }
      },
      {
        path: 'scope-board',
        component: () => import('../views/ScopeBoard.vue'),
        // ADMIN 不再进入业务名册：账号/组织维护不能顺带查看全校逐人请假
        meta: { title: '班级名册', group: '职责查看', roles: ['COUNSELOR', 'ATTENDANCE', 'COLLEGE_LEADER', 'DEAN', 'PARTY_COMMITTEE'] }
      },
      { path: 'teacher-schedule', component: () => import('../views/TeacherSchedule.vue'), meta: { title: '我的课程', group: '教学查看', roles: ['TEACHER'] } },
      { path: 'dorm', component: () => import('../views/DormRoster.vue'), meta: { title: '查寝', group: '查寝查看', roles: ['DORM'] } },
      { path: 'attendance', component: () => import('../views/Attendance.vue'), meta: { title: '考勤查询', group: '考勤查看', roles: ['ATTENDANCE'] } },
      { path: 'manager-stats', component: () => import('../views/ManagerStats.vue'), meta: { title: '学院统计', group: '学院管理', roles: ['MANAGER'] } },
      { path: 'notifications', component: () => import('../views/Notifications.vue'), meta: { title: '站内通知', parent: '/dashboard' } },
      { path: 'admin', component: () => import('../views/Admin.vue'), meta: { title: '系统管理', group: '系统管理', roles: ['ADMIN'] } },
      { path: 'profile', component: () => import('../views/Profile.vue'), meta: { title: '个人中心', parent: '/dashboard' } }
    ]
  },
  { path: '/:pathMatch(.*)*', component: () => import('../views/NotFound.vue') }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const token = localStorage.getItem('token')
  if (to.path !== '/login' && !token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && token) return '/'
  // 首次登录必须改密的账号，除个人中心外一律拦回改密
  const raw = localStorage.getItem('user')
  const me = raw ? JSON.parse(raw) : null
  if (me?.mustChangePassword && to.path !== '/profile') return '/profile'
  // 客户端按路由 meta.roles 做访问限制；服务端仍独立鉴权，前端隐藏/拦截不能替代后端授权。
  // 无权限时带上被拒路由回到工作台，由工作台给出明确提示，避免“地址变了但没有任何解释”。
  const roles = to.meta?.roles
  if (roles && roles.length) {
    const store = useUserStore()
    if (!roles.includes(store.role)) {
      return { path: '/dashboard', query: { denied: to.fullPath } }
    }
  }
  return true
})

export default router
