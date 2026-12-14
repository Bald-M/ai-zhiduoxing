<script setup lang="ts">
import { ElMessageBox } from 'element-plus'
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { logout as logoutApi } from '@/api/auth'
import { IconLogOut } from '@/icons'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const router = useRouter()

const displayName = computed(() => session.user?.realName ?? '')
const roleText = computed(() => session.user?.roles.map((role) => role.name).join('、') ?? '')
const avatarText = computed(() => displayName.value.charAt(0))

async function logout() {
  const confirmed = await ElMessageBox.confirm('确定要退出登录吗？', '退出登录', {
    type: 'warning',
    confirmButtonText: '退出登录',
    cancelButtonText: '取消',
  })
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  try {
    await logoutApi()
  } catch {
    // 吊销失败（如令牌已过期）也照常清除本地登录态
  } finally {
    session.clear()
    await router.replace({ name: 'login' })
  }
}
</script>

<template>
  <div class="user-menu">
    <div class="user-menu__current">
      <span class="user-menu__avatar" aria-hidden="true">{{ avatarText }}</span>
      <span class="user-menu__name">
        {{ displayName }}<template v-if="roleText"> · {{ roleText }}</template>
      </span>
    </div>
    <button type="button" class="user-menu__logout" @click="logout">
      <IconLogOut :size="16" aria-hidden="true" />
      退出登录
    </button>
  </div>
</template>

<style scoped>
.user-menu {
  display: flex;
  align-items: center;
  gap: 16px;
}

.user-menu__current {
  display: flex;
  align-items: center;
  gap: 8px;
}

.user-menu__avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: #0e7c5a1f;
  color: #0e7c5a;
  font-size: 14px;
  font-weight: 600;
}

.user-menu__name {
  color: #3a4843;
  font-size: 14px;
  line-height: 20px;
  white-space: nowrap;
}

.user-menu__logout {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: #5c6a64;
  font: inherit;
  font-size: 14px;
  cursor: pointer;
}

.user-menu__logout:hover {
  background: #14231e0a;
}
</style>
