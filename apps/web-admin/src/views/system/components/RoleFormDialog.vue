<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'
import { createRole, updateRole, type RoleForm } from '@/api/role'

/** 新增或编辑角色的名称与说明（ADM-77、ADM-78）；权限在矩阵中配置 */
const props = defineProps<{
  /** 编辑的角色；为 null 时新增 */
  role: { roleId: number; name: string; description: string | null } | null
}>()
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ saved: [roleId: number] }>()

const NAME_MAX_LENGTH = 32
const DESCRIPTION_MAX_LENGTH = 200

const formRef = ref<FormInstance>()
const form = reactive<RoleForm>({ name: '', description: '' })
const submitting = ref(false)
/** 后端返回的重名错误显示在名称输入框下 */
const nameError = ref('')
const isEdit = computed(() => props.role !== null)

const rules: FormRules<RoleForm> = {
  name: [
    { required: true, whitespace: true, message: '请输入角色名称', trigger: 'blur' },
    { max: NAME_MAX_LENGTH, message: `角色名称最多 ${NAME_MAX_LENGTH} 个字`, trigger: 'blur' },
  ],
  description: [
    {
      max: DESCRIPTION_MAX_LENGTH,
      message: `说明最多 ${DESCRIPTION_MAX_LENGTH} 个字`,
      trigger: 'blur',
    },
  ],
}

watch(visible, (open) => {
  if (!open) return
  form.name = props.role?.name ?? ''
  form.description = props.role?.description ?? ''
  nameError.value = ''
  formRef.value?.clearValidate()
})

watch(
  () => form.name,
  () => {
    nameError.value = ''
  },
)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  const payload = { name: form.name.trim(), description: form.description.trim() }
  try {
    let roleId: number
    if (props.role) {
      await updateRole(props.role.roleId, payload)
      roleId = props.role.roleId
    } else {
      roleId = (await createRole(payload)).roleId
    }
    ElMessage.success(isEdit.value ? '角色已保存' : '角色已创建，请为它配置权限')
    visible.value = false
    emit('saved', roleId)
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'ROLE_NAME_DUPLICATED') {
      nameError.value = apiError.message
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
    :title="isEdit ? '编辑角色' : '新增角色'"
    width="480px"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.prevent="submit"
    >
      <el-form-item label="角色名称" prop="name" :error="nameError">
        <el-input
          v-model="form.name"
          :maxlength="NAME_MAX_LENGTH"
          show-word-limit
          placeholder="如：数据查看"
        />
      </el-form-item>
      <el-form-item label="说明" prop="description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          :maxlength="DESCRIPTION_MAX_LENGTH"
          show-word-limit
          placeholder="简要说明这个角色负责什么（选填）"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="submit">
        {{ isEdit ? '保存' : '创建' }}
      </el-button>
    </template>
  </el-dialog>
</template>
