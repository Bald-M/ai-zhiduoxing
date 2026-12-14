<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, type RouteLocationRaw } from 'vue-router'
import { findMenuEntry } from '@/router/menu'

interface Crumb {
  title: string
  to?: RouteLocationRaw
}

const route = useRoute()

/**
 * 列表页显示"分组 / 页面"；子页面显示"父页面 / 子页面"，父页面可点击返回（原型 A02–A16）。
 */
const crumbs = computed<Crumb[]>(() => {
  const title = route.meta.title ?? ''
  const entry = route.meta.menu ? findMenuEntry(route.meta.menu) : null
  if (!entry) return [{ title }]
  if (route.name === entry.item.routeName) return [{ title: entry.group.title }, { title }]
  return [{ title: entry.item.title, to: { name: entry.item.routeName } }, { title }]
})
</script>

<template>
  <nav class="admin-breadcrumb" aria-label="面包屑">
    <template v-for="(crumb, index) in crumbs" :key="index">
      <span v-if="index > 0" class="admin-breadcrumb__separator" aria-hidden="true">/</span>
      <span
        v-if="index === crumbs.length - 1"
        class="admin-breadcrumb__current"
        aria-current="page"
      >
        {{ crumb.title }}
      </span>
      <RouterLink v-else-if="crumb.to" class="admin-breadcrumb__link" :to="crumb.to">
        {{ crumb.title }}
      </RouterLink>
      <span v-else class="admin-breadcrumb__parent">{{ crumb.title }}</span>
    </template>
  </nav>
</template>

<style scoped>
.admin-breadcrumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  line-height: 20px;
  white-space: nowrap;
}

.admin-breadcrumb__parent,
.admin-breadcrumb__link {
  color: #8a9690;
}

.admin-breadcrumb__link {
  text-decoration: none;
}

.admin-breadcrumb__link:hover {
  opacity: 0.7;
}

.admin-breadcrumb__separator {
  color: #c9d2cd;
}

.admin-breadcrumb__current {
  color: #14231e;
  font-weight: 600;
}
</style>
