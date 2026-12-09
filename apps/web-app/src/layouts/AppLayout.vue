<script setup lang="ts">
import logoUrl from '@/assets/logo.png'
</script>

<template>
  <div class="app-layout">
    <header class="app-header">
      <div class="app-header__inner">
        <RouterLink class="app-brand" to="/">
          <img class="app-brand__logo" :src="logoUrl" alt="" />
          <span class="app-brand__name">AI-智多星</span>
        </RouterLink>
        <!-- 顶部导航：业务页面随各模块开发后加入 -->
        <nav class="app-nav">
          <RouterLink class="app-nav__link" :to="{ name: 'system-health' }">系统状态</RouterLink>
        </nav>
      </div>
    </header>
    <main class="app-main">
      <RouterView />
    </main>
  </div>
</template>

<style scoped>
.app-layout {
  min-height: 100vh;
}

.app-header {
  background: #fff;
  border-bottom: 1px solid var(--el-border-color-light);
}

.app-header__inner {
  display: flex;
  align-items: center;
  gap: 48px;
  max-width: var(--zdx-content-max-width);
  height: 64px;
  margin: 0 auto;
  padding: 0 24px;
}

.app-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--el-text-color-primary);
  text-decoration: none;
}

.app-brand__logo {
  width: 32px;
  height: 32px;
}

.app-brand__name {
  font-size: 20px;
  font-weight: 600;
}

.app-nav {
  display: flex;
  gap: 32px;
}

.app-nav__link {
  color: var(--el-text-color-regular);
  font-size: 16px;
  text-decoration: none;
}

.app-nav__link.router-link-exact-active {
  color: var(--el-color-primary);
  font-weight: 600;
}

.app-main {
  max-width: var(--zdx-content-max-width);
  margin: 0 auto;
  padding: 32px 24px;
}
</style>
