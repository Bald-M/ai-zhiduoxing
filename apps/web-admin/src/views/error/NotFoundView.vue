<script setup lang="ts">
import logoUrl from '@/assets/logo.png'
</script>

<template>
  <div class="not-found">
    <div class="not-found__content">
      <div class="not-found__brand">
        <img class="not-found__logo" :src="logoUrl" alt="" />
        <span class="not-found__name">AI-智多星</span>
      </div>
      <p class="not-found__code">404</p>
      <h1 class="not-found__title">页面不存在或已被移除</h1>
      <p class="not-found__desc">请检查地址是否正确，或回到数据看板继续操作</p>
      <RouterLink class="not-found__back" :to="{ name: 'dashboard' }">返回数据看板</RouterLink>
    </div>
  </div>
</template>

<style scoped>
.not-found {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  background: var(--zdx-page-background);
}

.not-found__content {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.not-found__brand {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 48px;
}

.not-found__logo {
  width: 28px;
  height: 28px;
}

.not-found__name {
  color: #14231e;
  font-size: 17px;
  font-weight: 700;
  line-height: 24px;
}

.not-found__code {
  margin: 0;
  color: #0e7c5a;
  font-family: 'DIN Alternate', 'Helvetica Neue', Arial, sans-serif;
  font-size: 96px;
  font-weight: 700;
  line-height: 112px;
}

.not-found__title {
  margin: 8px 0 0;
  color: #14231e;
  font-size: 20px;
  font-weight: 600;
  line-height: 28px;
}

.not-found__desc {
  margin: 8px 0 32px;
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.not-found__back {
  display: flex;
  align-items: center;
  height: 40px;
  padding: 0 20px;
  border-radius: 8px;
  background: #0e7c5a;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  text-decoration: none;
}

.not-found__back:hover {
  background: var(--el-color-primary-dark-2);
}
</style>
