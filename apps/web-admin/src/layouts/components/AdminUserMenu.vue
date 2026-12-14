<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { IconLogOut } from '@/icons'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const router = useRouter()

// 登录接口未接入前没有用户信息，显示"未登录"
const displayName = computed(() => session.profile?.name ?? '未登录')
const roleText = computed(() => session.profile?.roleNames.join('、') ?? '')
const avatarText = computed(() => displayName.value.charAt(0))

function logout() {
  // M2 接入后先调用 ADM-02 吊销令牌，再清本地状态
  session.clear()
  router.push({ name: 'login' })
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
