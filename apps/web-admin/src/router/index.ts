import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { fetchCurrentUser } from '@/api/auth'
import { firstAccessibleMenu } from '@/router/menu'
import AdminLayout from '@/layouts/AdminLayout.vue'
import { pinia } from '@/stores'
import { useSessionStore } from '@/stores/session'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    /** 所属菜单的路由名：子页面据此高亮父菜单，并生成"父页面 / 子页面"面包屑 */
    menu?: string
    /** 访问权限点：没有时路由守卫改去第一个有权限的菜单；真正的权限校验在后端 */
    permission?: string
    /** 需要登录才能访问（主布局及其子页面） */
    requiresAuth?: boolean
  }
}

/** 主布局内的页面，与原型 A02–A16 一一对应 */
const layoutChildren: RouteRecordRaw[] = [
  {
    path: 'dashboard',
    name: 'dashboard',
    component: () => import('@/views/dashboard/DashboardView.vue'),
    meta: { title: '数据看板', menu: 'dashboard', permission: 'dashboard:view' },
  },
  {
    path: 'subjects',
    name: 'subjects',
    component: () => import('@/views/subject/SubjectListView.vue'),
    meta: { title: '学科管理', menu: 'subjects', permission: 'subject:view' },
  },
  {
    path: 'courses',
    name: 'courses',
    component: () => import('@/views/course/CourseListView.vue'),
    meta: { title: '课程库', menu: 'courses', permission: 'course:view' },
  },
  {
    path: 'courses/new',
    name: 'course-create',
    component: () => import('@/views/course/CourseEditView.vue'),
    meta: { title: '新增课程', menu: 'courses', permission: 'course:create' },
  },
  {
    path: 'courses/:courseId/edit',
    name: 'course-edit',
    component: () => import('@/views/course/CourseEditView.vue'),
    meta: { title: '编辑课程', menu: 'courses', permission: 'course:update' },
  },
  {
    path: 'practice-questions',
    name: 'practice-questions',
    component: () => import('@/views/practice-question/PracticeQuestionListView.vue'),
    meta: { title: '刷题题库', menu: 'practice-questions', permission: 'practice_question:view' },
  },
  {
    path: 'practice-questions/new',
    name: 'practice-question-create',
    component: () => import('@/views/practice-question/PracticeQuestionEditView.vue'),
    meta: {
      title: '新增题目',
      menu: 'practice-questions',
      permission: 'practice_question:create',
    },
  },
  {
    path: 'practice-questions/:questionId/edit',
    name: 'practice-question-edit',
    component: () => import('@/views/practice-question/PracticeQuestionEditView.vue'),
    meta: {
      title: '编辑题目',
      menu: 'practice-questions',
      permission: 'practice_question:update',
    },
  },
  {
    path: 'interview-questions',
    name: 'interview-questions',
    component: () => import('@/views/interview-question/InterviewQuestionListView.vue'),
    meta: {
      title: '面试题库',
      menu: 'interview-questions',
      permission: 'interview_question:view',
    },
  },
  {
    path: 'routes',
    name: 'routes',
    component: () => import('@/views/learning-route/LearningRouteListView.vue'),
    meta: { title: '学习路线', menu: 'routes', permission: 'route:view' },
  },
  {
    path: 'routes/new',
    name: 'route-create',
    component: () => import('@/views/learning-route/LearningRouteEditView.vue'),
    meta: { title: '新增路线', menu: 'routes', permission: 'route:create' },
  },
  {
    path: 'routes/:routeId/edit',
    name: 'route-edit',
    component: () => import('@/views/learning-route/LearningRouteEditView.vue'),
    meta: { title: '编辑路线', menu: 'routes', permission: 'route:update' },
  },
  {
    path: 'students',
    name: 'students',
    component: () => import('@/views/student/StudentListView.vue'),
    meta: { title: '学员管理', menu: 'students', permission: 'student:view' },
  },
  {
    path: 'students/:studentId',
    name: 'student-detail',
    component: () => import('@/views/student/StudentDetailView.vue'),
    meta: { title: '学员详情', menu: 'students', permission: 'student:view' },
  },
  {
    path: 'sys-users',
    name: 'sys-users',
    component: () => import('@/views/system/SysUserListView.vue'),
    meta: { title: '系统用户', menu: 'sys-users', permission: 'sys_user:view' },
  },
  {
    path: 'roles',
    name: 'roles',
    component: () => import('@/views/system/RoleListView.vue'),
    meta: { title: '角色管理', menu: 'roles', permission: 'role:view' },
  },
  {
    path: 'operation-logs',
    name: 'operation-logs',
    component: () => import('@/views/system/OperationLogListView.vue'),
    meta: { title: '操作日志', menu: 'operation-logs', permission: 'operation_log:view' },
  },
  {
    path: 'sys-params',
    name: 'sys-params',
    component: () => import('@/views/system/SysParamView.vue'),
    meta: { title: '参数配置', menu: 'sys-params', permission: 'sys_param:view' },
  },
  {
    path: 'forbidden',
    name: 'forbidden',
    component: () => import('@/views/error/ForbiddenView.vue'),
    meta: { title: '暂无权限' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/auth/LoginView.vue'),
      meta: { title: '登录' },
    },
    {
      path: '/',
      component: AdminLayout,
      redirect: { name: 'dashboard' },
      meta: { requiresAuth: true },
      children: layoutChildren,
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/error/NotFoundView.vue'),
      meta: { title: '页面不存在' },
    },
  ],
})

/** 登录态拦截只做前端导航控制，真正的认证在后端。 */
router.beforeEach(async (to) => {
  const session = useSessionStore(pinia)
  if (to.name === 'login') {
    return session.isLoggedIn ? { path: '/' } : true
  }
  if (!to.matched.some((record) => record.meta.requiresAuth)) return true
  if (!session.isLoggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (!session.user) {
    // 刷新页面后只剩令牌，补取当前用户；令牌失效时请求封装已清除登录态
    try {
      session.setUser(await fetchCurrentUser())
    } catch {
      if (!session.isLoggedIn) return { name: 'login', query: { redirect: to.fullPath } }
    }
  }
  const permission = to.meta.permission
  if (permission && !session.hasPermission(permission)) {
    // 没有该页面权限（含登录后默认落地的数据看板）：改去第一个有权限的菜单
    const fallback = firstAccessibleMenu(session.hasPermission)
    return fallback ? { name: fallback.routeName } : { name: 'forbidden' }
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title
  document.title =
    typeof title === 'string' ? `${title} - AI-智多星 管理后台` : 'AI-智多星 管理后台'
})

export default router
