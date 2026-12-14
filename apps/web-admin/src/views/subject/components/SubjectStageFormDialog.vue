<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'
import { createSubjectStage, updateSubjectStage } from '@/api/subject'

/** 新增或编辑学科阶段（ADM-17、ADM-18）；只有阶段名，不能移到其他学科 */
const props = defineProps<{
  subjectId: number
  subjectName: string
  /** 编辑的阶段；为 null 时新增 */
  stage: { subjectStageId: number; name: string } | null
}>()
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ saved: [] }>()

const NAME_MAX_LENGTH = 64

const formRef = ref<FormInstance>()
const form = reactive({ name: '' })
const submitting = ref(false)
/** 后端返回的重名错误显示在名称输入框下 */
const nameError = ref('')
const isEdit = computed(() => props.stage !== null)

const rules: FormRules<typeof form> = {
  name: [
    { required: true, whitespace: true, message: '请输入阶段名称', trigger: 'blur' },
    { max: NAME_MAX_LENGTH, message: `阶段名称最多 ${NAME_MAX_LENGTH} 个字`, trigger: 'blur' },
  ],
}

watch(visible, (open) => {
  if (!open) return
  form.name = props.stage?.name ?? ''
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
    if (props.stage) {
      await updateSubjectStage(props.stage.subjectStageId, name)
    } else {
      await createSubjectStage(props.subjectId, name)
    }
    ElMessage.success(isEdit.value ? '阶段已保存' : '阶段已创建')
    visible.value = false
    emit('saved')
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'SUBJECT_STAGE_NAME_DUPLICATED') {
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
    :title="isEdit ? '编辑阶段' : '新增阶段'"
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
      <el-form-item label="所属学科">
        <span class="stage-form__subject">{{ subjectName }}</span>
      </el-form-item>
      <el-form-item label="阶段名称" prop="name" :error="nameError">
        <el-input
          v-model="form.name"
          :maxlength="NAME_MAX_LENGTH"
          show-word-limit
          placeholder="如：面向对象与集合"
        />
      </el-form-item>
      <p v-if="!isEdit" class="stage-form__hint">新阶段排在最后，保存后可拖动调整顺序</p>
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
.stage-form__subject {
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
}

.stage-form__hint {
  margin: 0;
  color: #8a9690;
  font-size: 13px;
  line-height: 20px;
}
</style>
