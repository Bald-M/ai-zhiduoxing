<script setup lang="ts">
import { IconShieldUser } from '@/icons'
</script>

<!-- 账号没有任何菜单权限时的落地页：沿用 A17 的视觉，放在主布局内，可从右上角退出登录 -->
<template>
  <div class="forbidden">
    <IconShieldUser class="forbidden__icon" :size="48" aria-hidden="true" />
    <h1 class="forbidden__title">暂无可访问的页面</h1>
    <p class="forbidden__desc">当前账号还没有分配菜单权限，请联系超级管理员分配角色</p>
  </div>
</template>

<style scoped>
.forbidden {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 480px;
}

.forbidden__icon {
  color: #0e7c5a;
}

.forbidden__title {
  margin: 16px 0 0;
  color: #14231e;
  font-size: 20px;
  font-weight: 600;
  line-height: 28px;
}

.forbidden__desc {
  margin: 8px 0 0;
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}
</style>
