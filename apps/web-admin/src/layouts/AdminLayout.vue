<script setup lang="ts">
import { ref, watch } from 'vue'
import AdminHeader from './components/AdminHeader.vue'
import AdminSidebar from './components/AdminSidebar.vue'

/** 侧边栏折叠状态记在本地，刷新后保持 */
const COLLAPSED_STORAGE_KEY = 'zhiduoxing.admin.sidebarCollapsed'

const sidebarCollapsed = ref(localStorage.getItem(COLLAPSED_STORAGE_KEY) === 'true')

watch(sidebarCollapsed, (collapsed) => {
  localStorage.setItem(COLLAPSED_STORAGE_KEY, String(collapsed))
})
</script>

<template>
  <div class="admin-layout">
    <AdminSidebar :collapsed="sidebarCollapsed" />
    <div class="admin-layout__main">
      <AdminHeader
        :sidebar-collapsed="sidebarCollapsed"
        @toggle-sidebar="sidebarCollapsed = !sidebarCollapsed"
      />
      <main class="admin-layout__content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.admin-layout {
  display: flex;
  height: 100vh;
}

.admin-layout__main {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.admin-layout__content {
  flex: 1;
  padding: 24px 32px;
  overflow: auto;
  background: var(--zdx-page-background);
}
</style>
