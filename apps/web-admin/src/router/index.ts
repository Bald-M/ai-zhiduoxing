import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '@/layouts/AdminLayout.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      component: AdminLayout,
      children: [
        {
          path: '',
          name: 'system-health',
          component: () => import('@/views/system/HealthView.vue'),
          meta: { title: '系统状态' },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.afterEach((to) => {
  const title = to.meta.title
  document.title =
    typeof title === 'string' ? `${title} - AI-智多星 管理后台` : 'AI-智多星 管理后台'
})

export default router
