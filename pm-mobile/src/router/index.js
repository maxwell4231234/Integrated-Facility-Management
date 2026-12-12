import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

/**
 * 移动端路由。
 *
 * base 必须是 `/m/`：产物挂在同一个 web 根的子目录下，history 回退也要落到 `/m/index.html`
 * （Nginx 的 `try_files ... /m/index.html`，S5-11）。
 */
const routes = [
  { path: '/', redirect: '/tasks' },
  { path: '/login', name: 'Login', component: () => import('@/views/Login.vue'), meta: { guest: true } },
  { path: '/tasks', name: 'TaskList', component: () => import('@/views/TaskList.vue') },
  { path: '/scan', name: 'Scan', component: () => import('@/views/Scan.vue') },
  { path: '/execute/:taskId', name: 'Execute', component: () => import('@/views/Execute.vue') },
  { path: '/records', name: 'Records', component: () => import('@/views/Records.vue') },
  { path: '/records/:id', name: 'RecordDetail', component: () => import('@/views/RecordDetail.vue') },
  { path: '/profile', name: 'Profile', component: () => import('@/views/Profile.vue') },
  { path: '/:pathMatch(.*)*', redirect: '/tasks' }
]

const router = createRouter({
  history: createWebHistory('/m/'),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (!to.meta.guest && !auth.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.guest && auth.isLogin) {
    return { path: '/tasks' }
  }
  return true
})

export default router
