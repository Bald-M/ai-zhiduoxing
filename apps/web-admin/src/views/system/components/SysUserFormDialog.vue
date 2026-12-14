<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'
import { SUPER_ADMIN_ROLE_CODE } from '@/api/role'
import {
  PASSWORD_PATTERN,
  USERNAME_PATTERN,
  createSysUser,
  fetchRoleOptions,
  fetchSysUser,
  updateSysUser,
  type RoleOption,
  type SysUserStatus,
} from '@/api/sysUser'

/** A13a 新增 / 编辑系统用户（ADM-69、ADM-70）；编辑时状态在列表中启停，不在弹窗里改 */
const props = defineProps<{
  /** 编辑的用户 ID；为 null 时新增 */
  userId: number | null
  /** 当前操作人是否超级管理员：只有超级管理员能授予 / 取消超级管理员角色 */
  operatorIsSuperAdmin: boolean
}>()
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ saved: [] }>()

const REAL_NAME_MAX_LENGTH = 32

interface FormModel {
  username: string
  realName: string
  password: string
  roleIds: number[]
  enabled: boolean
}

const formRef = ref<FormInstance>()
const form = reactive<FormModel>({
  username: '',
  realName: '',
  password: '',
  roleIds: [],
  enabled: true,
})
const roleOptions = ref<RoleOption[]>([])
const loading = ref(false)
const loadFailed = ref(false)
const submitting = ref(false)
/** 后端返回的账号重复错误显示在账号输入框下 */
const usernameError = ref('')
const isEdit = computed(() => props.userId !== null)

const rules: FormRules<FormModel> = {
  username: [
    { required: true, message: '请输入登录账号', trigger: 'blur' },
    {
      pattern: USERNAME_PATTERN,
      message: '登录账号为 4–32 位字母、数字或下划线',
      trigger: 'blur',
    },
  ],
  realName: [
    { required: true, whitespace: true, message: '请输入姓名', trigger: 'blur' },
    {
      max: REAL_NAME_MAX_LENGTH,
      message: `姓名最多 ${REAL_NAME_MAX_LENGTH} 个字`,
      trigger: 'blur',
    },
  ],
  password: [
    { required: true, message: '请设置初始密码', trigger: 'blur' },
    {
      pattern: PASSWORD_PATTERN,
      message: '密码为 8–64 位，且必须同时包含字母和数字',
      trigger: 'blur',
    },
  ],
  roleIds: [{ type: 'array', required: true, message: '请至少选择一个角色', trigger: 'change' }],
}

function isSuperAdminOption(role: RoleOption) {
  return role.code === SUPER_ADMIN_ROLE_CODE
}

/** 非超级管理员不能勾选或取消"超级管理员" */
function isRoleLocked(role: RoleOption) {
  return isSuperAdminOption(role) && !props.operatorIsSuperAdmin
}

/** 原型 A13a：自定义角色在说明前标"自定义" */
function roleDescription(role: RoleOption) {
  const description = role.description ?? ''
  if (role.code === null) return description ? `自定义 · ${description}` : '自定义'
  return description
}

/** 每次打开递增；只采用最后一次打开时发出的请求结果，避免快速切换用户时填入上一个用户的数据 */
let loadSeq = 0

function resetForm() {
  form.username = ''
  form.realName = ''
  form.password = ''
  form.roleIds = []
  form.enabled = true
}

