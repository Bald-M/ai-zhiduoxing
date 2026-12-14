<script setup lang="ts">
import { ApiError } from '@zhiduoxing/shared'
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref, useTemplateRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { login } from '@/api/auth'
import logoUrl from '@/assets/logo.png'
import { IconEye, IconEyeOff, IconLock, IconUser } from '@/icons'
import { useSessionStore } from '@/stores/session'

interface LoginForm {
  username: string
  password: string
}

/** 与后台登录账号规则一致（API 设计 2.7） */
const USERNAME_PATTERN = /^[A-Za-z0-9_]{4,32}$/

const route = useRoute()
const router = useRouter()
const session = useSessionStore()

const formRef = useTemplateRef<FormInstance>('loginForm')
const form = reactive<LoginForm>({ username: '', password: '' })
const passwordVisible = ref(false)
const submitting = ref(false)
const errorMessage = ref('')

const rules: FormRules<LoginForm> = {
  username: [
    { required: true, message: '请输入账号', trigger: 'blur' },
    { pattern: USERNAME_PATTERN, message: '账号为 4–32 位字母、数字或下划线', trigger: 'blur' },
  ],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

// 修改输入后收起上一次的登录失败提示
watch(form, () => {
  errorMessage.value = ''
})

/** 只接受站内路径，防止 redirect 参数把用户带到外部网站 */
function redirectTarget(): string {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && redirect.startsWith('/') && !/^\/[\/\\]/.test(redirect)) {
    return redirect
  }
  return '/'
}

async function submit() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  errorMessage.value = ''
  try {
    const result = await login({ username: form.username.trim(), password: form.password })
    session.signIn(result.token, result.user)
    await router.replace(redirectTarget())
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '登录失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <section class="login-brand">
      <div class="login-brand__logo">
        <img class="login-brand__star" :src="logoUrl" alt="" />
        <span class="login-brand__name">AI-智多星</span>
        <span class="login-brand__badge">管理后台</span>
      </div>
      <div class="login-brand__pitch">
        <h1 class="login-brand__title">把路线、课程和题库<br />维护在一处</h1>
        <p class="login-brand__desc">
          内容只录入一次，由学习路线引用复用；<br />学员活跃、刷题正确率和 AI 用量都在数据看板里。
        </p>
      </div>
      <p class="login-brand__note">仅限机构内部人员使用</p>
    </section>

    <section class="login-panel">
      <div class="login-card">
        <div class="login-card__heading">
          <h2 class="login-card__title">登录管理后台</h2>
          <p class="login-card__subtitle">使用超级管理员为你创建的后台账号</p>
        </div>

        <el-form
          ref="loginForm"
          class="login-form"
          :model="form"
          :rules="rules"
          label-position="top"
          hide-required-asterisk
          @submit.prevent="submit"
        >
          <el-form-item label="账号" prop="username">
            <el-input v-model="form.username" placeholder="请输入账号" autocomplete="username">
              <template #prefix><IconUser :size="18" aria-hidden="true" /></template>
            </el-input>
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              :type="passwordVisible ? 'text' : 'password'"
              placeholder="请输入密码"
              autocomplete="current-password"
            >
              <template #prefix><IconLock :size="18" aria-hidden="true" /></template>
              <template #suffix>
                <button
                  type="button"
                  class="login-form__eye"
                  :aria-label="passwordVisible ? '隐藏密码' : '显示密码'"
                  @click="passwordVisible = !passwordVisible"
                >
                  <IconEye v-if="passwordVisible" :size="18" aria-hidden="true" />
                  <IconEyeOff v-else :size="18" aria-hidden="true" />
                </button>
              </template>
            </el-input>
          </el-form-item>
          <el-alert
            v-if="errorMessage"
            class="login-form__error"
            :title="errorMessage"
            type="error"
            :closable="false"
            show-icon
          />
          <el-button
            class="login-form__submit"
            type="primary"
            native-type="submit"
            :loading="submitting"
          >
            {{ submitting ? '登录中…' : '登录' }}
          </el-button>
        </el-form>

        <p class="login-card__hint">忘记密码请联系超级管理员重置</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: flex;
  min-height: 100vh;
  background: var(--zdx-page-background);
}

.login-brand {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  justify-content: space-between;
  box-sizing: border-box;
  width: 560px;
  padding: 56px 64px;
  background: #14231e;
}

.login-brand__logo {
  display: flex;
  align-items: center;
  gap: 10px;
}

.login-brand__star {
  width: 32px;
  height: 32px;
}

.login-brand__name {
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  line-height: 28px;
}

.login-brand__badge {
  padding: 2px 8px;
  border-radius: 4px;
  background: #0e7c5a;
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  line-height: 18px;
}

.login-brand__pitch {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.login-brand__title {
  margin: 0;
  color: #fff;
  font-size: 36px;
  font-weight: 700;
  line-height: 1.2;
}

.login-brand__desc {
  margin: 0;
  color: #a9b8b1;
  font-size: 15px;
  line-height: 1.2;
}

.login-brand__note {
  margin: 0;
  color: #6f827a;
  font-size: 13px;
}

.login-panel {
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.login-card {
  display: flex;
  flex-direction: column;
  gap: 24px;
  box-sizing: border-box;
  width: 400px;
  padding: 40px;
  border: 1px solid #dce2de;
  border-radius: 12px;
  background: #fff;
}

.login-card__heading {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.login-card__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 34px;
}

.login-card__subtitle {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.login-form :deep(.el-input) {
  --el-input-height: 44px;
  --el-input-border-radius: 8px;
  --el-input-border-color: #c9d2cd;
  --el-input-icon-color: #8a9690;
}

.login-form :deep(.el-form-item) {
  margin-bottom: 24px;
}

.login-form :deep(.el-form-item__label) {
  margin-bottom: 8px;
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.login-form :deep(.el-input__prefix-inner) {
  color: #8a9690;
}

.login-form__eye {
  display: flex;
  padding: 0;
  border: none;
  background: transparent;
  color: #8a9690;
  cursor: pointer;
}

.login-form__error {
  margin-bottom: 16px;
}

.login-form__submit {
  width: 100%;
  height: 44px;
  border-radius: 8px;
  font-size: 15px;
  font-weight: 600;
}

.login-card__hint {
  margin: 0;
  color: #8a9690;
  font-size: 13px;
  text-align: center;
}

/* 窄屏隐藏品牌区，只保留登录卡片 */
@media (max-width: 960px) {
  .login-brand {
    display: none;
  }
}
</style>
