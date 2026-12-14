<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'
import { createSubject, updateSubject } from '@/api/subject'

/** 新增或编辑学科（ADM-11、ADM-12）；编辑只改名称，启停在列表开关上操作 */
const props = defineProps<{
  /** 编辑的学科；为 null 时新增 */
  subject: { subjectId: number; name: string } | null
}>()
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ saved: [subjectId: number] }>()

const NAME_MAX_LENGTH = 32

interface SubjectForm {
  name: string
  enabled: boolean
}

const formRef = ref<FormInstance>()
const form = reactive<SubjectForm>({ name: '', enabled: true })
const submitting = ref(false)
/** 后端返回的重名错误显示在名称输入框下 */
const nameError = ref('')
const isEdit = computed(() => props.subject !== null)

const rules: FormRules<SubjectForm> = {
  name: [
    { required: true, whitespace: true, message: '请输入学科名称', trigger: 'blur' },
    { max: NAME_MAX_LENGTH, message: `学科名称最多 ${NAME_MAX_LENGTH} 个字`, trigger: 'blur' },
  ],
}

watch(visible, (open) => {
  if (!open) return
  form.name = props.subject?.name ?? ''
  form.enabled = true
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
  const name = form.name.trim()
  try {
    let subjectId: number
    if (props.subject) {
      await updateSubject(props.subject.subjectId, name)
      subjectId = props.subject.subjectId
    } else {
      subjectId = (await createSubject({ name, status: form.enabled ? 'ENABLED' : 'DISABLED' }))
        .subjectId
    }
    ElMessage.success(isEdit.value ? '学科已保存' : '学科已创建')
    visible.value = false
    emit('saved', subjectId)
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'SUBJECT_NAME_DUPLICATED') {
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
    :title="isEdit ? '编辑学科' : '新增学科'"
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
      <el-form-item label="学科名称" prop="name" :error="nameError">
        <el-input
          v-model="form.name"
          :maxlength="NAME_MAX_LENGTH"
          show-word-limit
          placeholder="如：Java、大模型"
        />
      </el-form-item>
      <el-form-item v-if="!isEdit" label="启用">
        <div class="subject-form__status">
          <el-switch v-model="form.enabled" aria-label="启用学科" />
          <span class="subject-form__hint">停用的学科在学员前台不可见</span>
        </div>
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

<style scoped>
.subject-form__status {
  display: flex;
  align-items: center;
  gap: 12px;
}

.subject-form__hint {
  color: #8a9690;
  font-size: 13px;
  line-height: 20px;
}
</style>
