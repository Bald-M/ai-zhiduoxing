<script setup lang="ts">
import type { ApiError, ErrorItem } from '@zhiduoxing/shared'
import { ElMessage, type UploadFile } from 'element-plus'
import { computed, ref, watch } from 'vue'
import { importCourses, type CourseImportResult } from '@/api/course'
import { IconCircleAlert, IconFileSpreadsheet, IconUpload } from '@/icons'

/** 课程 Excel 批量导入（ADM-92）：选择文件 → 上传 → 成功汇总或列出全部失败行 */
const visible = defineModel<boolean>({ required: true })
const emit = defineEmits<{ imported: [] }>()

const file = ref<File | null>(null)
const uploading = ref(false)
/** 文件级错误（格式、表头、大小、行数）显示在选择区下方 */
const fileError = ref('')
const result = ref<CourseImportResult | null>(null)
const failedRows = ref<ErrorItem[]>([])
const failedMessage = ref('')

const stage = computed(() => {
  if (result.value) return 'success'
  if (failedRows.value.length > 0) return 'failed'
  return 'select'
})

watch(visible, (open) => {
  if (open) reset()
})

const successText = computed(() =>
  result.value
    ? `新增 ${result.value.importedCourseCount} 门课程、${result.value.importedLessonCount} 个课时，已排在各自学科阶段的最后，状态为启用。`
    : '',
)

function reset() {
  file.value = null
  uploading.value = false
  fileError.value = ''
  result.value = null
  failedRows.value = []
  failedMessage.value = ''
}

/** 扩展名、大小等文件级校验交给后端：每次失败都需要记入操作日志（API 设计 2.10） */
function onFileChange(uploadFile: UploadFile) {
  fileError.value = ''
  file.value = uploadFile.raw ?? null
}

function formatSize(bytes: number) {
  return bytes < 1024 * 1024
    ? `${Math.ceil(bytes / 1024)} KB`
    : `${(bytes / 1024 / 1024).toFixed(1)} MB`
}

async function submit() {
  if (!file.value) return
  uploading.value = true
  fileError.value = ''
  try {
    result.value = await importCourses(file.value)
    ElMessage.success('导入成功')
    emit('imported')
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'IMPORT_ROWS_INVALID' && apiError.errors.length > 0) {
      failedMessage.value = apiError.message
      failedRows.value = apiError.errors
    } else if (apiError.code !== 'UNAUTHENTICATED') {
      fileError.value = apiError.message
    }
  } finally {
    uploading.value = false
  }
}

function retry() {
  reset()
}
</script>

<template>
  <el-dialog
    v-model="visible"
    title="批量导入课程"
    width="640px"
    :close-on-click-modal="false"
    :close-on-press-escape="!uploading"
    :show-close="!uploading"
    destroy-on-close
  >
    <template v-if="stage === 'select'">
      <ul class="import-rules">
        <li>使用“下载模板”中的表格填写，一行一个课时；课程名称相同的连续行合并为一门课程。</li>
        <li>
          学科、学科阶段须与系统中已有的名称完全一致，不会自动新建；课程名不能与已有课程重名。
        </li>
        <li>文件为 .xlsx，不超过 5 MB、1000 行；有任一行不通过时整份不导入。</li>
      </ul>
      <el-upload
        drag
        :auto-upload="false"
        :show-file-list="false"
        accept=".xlsx"
        :limit="1"
        :on-change="onFileChange"
        :on-exceed="(files: File[]) => onFileChange({ raw: files[0] } as UploadFile)"
        class="import-upload"
      >
        <div v-if="file" class="import-upload__file">
          <IconFileSpreadsheet :size="28" aria-hidden="true" />
          <span class="import-upload__name">{{ file.name }}</span>
          <span class="import-upload__meta"
            >{{ formatSize(file.size) }} · 点击或拖入可重新选择</span
          >
        </div>
        <div v-else class="import-upload__empty">
          <IconUpload :size="28" aria-hidden="true" />
          <span>将 .xlsx 文件拖到这里，或<em>点击选择</em></span>
        </div>
      </el-upload>
      <p v-if="fileError" class="import-error" role="alert">
        <IconCircleAlert :size="14" aria-hidden="true" />
        <span>{{ fileError }}</span>
      </p>
    </template>

    <div v-else-if="stage === 'success'" class="import-result">
      <p class="import-result__title">导入成功</p>
      <p class="import-result__text">{{ successText }}</p>
    </div>

    <template v-else>
      <p class="import-failed__summary" role="alert">
        <IconCircleAlert :size="16" aria-hidden="true" />
        <span>{{ failedMessage }}。请按下列原因修改文件后重新导入。</span>
      </p>
      <el-table :data="failedRows" max-height="320" class="import-failed__table">
        <el-table-column label="行号" width="88">
          <template #default="{ row }">第 {{ row.row }} 行</template>
        </el-table-column>
        <el-table-column label="原因" prop="message" />
      </el-table>
    </template>

    <template #footer>
      <template v-if="stage === 'select'">
        <el-button :disabled="uploading" @click="visible = false">取消</el-button>
        <el-button type="primary" :disabled="!file" :loading="uploading" @click="submit">
          开始导入
        </el-button>
      </template>
      <template v-else-if="stage === 'failed'">
        <el-button @click="visible = false">关闭</el-button>
        <el-button type="primary" @click="retry">重新选择文件</el-button>
      </template>
      <el-button v-else type="primary" @click="visible = false">完成</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.import-rules {
  margin: 0 0 16px;
  padding-left: 18px;
  color: #5c6a64;
  font-size: 13px;
  line-height: 22px;
}

.import-upload :deep(.el-upload-dragger) {
  padding: 28px 16px;
  border-radius: 8px;
}

.import-upload__empty,
.import-upload__file {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  color: #5c6a64;
  font-size: 14px;
}

.import-upload__empty em {
  color: #0e7c5a;
  font-style: normal;
}

.import-upload__file {
  color: #0e7c5a;
}

.import-upload__name {
  color: #14231e;
  font-weight: 600;
  word-break: break-all;
}

.import-upload__meta {
  color: #8a9690;
  font-size: 12px;
}

.import-error {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 12px 0 0;
  color: #c2410c;
  font-size: 13px;
}

.import-result {
  padding: 8px 0;
}

.import-result__title {
  margin: 0 0 8px;
  color: #0e7c5a;
  font-size: 16px;
  font-weight: 700;
}

.import-result__text {
  margin: 0;
  color: #3d4b45;
  font-size: 14px;
  line-height: 22px;
}

.import-failed__summary {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 0 0 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff4ed;
  color: #9a3412;
  font-size: 13px;
  line-height: 20px;
}

.import-failed__summary svg {
  flex-shrink: 0;
  margin-top: 2px;
}

.import-failed__table {
  --el-table-header-bg-color: #f6f8f7;
}
</style>
