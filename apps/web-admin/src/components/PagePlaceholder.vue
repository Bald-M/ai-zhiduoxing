<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

/** 业务页面开发前的占位：只显示当前路由的页面标题 */
const route = useRoute()
const title = computed(() => route.meta.title ?? '')
</script>

<template>
  <h1 class="page-placeholder">{{ title }}</h1>
</template>

<style scoped>
.page-placeholder {
  margin: 0;
  color: var(--el-text-color-primary);
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
}
</style>
