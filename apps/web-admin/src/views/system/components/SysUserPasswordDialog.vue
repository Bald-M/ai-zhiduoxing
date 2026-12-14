<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { reactive, ref, watch } from 'vue'
import { PASSWORD_PATTERN, resetSysUserPassword } from '@/api/sysUser'

/** 重置系统用户密码（ADM-72）：由操作人设置新密码并线下告知，重置后该用户需重新登录 */
const props = defineProps<{
  user: { userId: number; realName: string; username: string } | null
}>()
const visible = defineModel<boolean>({ required: true })

interface FormModel {
  newPassword: string
  confirmPassword: string
}

const formRef = ref<FormInstance>()
const form = reactive<FormModel>({ newPassword: '', confirmPassword: '' })
const submitting = ref(false)

const rules: FormRules<FormModel> = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      pattern: PASSWORD_PATTERN,
      message: '密码为 8–64 位，且必须同时包含字母和数字',
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) =>
        value === form.newPassword ? callback() : callback(new Error('两次输入的密码不一致')),
      trigger: 'blur',
    },
  ],
}

watch(visible, (open) => {
  if (!open) return
  form.newPassword = ''
  form.confirmPassword = ''
  formRef.value?.clearValidate()
})

async function submit() {
  const user = props.user
  if (!user) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  const confirmed = await ElMessageBox.confirm(
    `重置后"${user.realName}"的所有登录会话将立即失效，需要用新密码重新登录。确定重置吗？`,
    '重置密码',
    { type: 'warning', confirmButtonText: '重置', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  submitting.value = true
  try {
    await resetSysUserPassword(user.userId, form.newPassword)
    ElMessage.success('密码已重置，请将新密码线下告知本人')
    visible.value = false
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code !== 'UNAUTHENTICATED') ElMessage.error(apiError.message)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="visible"
    title="重置密码"
    width="440px"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <p v-if="user" class="password-dialog__target">
      为 <strong>{{ user.realName }}</strong>（账号 {{ user.username }}）设置新密码
    </p>
    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.prevent="submit"
    >
      <el-form-item label="新密码" prop="newPassword">
        <el-input
          v-model="form.newPassword"
          type="password"
          show-password
          :maxlength="64"
          autocomplete="new-password"
          placeholder="8–64 位，同时包含字母和数字"
        />
      </el-form-item>
      <el-form-item label="确认新密码" prop="confirmPassword">
        <el-input
          v-model="form.confirmPassword"
          type="password"
          show-password
          :maxlength="64"
          autocomplete="new-password"
          placeholder="再次输入新密码"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">重置密码</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.password-dialog__target {
  margin: 0 0 16px;
  color: #5c6a64;
  font-size: 14px;
}

.password-dialog__target strong {
  color: #14231e;
}
</style>
