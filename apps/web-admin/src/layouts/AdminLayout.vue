<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import logoUrl from '@/assets/logo.png'

const route = useRoute()
const pageTitle = computed(() => (typeof route.meta.title === 'string' ? route.meta.title : ''))
</script>

<template>
  <el-container class="admin-layout">
    <el-aside class="admin-aside" width="220px">
      <RouterLink class="admin-brand" to="/">
        <img class="admin-brand__logo" :src="logoUrl" alt="" />
        <span class="admin-brand__name">AI-智多星</span>
      </RouterLink>
      <!-- 侧边菜单：业务菜单随各模块开发后加入，并按 ADM-03 返回的权限点渲染 -->
      <el-menu class="admin-menu" router :default-active="route.path">
        <el-menu-item index="/">系统状态</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="admin-header">
        <h1 class="admin-header__title">{{ pageTitle }}</h1>
      </el-header>
      <el-main class="admin-main">
        <RouterView />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.admin-layout {
  min-height: 100vh;
}

.admin-aside {
  background: #fff;
  border-right: 1px solid var(--el-border-color-light);
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 64px;
  padding: 0 24px;
  color: var(--el-text-color-primary);
  text-decoration: none;
}

.admin-brand__logo {
  width: 28px;
  height: 28px;
}

.admin-brand__name {
  font-size: 18px;
  font-weight: 600;
}

.admin-menu {
  border-right: none;
}

.admin-header {
  display: flex;
  align-items: center;
  background: #fff;
  border-bottom: 1px solid var(--el-border-color-light);
}

.admin-header__title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}

.admin-main {
  padding: 24px;
}
</style>
