<script setup lang="ts">
import { IconPanelLeftClose, IconPanelLeftOpen } from '@/icons'
import AdminBreadcrumb from './AdminBreadcrumb.vue'
import AdminUserMenu from './AdminUserMenu.vue'

defineProps<{
  sidebarCollapsed: boolean
}>()

const emit = defineEmits<{
  toggleSidebar: []
}>()
</script>

<template>
  <header class="admin-header">
    <div class="admin-header__left">
      <button
        type="button"
        class="admin-header__toggle"
        :aria-label="sidebarCollapsed ? '展开侧边栏' : '收起侧边栏'"
        @click="emit('toggleSidebar')"
      >
        <IconPanelLeftOpen v-if="sidebarCollapsed" :size="18" aria-hidden="true" />
        <IconPanelLeftClose v-else :size="18" aria-hidden="true" />
      </button>
      <AdminBreadcrumb />
    </div>
    <AdminUserMenu />
  </header>
</template>

<style scoped>
.admin-header {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  padding: 0 32px;
  background: #fff;
}

.admin-header__left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.admin-header__toggle {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #5c6a64;
  cursor: pointer;
}

.admin-header__toggle:hover {
  background: #14231e0a;
}
</style>
