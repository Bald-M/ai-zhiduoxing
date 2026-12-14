import type { Component } from 'vue'
import {
  IconLayers,
  IconLayoutDashboard,
  IconLibrary,
  IconListChecks,
  IconMessageSquareText,
  IconRoute,
  IconScrollText,
  IconSettings,
  IconShieldUser,
  IconUserCog,
  IconUsers,
} from '@/icons'

export interface MenuItem {
  /** 对应列表页的路由名，子页面通过 meta.menu 指回它来高亮菜单 */
  routeName: string
  title: string
  icon: Component
  /** 查看权限点（`<menu_code>:view`，API 设计 2.4），没有时不显示该菜单 */
  permission: string
}

export interface MenuGroup {
  title: string
  items: MenuItem[]
}

/** 侧边菜单：分组、名称与 sys_menu 一致（原型 A02）。 */
export const MENU_GROUPS: MenuGroup[] = [
  {
    title: '概览',
    items: [
      {
        routeName: 'dashboard',
        title: '数据看板',
        icon: IconLayoutDashboard,
        permission: 'dashboard:view',
      },
    ],
  },
  {
    title: '内容管理',
    items: [
      { routeName: 'subjects', title: '学科管理', icon: IconLayers, permission: 'subject:view' },
      { routeName: 'courses', title: '课程库', icon: IconLibrary, permission: 'course:view' },
      {
        routeName: 'practice-questions',
        title: '刷题题库',
        icon: IconListChecks,
        permission: 'practice_question:view',
      },
      {
        routeName: 'interview-questions',
        title: '面试题库',
        icon: IconMessageSquareText,
        permission: 'interview_question:view',
      },
      { routeName: 'routes', title: '学习路线', icon: IconRoute, permission: 'route:view' },
    ],
  },
  {
    title: '学员',
    items: [
      { routeName: 'students', title: '学员管理', icon: IconUsers, permission: 'student:view' },
    ],
  },
  {
    title: '系统',
    items: [
      { routeName: 'sys-users', title: '系统用户', icon: IconUserCog, permission: 'sys_user:view' },
      { routeName: 'roles', title: '角色管理', icon: IconShieldUser, permission: 'role:view' },
      {
        routeName: 'operation-logs',
        title: '操作日志',
        icon: IconScrollText,
        permission: 'operation_log:view',
      },
      {
        routeName: 'sys-params',
        title: '参数配置',
        icon: IconSettings,
        permission: 'sys_param:view',
      },
    ],
  },
]

export function findMenuEntry(routeName: string) {
  for (const group of MENU_GROUPS) {
    const item = group.items.find((menuItem) => menuItem.routeName === routeName)
    if (item) return { group, item }
  }
  return null
}

/** 按权限点过滤菜单，去掉没有可见菜单的分组 */
export function visibleMenuGroups(hasPermission: (permission: string) => boolean): MenuGroup[] {
  return MENU_GROUPS.map((group) => ({
    ...group,
    items: group.items.filter((item) => hasPermission(item.permission)),
  })).filter((group) => group.items.length > 0)
}

/** 第一个有权限的菜单：登录后的落地页和访问无权页面时的去处；一个都没有时返回 null */
export function firstAccessibleMenu(hasPermission: (permission: string) => boolean) {
  return visibleMenuGroups(hasPermission)[0]?.items[0] ?? null
}