async function load() {
  const seq = ++loadSeq
  loading.value = true
  loadFailed.value = false
  try {
    const [options, detail] = await Promise.all([
      fetchRoleOptions(),
      props.userId === null ? Promise.resolve(null) : fetchSysUser(props.userId),
    ])
    if (seq !== loadSeq) return
    roleOptions.value = options
    form.username = detail?.username ?? ''
    form.realName = detail?.realName ?? ''
    form.roleIds = detail?.roleIds ?? []
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(visible, (open) => {
  if (!open) {
    // 关闭后作废进行中的请求
    loadSeq++
    return
  }
  resetForm()
  usernameError.value = ''
  formRef.value?.clearValidate()
  load()
})

watch(
  () => form.username,
  () => {
    usernameError.value = ''
  },
)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  const base = {
    username: form.username.trim(),
    realName: form.realName.trim(),
    roleIds: form.roleIds,
  }
  try {
    if (props.userId !== null) {
      await updateSysUser(props.userId, base)
    } else {
      const status: SysUserStatus = form.enabled ? 'ENABLED' : 'DISABLED'
      await createSysUser({ ...base, password: form.password, status })
    }
    ElMessage.success(isEdit.value ? '用户已保存' : '用户已创建，请将初始密码线下告知本人')
    visible.value = false
    emit('saved')
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'SYS_USER_USERNAME_DUPLICATED') {
      usernameError.value = apiError.message
    } else if (apiError.code !== 'UNAUTHENTICATED') {
      ElMessage.error(apiError.message)
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="isEdit ? '编辑系统用户' : '新增系统用户'"
    width="520px"
    class="sys-user-dialog"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <div v-if="loadFailed" class="sys-user-dialog__state">
      <p>用户信息加载失败</p>
      <el-button @click="load">重新加载</el-button>
    </div>
    <el-form
      v-else
      ref="formRef"
      v-loading="loading"
      :model="form"
      :rules="rules"
      label-position="top"
      hide-required-asterisk
      @submit.prevent="submit"
    >
      <div class="sys-user-dialog__row">
        <el-form-item label="登录账号" prop="username" :error="usernameError">
          <el-input v-model="form.username" :maxlength="32" placeholder="字母、数字或下划线" />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input
            v-model="form.realName"
            :maxlength="REAL_NAME_MAX_LENGTH"
            placeholder="如：刘洋"
          />
        </el-form-item>
      </div>
      <el-form-item v-if="!isEdit" label="初始密码" prop="password">
        <el-input
          v-model="form.password"
          type="password"
          show-password
          :maxlength="64"
          autocomplete="new-password"
          placeholder="8–64 位，同时包含字母和数字，创建后线下告知本人"
        />
      </el-form-item>
      <el-form-item prop="roleIds" class="sys-user-dialog__roles-item">
        <template #label>
          <span class="sys-user-dialog__roles-label">
            <span>角色（可多选）</span>
            <span class="sys-user-dialog__count">已选 {{ form.roleIds.length }} 个</span>
          </span>
        </template>
        <el-checkbox-group v-model="form.roleIds" class="role-picker">
          <el-checkbox
            v-for="role in roleOptions"
            :key="role.roleId"
            :value="role.roleId"
            :disabled="isRoleLocked(role)"
            class="role-picker__item"
            :class="{ 'is-checked': form.roleIds.includes(role.roleId) }"
          >
            <span class="role-picker__name">{{ role.name }}</span>
            <span class="role-picker__desc">
              {{ isRoleLocked(role) ? '仅超级管理员可授予或取消' : roleDescription(role) }}
            </span>
          </el-checkbox>
        </el-checkbox-group>
      </el-form-item>
      <div v-if="!isEdit" class="sys-user-dialog__switch">
        <span>启用账号</span>
        <el-switch v-model="form.enabled" aria-label="启用账号" />
      </div>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button
        type="primary"
        :loading="submitting"
        :disabled="loading || loadFailed"
        @click="submit"
      >
        {{ isEdit ? '保存' : '创建' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.sys-user-dialog__row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.sys-user-dialog__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 32px 0;
  color: #5c6a64;
}

.sys-user-dialog__state p {
  margin: 0;
}

.sys-user-dialog__roles-item :deep(.el-form-item__label) {
  width: 100%;
  padding-right: 0;
}

.sys-user-dialog__roles-label {
  display: flex;
  flex: 1;
  justify-content: space-between;
}

.sys-user-dialog__count {
  color: #8a9690;
  font-size: 13px;
}

.role-picker {
  display: flex;
  flex-direction: column;
  width: 100%;
  padding: 4px 0;
  border: 1px solid #e6ebe8;
  border-radius: 8px;
}

.role-picker__item {
  height: 44px;
  margin-right: 0;
  padding: 0 14px;
}

/* 原型 A13a 的勾选框为 18px：与角色管理矩阵一致，整体放大 Element Plus 的 14px 勾选框 */
.role-picker__item :deep(.el-checkbox__inner) {
  border-color: #b4beb9;
  transform: scale(1.2857);
}

.role-picker__item :deep(.el-checkbox__input.is-checked .el-checkbox__inner) {
  border-color: var(--el-color-primary);
}

.role-picker__item.is-checked {
  background: #f3f8f5;
}

.role-picker__item :deep(.el-checkbox__label) {
  display: flex;
  align-items: center;
  gap: 24px;
  min-width: 0;
}

.role-picker__name {
  width: 80px;
  flex-shrink: 0;
  margin-left: 4px;
  color: #14231e;
  font-size: 15px;
}

.is-checked .role-picker__name {
  font-weight: 600;
}

.role-picker__desc {
  overflow: hidden;
  color: #5c6a64;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sys-user-dialog__switch {
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #3a4843;
  font-size: 14px;
}
</style>

<style>
/* 弹窗由 Element Plus 渲染到 body，标题栏和底栏的分隔线（原型 A13a）只能用非 scoped 样式 */
.sys-user-dialog .el-dialog__header {
  margin: 0 calc(-1 * var(--el-dialog-padding-primary));
  padding: 0 var(--el-dialog-padding-primary) 16px;
  border-bottom: 1px solid #eef1ef;
}

.sys-user-dialog .el-dialog__body {
  padding-top: 20px;
}

.sys-user-dialog .el-dialog__footer {
  margin: 0 calc(-1 * var(--el-dialog-padding-primary));
  padding: 16px var(--el-dialog-padding-primary) 0;
  border-top: 1px solid #eef1ef;
}
</style>
