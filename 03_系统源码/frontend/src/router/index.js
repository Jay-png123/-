import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue') },
  {
    path: '/',
    component: () => import('../layouts/MainLayout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '首页' } },
      { path: 'my', component: () => import('../views/MyRequests.vue'), meta: { title: '我的请假', roles: ['STUDENT'] } },
      { path: 'apply', component: () => import('../views/Apply.vue'), meta: { title: '新建请假', roles: ['STUDENT'] } },
      { path: 'pending', component: () => import('../views/Pending.vue'), meta: { title: '审批待办', roles: ['TEACHER', 'ADMIN'] } }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const token = localStorage.getItem('token')
  if (to.path !== '/login' && !token) return '/login'
  if (to.path === '/login' && token) return '/'
  return true
})

export default router
