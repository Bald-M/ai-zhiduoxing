<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import logoUrl from '@/assets/logo.png'
import { firstAccessibleMenu, visibleMenuGroups } from '@/router/menu'
import { useSessionStore } from '@/stores/session'

defineProps<{
  /** 折叠时只显示图标（原型 A02b），悬停显示菜单名 */
  collapsed: boolean
}>()

const route = useRoute()
const session = useSessionStore()
// 只显示有查看权限的菜单（体验优化，接口权限由后端校验）
const menuGroups = computed(() => visibleMenuGroups(session.hasPermission))
const homeRoute = computed(() => {
  const first = firstAccessibleMenu(session.hasPermission)
  return first ? { name: first.routeName } : { name: 'forbidden' }
})
// 子页面（如编辑课程）通过 meta.menu 高亮所属的列表页菜单
const activeMenu = computed(() => route.meta.menu)
</script>

<template>
  <aside class="admin-sidebar" :class="{ 'is-collapsed': collapsed }">
    <RouterLink class="sidebar-brand" :to="homeRoute" aria-label="AI-智多星 管理后台">
      <img class="sidebar-brand__logo" :src="logoUrl" alt="" />
      <template v-if="!collapsed">
        <span class="sidebar-brand__name">AI-智多星</span>
        <span class="sidebar-brand__badge">后台</span>
      </template>
    </RouterLink>

    <nav class="sidebar-menu">
      <section v-for="group in menuGroups" :key="group.title" class="sidebar-group">
        <div v-if="collapsed" class="sidebar-group__divider" role="separator"></div>
        <div v-else class="sidebar-group__title">{{ group.title }}</div>
        <el-tooltip
          v-for="item in group.items"
          :key="item.routeName"
          :content="item.title"
          placement="right"
          :disabled="!collapsed"
        >
          <RouterLink
            class="sidebar-item"
            :class="{ 'is-active': activeMenu === item.routeName }"
            :to="{ name: item.routeName }"
            :aria-label="item.title"
          >
            <component :is="item.icon" class="sidebar-item__icon" :size="18" aria-hidden="true" />
            <span v-if="!collapsed" class="sidebar-item__title">{{ item.title }}</span>
          </RouterLink>
        </el-tooltip>
      </section>
    </nav>
  </aside>
</template>

<style scoped>
.admin-sidebar {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  box-sizing: border-box;
  width: 232px;
  height: 100vh;
  padding: 20px 12px;
  overflow-x: hidden;
  overflow-y: auto;
  background: #14231e;
  transition: width 0.2s ease;
}

.admin-sidebar.is-collapsed {
  width: 64px;
}

.sidebar-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 8px 12px;
  text-decoration: none;
}

.is-collapsed .sidebar-brand {
  justify-content: center;
  padding: 0 0 12px;
}

.sidebar-brand__logo {
  width: 28px;
  height: 28px;
}

.sidebar-brand__name {
  color: #fff;
  font-size: 17px;
  font-weight: 700;
  line-height: 24px;
  white-space: nowrap;
}

.sidebar-brand__badge {
  padding: 1px 6px;
  border-radius: 4px;
  background: #0e7c5a;
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  line-height: 16px;
}

.sidebar-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 2px;
}

.sidebar-group__title {
  padding: 16px 12px 6px;
  color: #6f827a;
  font-size: 12px;
  line-height: 18px;
  white-space: nowrap;
}

.sidebar-group:first-child .sidebar-group__title {
  padding-top: 12px;
}

.sidebar-group__divider {
  width: 24px;
  height: 1px;
  margin: 20px auto 6px;
  background: #ffffff1f;
}

.sidebar-group:first-child .sidebar-group__divider {
  margin-top: 16px;
}

.sidebar-item {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 40px;
  padding: 0 12px;
  border-radius: 8px;
  color: #c5cfca;
  font-size: 14px;
  line-height: 20px;
  text-decoration: none;
  white-space: nowrap;
}

.is-collapsed .sidebar-item {
  justify-content: center;
  padding: 0;
}

.sidebar-item:hover {
  background: #ffffff14;
}

.sidebar-item__icon {
  flex-shrink: 0;
  color: #8fa39a;
}

.sidebar-item.is-active {
  background: #0e7c5a;
  color: #fff;
  font-weight: 600;
}

.sidebar-item.is-active .sidebar-item__icon {
  color: #fff;
}
</style>
