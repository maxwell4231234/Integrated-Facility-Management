import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

/**
 * 移动端路由。
 *
 * base 取 Vite 注入的 `BASE_URL`：
 * - H5：`base '/m/'` → `/m/...`，history 回退落到 `/m/index.html`（Nginx `try_files`，S5-11）
 * - Capacitor 壳：`--base /` → 页面就是 App 根，`/login` 直接可用
 * 写死 `/m/` 会让壳一片白屏（壳里根目录就是 App 本身，没有 m/ 这一层）。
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
  history: createWebHistory(import.meta.env.BASE_URL),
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
