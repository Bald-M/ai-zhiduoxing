<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  createCourse,
  createLesson,
  deleteLesson,
  fetchCourse,
  fetchSubjectOptions,
  reorderLessons,
  updateCourse,
  updateCourseStatus,
  updateLesson,
  type CourseDetail,
  type LessonItem,
  type SubjectOption,
} from '@/api/course'
import { IconArrowLeft, IconGripVertical, IconInfo, IconPlus } from '@/icons'
import { useSessionStore } from '@/stores/session'
import { parseBilibiliVideo, VIDEO_INPUT_MAX_LENGTH, VIDEO_INVALID_MESSAGE } from './bilibiliVideo'

/** A05 编辑课程 / A05b 新增课程（API 设计 ADM-22–25、ADM-28–31） */
const route = useRoute()
const router = useRouter()
const session = useSessionStore()

const NAME_MAX_LENGTH = 100
const DESCRIPTION_MAX_LENGTH = 500

const canUpdate = computed(() => session.hasPermission('course:update'))
const canToggle = computed(() => session.hasPermission('course:toggle'))

const courseId = computed(() => {
  const raw = route.params.courseId
  return typeof raw === 'string' ? Number(raw) : null
})
const isEdit = computed(() => courseId.value !== null)

const subjects = ref<SubjectOption[]>([])
const course = ref<CourseDetail | null>(null)
const loading = ref(false)
/** 加载失败的提示；为空表示加载成功 */
const loadError = ref('')

/* ---------- 课程基本信息 ---------- */
interface BasicForm {
  subjectStageId: number | undefined
  name: string
  description: string
  enabled: boolean
}

const formRef = ref<FormInstance>()
const form = reactive<BasicForm>({
  subjectStageId: undefined,
  name: '',
  description: '',
  enabled: true,
})
const saving = ref(false)
const togglingStatus = ref(false)
/** 后端返回的字段错误显示在对应输入框下 */
const fieldErrors = reactive<Record<string, string>>({})

const rules: FormRules<BasicForm> = {
  subjectStageId: [{ required: true, message: '请选择所属学科阶段', trigger: 'change' }],
  name: [
    { required: true, whitespace: true, message: '请输入课程名称', trigger: 'blur' },
    { max: NAME_MAX_LENGTH, message: `课程名称最多 ${NAME_MAX_LENGTH} 个字`, trigger: 'blur' },
  ],
  description: [
    {
      max: DESCRIPTION_MAX_LENGTH,
      message: `课程简介最多 ${DESCRIPTION_MAX_LENGTH} 个字`,
      trigger: 'blur',
    },
  ],
}

watch(
  () => [form.name, form.subjectStageId, form.description],
  () => {
    for (const key of Object.keys(fieldErrors)) delete fieldErrors[key]
  },
)

const stageChanged = computed(
  () => course.value !== null && form.subjectStageId !== course.value.stage.subjectStageId,
)

const stageChangeNote = computed(() => {
  const routeCount = course.value?.referencedRoutes.length ?? 0
  return routeCount > 0
    ? `更换阶段后，课程会排到新阶段的最后，并影响引用它的 ${routeCount} 条学习路线的面试范围`
    : '更换阶段后，课程会排到新阶段的最后'
})

function fillForm(detail: CourseDetail | null) {
  form.subjectStageId = detail?.stage.subjectStageId
  form.name = detail?.name ?? ''
  form.description = detail?.description ?? ''
  form.enabled = detail ? detail.status === 'ENABLED' : true
  formRef.value?.clearValidate()
}

/** 只采用最后一次请求的结果：新增保存后跳到编辑页时会重新加载 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  cancelLessonEdit()
  if (courseId.value === null) {
    course.value = null
    loadError.value = ''
    fillForm(null)
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const detail = await fetchCourse(courseId.value)
    if (seq !== loadSeq) return
    course.value = detail
    fillForm(detail)
  } catch (error) {
    if (seq !== loadSeq) return
    const apiError = error as ApiError
    loadError.value = apiError.code === 'NOT_FOUND' ? '课程不存在或已被删除' : '课程加载失败'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

async function loadSubjects() {
  try {
    subjects.value = await fetchSubjectOptions()
  } catch {
    ElMessage.error('学科阶段加载失败，请刷新页面重试')
  }
}

function goBack() {
  router.push({ name: 'courses' })
}

async function confirm(message: string, title: string, confirmText: string) {
  return ElMessageBox.confirm(message, title, {
    type: 'warning',
    confirmButtonText: confirmText,
    cancelButtonText: '取消',
  })
    .then(() => true)
    .catch(() => false)
}

function applyFieldErrors(apiError: ApiError) {
  if (apiError.code === 'COURSE_NAME_DUPLICATED') {
    fieldErrors.name = apiError.message
    return true
  }
  const withField = apiError.errors.filter((item) => item.field)
  for (const item of withField) fieldErrors[item.field!] = item.message
  return withField.length > 0
}

async function saveBasic() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  const payload = {
    subjectStageId: form.subjectStageId!,
    name: form.name.trim(),
    description: form.description.trim(),
  }
  const current = course.value
  if (
    current &&
    stageChanged.value &&
    current.referencedRoutes.length > 0 &&
    !(await confirm(
      `这门课被 ${current.referencedRoutes.length} 条学习路线引用。更换阶段后课程会排到新阶段的最后，会影响这 ${current.referencedRoutes.length} 条路线的面试范围（按课程所在阶段计算）。确定更换吗？`,
      '更换学科阶段',
      '更换并保存',
    ))
  ) {
    return
  }
  saving.value = true
  try {
    if (current) {
      const { affectedRouteCount } = await updateCourse(current.courseId, payload)
      if (affectedRouteCount > 0) {
        ElMessageBox.alert(
          `课程已保存。更换阶段影响了 ${affectedRouteCount} 条学习路线的面试范围。`,
          '课程已保存',
          { type: 'info', confirmButtonText: '知道了' },
        ).catch(() => undefined)
      } else {
        ElMessage.success('课程已保存')
      }
      await load()
    } else {
      const { courseId: newId } = await createCourse({
        ...payload,
        status: form.enabled ? 'ENABLED' : 'DISABLED',
      })
      ElMessage.success('课程已创建，可以继续添加课时')
      await router.replace({ name: 'course-edit', params: { courseId: newId } })
    }
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code !== 'UNAUTHENTICATED' && !applyFieldErrors(apiError)) {
      ElMessage.error(apiError.message)
    }
  } finally {
    saving.value = false
  }
}

/** 编辑页的启用开关直接调 ADM-25；停用前二次确认 */
async function beforeToggle() {
  const current = course.value
  if (!current) return true
  const disabling = form.enabled
  if (
    disabling &&
    !(await confirm(
      `停用后学员在前台看不到"${current.name}"，引用它的学习路线也不再展示这门课；学员已有的学习记录会保留。确定停用吗？`,
      '停用课程',
      '停用',
    ))
  ) {
    return false
  }
  togglingStatus.value = true
  try {
    await updateCourseStatus(current.courseId, disabling ? 'DISABLED' : 'ENABLED')
    current.status = disabling ? 'DISABLED' : 'ENABLED'
    ElMessage.success(disabling ? '课程已停用' : '课程已启用')
    return true
  } catch {
    return false
  } finally {
    togglingStatus.value = false
  }
}

/* ---------- 课时行内编辑 ---------- */
interface LessonDraft {
  name: string
  video: string
  pageNo: number | undefined
}

/** 正在编辑的课时：'new' 为新增行 */
const editingLessonId = ref<number | 'new' | null>(null)
const lessonDraft = reactive<LessonDraft>({ name: '', video: '', pageNo: undefined })
const lessonErrors = reactive<{ name: string; video: string; pageNo: string }>({
  name: '',
  video: '',
  pageNo: '',
})
const savingLesson = ref(false)
const deletingLessonId = ref<number | null>(null)

const lessons = computed(() => course.value?.lessons ?? [])
const parsedVideo = computed(() => parseBilibiliVideo(lessonDraft.video))

/** 视频输入框即时校验：输入后就提示，不等提交 */
const videoHint = computed(() => {
  if (lessonErrors.video) return { error: true, text: lessonErrors.video }
  if (!lessonDraft.video.trim()) return null
  const parsed = parsedVideo.value
  if (!parsed) return { error: true, text: VIDEO_INVALID_MESSAGE }
  const pageNo = lessonDraft.pageNo ?? parsed.pageNo
  return { error: false, text: `已识别 ${parsed.bvid}${pageNo ? ` · 第 ${pageNo} P` : ''}` }
})

watch(
  () => lessonDraft.video,
  () => (lessonErrors.video = ''),
)
watch(
  () => lessonDraft.name,
  () => (lessonErrors.name = ''),
)
watch(
  () => lessonDraft.pageNo,
  () => (lessonErrors.pageNo = ''),
)

function startLessonEdit(lesson: LessonItem | null) {
  editingLessonId.value = lesson ? lesson.lessonId : 'new'
  lessonDraft.name = lesson?.name ?? ''
  // 填 BV 号而不是带 ?p= 的地址：清空分P时才能真正改回整个视频
  lessonDraft.video = lesson ? lesson.video.bvid : ''
  lessonDraft.pageNo = lesson?.video.pageNo ?? undefined
  lessonErrors.name = ''
  lessonErrors.video = ''
  lessonErrors.pageNo = ''
}

function cancelLessonEdit() {
  editingLessonId.value = null
}

function videoText(lesson: LessonItem) {
  return lesson.video.pageNo ? `${lesson.video.bvid} · P${lesson.video.pageNo}` : lesson.video.bvid
}

async function saveLesson() {
  const name = lessonDraft.name.trim()
  lessonErrors.name = name ? '' : '请输入课时名称'
  if (name.length > NAME_MAX_LENGTH) lessonErrors.name = `课时名称最多 ${NAME_MAX_LENGTH} 个字`
  if (!lessonDraft.video.trim()) lessonErrors.video = '请填写 BV 号或 B 站视频地址'
  else if (!parsedVideo.value) lessonErrors.video = VIDEO_INVALID_MESSAGE
  if (lessonErrors.name || lessonErrors.video || !course.value) return
  const payload = {
    name,
    video: lessonDraft.video.trim(),
    pageNo: lessonDraft.pageNo ?? null,
  }
  savingLesson.value = true
  try {
    if (editingLessonId.value === 'new') {
      await createLesson(course.value.courseId, payload)
      ElMessage.success('课时已添加')
    } else {
      await updateLesson(editingLessonId.value!, payload)
      ElMessage.success('课时已保存')
    }
    editingLessonId.value = null
    await load()
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'LESSON_VIDEO_INVALID') {
      lessonErrors.video = apiError.message
    } else if (apiError.code === 'VALIDATION_FAILED' && apiError.errors.length > 0) {
      for (const item of apiError.errors) {
        if (item.field === 'name' || item.field === 'video' || item.field === 'pageNo') {
          lessonErrors[item.field] = item.message
        }
      }
    } else if (apiError.code !== 'UNAUTHENTICATED') {
      ElMessage.error(apiError.message)
      if (apiError.code === 'NOT_FOUND') await load()
    }
  } finally {
    savingLesson.value = false
  }
}

async function removeLesson(lesson: LessonItem) {
  if (!(await confirm(`删除后不可恢复，确定删除课时"${lesson.name}"吗？`, '删除课时', '删除'))) {
    return
  }
  deletingLessonId.value = lesson.lessonId
  let rejectedMessage = ''
  try {
    await deleteLesson(lesson.lessonId)
    ElMessage.success('课时已删除')
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'LESSON_HAS_LEARNING_RECORDS') rejectedMessage = apiError.message
    else if (apiError.code !== 'UNAUTHENTICATED') ElMessage.error(apiError.message)
  } finally {
    deletingLessonId.value = null
  }
  if (rejectedMessage) {
    await ElMessageBox.alert(rejectedMessage + '。', '无法删除课时', {
      type: 'warning',
      confirmButtonText: '知道了',
    }).catch(() => undefined)
  }
  await load()
}

/* ---------- 课时拖动排序：松手后立即保存（ADM-30） ---------- */
const canSortLessons = computed(
  () => canUpdate.value && lessons.value.length > 1 && editingLessonId.value === null,
)
const draggingId = ref<number | null>(null)
let orderBeforeDrag: number[] = []
const savingOrder = ref(false)

function onDragStart(event: DragEvent, lesson: LessonItem) {
  if (!event.dataTransfer) return
  draggingId.value = lesson.lessonId
  orderBeforeDrag = lessons.value.map((item) => item.lessonId)
  event.dataTransfer.effectAllowed = 'move'
  event.dataTransfer.setData('text/plain', String(lesson.lessonId))
  const row = (event.target as HTMLElement).closest('.lesson-table__row')
  if (row) event.dataTransfer.setDragImage(row, 24, 26)
}

function onDragOver(event: DragEvent, target: LessonItem) {
  if (draggingId.value === null || !course.value) return
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  if (draggingId.value === target.lessonId) return
  const list = course.value.lessons
  const from = list.findIndex((item) => item.lessonId === draggingId.value)
  const to = list.findIndex((item) => item.lessonId === target.lessonId)
  if (from < 0 || to < 0) return
  const [moved] = list.splice(from, 1)
  list.splice(to, 0, moved!)
}

function onTableDragOver(event: DragEvent) {
  if (draggingId.value === null) return
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
}

async function onDragEnd(event: DragEvent) {
  if (draggingId.value === null || !course.value) return
  draggingId.value = null
  if (event.dataTransfer?.dropEffect === 'none') {
    const position = new Map(orderBeforeDrag.map((id, index) => [id, index]))
    course.value.lessons.sort((a, b) => position.get(a.lessonId)! - position.get(b.lessonId)!)
    return
  }
  const ids = course.value.lessons.map((item) => item.lessonId)
  if (ids.every((id, index) => id === orderBeforeDrag[index])) return
  savingOrder.value = true
  try {
    await reorderLessons(course.value.courseId, ids)
    ElMessage.success('课时顺序已保存')
  } catch {
    // 错误已由请求封装提示；以服务器顺序为准
  } finally {
    savingOrder.value = false
    await load()
  }
}

// 放在最后：load 用到上面声明的课时编辑状态
watch(courseId, load, { immediate: true })
loadSubjects()
</script>

<template>
  <div class="course-edit">
    <header class="course-edit__header">
      <div class="course-edit__heading">
        <el-button class="course-edit__back" text aria-label="返回课程库" @click="goBack">
          <IconArrowLeft :size="18" aria-hidden="true" />
        </el-button>
        <h1 class="course-edit__title">
          {{ isEdit ? (course?.name ?? '编辑课程') : '新增课程' }}
        </h1>
      </div>
      <div v-if="!loadError" class="course-edit__actions">
        <el-button @click="goBack">返回列表</el-button>
        <el-button type="primary" :loading="saving" :disabled="loading" @click="saveBasic">
          {{ isEdit ? '保存课程' : '创建课程' }}
        </el-button>
      </div>
    </header>

    <section v-if="loadError" class="course-card course-edit__state">
      <p class="course-edit__state-text">{{ loadError }}</p>
      <div class="course-edit__state-actions">
        <el-button @click="goBack">返回课程库</el-button>
        <el-button v-if="loadError === '课程加载失败'" type="primary" @click="load">
          重新加载
        </el-button>
      </div>
    </section>

    <div v-else v-loading="loading" class="course-edit__body">
      <section class="course-card course-basic">
        <h2 class="course-card__title">基本信息</h2>
        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          class="course-basic__form"
          @submit.prevent="saveBasic"
        >
          <el-form-item
            label="所属学科阶段"
            prop="subjectStageId"
            :error="fieldErrors.subjectStageId"
          >
            <el-select
              v-model="form.subjectStageId"
              placeholder="选择学科阶段"
              filterable
              class="course-basic__stage"
            >
              <el-option-group
                v-for="subject in subjects"
                :key="subject.subjectId"
                :label="subject.status === 'DISABLED' ? `${subject.name}（已停用）` : subject.name"
              >
                <el-option
                  v-for="stage in subject.stages"
                  :key="stage.subjectStageId"
                  :label="`${subject.name} · 第 ${stage.stageNo} 阶段 · ${stage.name}`"
                  :value="stage.subjectStageId"
                />
              </el-option-group>
            </el-select>
            <p v-if="stageChanged" class="course-basic__note">
              {{ stageChangeNote }}
            </p>
          </el-form-item>
          <el-form-item label="课程名称" prop="name" :error="fieldErrors.name">
            <el-input
              v-model="form.name"
              :maxlength="NAME_MAX_LENGTH"
              show-word-limit
              placeholder="全局唯一，如：Transformer 架构精讲"
            />
          </el-form-item>
          <el-form-item label="课程简介" prop="description" :error="fieldErrors.description">
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="3"
              :maxlength="DESCRIPTION_MAX_LENGTH"
              show-word-limit
              placeholder="选填，展示在学员前台的课程卡片上"
            />
          </el-form-item>
          <el-form-item label="启用">
            <div class="course-basic__status">
              <el-switch
                v-model="form.enabled"
                aria-label="启用课程"
                :loading="togglingStatus"
                :disabled="isEdit && !canToggle"
                :before-change="isEdit ? beforeToggle : undefined"
              />
              <span class="course-basic__hint">
                <template v-if="isEdit && !canToggle">没有启停权限，仅可查看</template>
                <template v-else-if="isEdit">开关立即生效，无需保存</template>
                <template v-else>停用的课程在学员前台不可见</template>
              </span>
            </div>
          </el-form-item>
        </el-form>
        <div v-if="course && course.referencedRoutes.length > 0" class="course-basic__routes">
          <IconInfo :size="14" aria-hidden="true" />
          <span>
            被 {{ course.referencedRoutes.length }} 条学习路线引用：{{
              course.referencedRoutes.map((item) => item.routeName).join('、')
            }}
          </span>
        </div>
      </section>

      <section class="course-card course-lessons">
        <div class="course-lessons__header">
          <div>
            <h2 class="course-card__title">课时</h2>
            <p class="course-lessons__desc">
              <template v-if="isEdit">
                共 {{ lessons.length }} 个 · 视频在 B 站播放，填 BV 号或浏览器地址栏中的视频地址
              </template>
              <template v-else>先创建课程，再添加课时</template>
            </p>
          </div>
          <el-button
            v-if="isEdit && canUpdate"
            :disabled="editingLessonId !== null"
            @click="startLessonEdit(null)"
          >
            <IconPlus :size="16" aria-hidden="true" />
            <span>添加课时</span>
          </el-button>
        </div>

        <div
          v-if="isEdit"
          v-loading="savingOrder"
          class="lesson-table"
          role="table"
          aria-label="课时列表"
          @dragover="onTableDragOver"
          @drop.prevent
        >
          <div class="lesson-table__head" role="row">
            <span role="columnheader"></span>
            <span role="columnheader">序号</span>
            <span role="columnheader">课时名称</span>
            <span role="columnheader">B 站视频</span>
            <span role="columnheader">分P</span>
            <span role="columnheader" class="is-action">操作</span>
          </div>

          <template v-for="(lesson, index) in lessons" :key="lesson.lessonId">
            <div
              v-if="editingLessonId === lesson.lessonId"
              class="lesson-table__row is-editing"
              role="row"
            >
              <span role="cell"></span>
              <span role="cell" class="lesson-table__no">{{ index + 1 }}</span>
              <span role="cell" class="lesson-edit__field">
                <el-input
                  v-model="lessonDraft.name"
                  :maxlength="NAME_MAX_LENGTH"
                  placeholder="课时名称"
                  aria-label="课时名称"
                  :class="{ 'is-error': lessonErrors.name }"
                />
                <span v-if="lessonErrors.name" class="lesson-edit__error">{{
                  lessonErrors.name
                }}</span>
              </span>
              <span role="cell" class="lesson-edit__field">
                <el-input
                  v-model="lessonDraft.video"
                  :maxlength="VIDEO_INPUT_MAX_LENGTH"
                  placeholder="BV 号或 B 站视频地址"
                  aria-label="B 站视频"
                  :class="{ 'is-error': videoHint?.error }"
                />
                <span
                  v-if="videoHint"
                  :class="videoHint.error ? 'lesson-edit__error' : 'lesson-edit__ok'"
                  >{{ videoHint.text }}</span
                >
              </span>
              <span role="cell" class="lesson-edit__field">
                <el-input-number
                  v-model="lessonDraft.pageNo"
                  :min="1"
                  :max="999999999"
                  :step="1"
                  step-strictly
                  :controls="false"
                  placeholder="选填"
                  aria-label="分P"
                  class="lesson-edit__page"
                />
                <span v-if="lessonErrors.pageNo" class="lesson-edit__error">{{
                  lessonErrors.pageNo
                }}</span>
              </span>
              <span role="cell" class="is-action">
                <el-button link type="primary" :loading="savingLesson" @click="saveLesson">
                  确定
                </el-button>
                <el-button link :disabled="savingLesson" @click="cancelLessonEdit">取消</el-button>
              </span>
            </div>
            <div
              v-else
              class="lesson-table__row"
              :class="{ 'is-dragging': lesson.lessonId === draggingId }"
              role="row"
              @dragover.prevent="onDragOver($event, lesson)"
              @drop.prevent
            >
              <span class="lesson-table__handle-cell" role="cell">
                <span
                  v-if="canSortLessons"
                  class="lesson-table__handle"
                  draggable="true"
                  :aria-label="`拖动调整「${lesson.name}」的顺序`"
                  @dragstart="onDragStart($event, lesson)"
                  @dragend="onDragEnd"
                >
                  <IconGripVertical :size="16" aria-hidden="true" />
                </span>
              </span>
              <span role="cell" class="lesson-table__no">{{ index + 1 }}</span>
              <span role="cell" class="lesson-table__name" :title="lesson.name">{{
                lesson.name
              }}</span>
              <span role="cell">
                <a
                  class="lesson-table__video"
                  :href="lesson.video.videoUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  >{{ videoText(lesson) }}</a
                >
              </span>
              <span role="cell" class="lesson-table__muted">{{ lesson.video.pageNo ?? '—' }}</span>
              <span role="cell" class="is-action">
                <template v-if="canUpdate">
                  <el-button
                    link
                    type="primary"
                    :disabled="editingLessonId !== null"
                    @click="startLessonEdit(lesson)"
                  >
                    编辑
                  </el-button>
                  <el-button
                    v-if="!lesson.hasLearningRecords"
                    link
                    type="danger"
                    :disabled="editingLessonId !== null"
                    :loading="deletingLessonId === lesson.lessonId"
                    @click="removeLesson(lesson)"
                  >
                    删除
                  </el-button>
                </template>
              </span>
            </div>
          </template>

          <div v-if="editingLessonId === 'new'" class="lesson-table__row is-editing" role="row">
            <span role="cell"></span>
            <span role="cell" class="lesson-table__no">{{ lessons.length + 1 }}</span>
            <span role="cell" class="lesson-edit__field">
              <el-input
                v-model="lessonDraft.name"
                :maxlength="NAME_MAX_LENGTH"
                placeholder="课时名称"
                aria-label="课时名称"
                :class="{ 'is-error': lessonErrors.name }"
              />
              <span v-if="lessonErrors.name" class="lesson-edit__error">{{
                lessonErrors.name
              }}</span>
            </span>
            <span role="cell" class="lesson-edit__field">
              <el-input
                v-model="lessonDraft.video"
                :maxlength="VIDEO_INPUT_MAX_LENGTH"
                placeholder="BV 号或 B 站视频地址"
                aria-label="B 站视频"
                :class="{ 'is-error': videoHint?.error }"
              />
              <span
                v-if="videoHint"
                :class="videoHint.error ? 'lesson-edit__error' : 'lesson-edit__ok'"
                >{{ videoHint.text }}</span
              >
            </span>
            <span role="cell" class="lesson-edit__field">
              <el-input-number
                v-model="lessonDraft.pageNo"
                :min="1"
                :max="999999999"
                :step="1"
                step-strictly
                :controls="false"
                placeholder="选填"
                aria-label="分P"
                class="lesson-edit__page"
              />
              <span v-if="lessonErrors.pageNo" class="lesson-edit__error">{{
                lessonErrors.pageNo
              }}</span>
            </span>
            <span role="cell" class="is-action">
              <el-button link type="primary" :loading="savingLesson" @click="saveLesson">
                确定
              </el-button>
              <el-button link :disabled="savingLesson" @click="cancelLessonEdit">取消</el-button>
            </span>
          </div>

          <div v-if="lessons.length === 0 && editingLessonId !== 'new'" class="lesson-table__empty">
            还没有课时{{ canUpdate ? '，点击右上角“添加课时”' : '' }}
          </div>
        </div>
        <div v-else class="lesson-table__empty is-placeholder">创建课程后即可在这里添加课时</div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.course-edit {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.course-edit__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.course-edit__heading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.course-edit__back {
  width: 36px;
  height: 36px;
  padding: 0;
  color: #3d4b45;
}

.course-edit__title {
  overflow: hidden;
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.course-edit__actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}

.course-edit__actions .el-button {
  height: 36px;
  margin: 0;
  border-radius: 8px;
  font-weight: 600;
}

.course-edit__body {
  display: grid;
  grid-template-columns: minmax(320px, 400px) minmax(0, 1fr);
  align-items: start;
  gap: 16px;
}

@media (max-width: 1100px) {
  .course-edit__body {
    grid-template-columns: minmax(0, 1fr);
  }
}

.course-card {
  box-sizing: border-box;
  padding: 20px 24px 24px;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.course-card__title {
  margin: 0 0 16px;
  color: #14231e;
  font-size: 16px;
  font-weight: 700;
  line-height: 24px;
}

.course-edit__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
}

.course-edit__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.course-edit__state-actions {
  display: flex;
  gap: 8px;
}

.course-basic__stage {
  width: 100%;
}

.course-basic__note {
  margin: 6px 0 0;
  color: #b45309;
  font-size: 12px;
  line-height: 18px;
}

.course-basic__status {
  display: flex;
  align-items: center;
  gap: 12px;
}

.course-basic__hint {
  color: #8a9690;
  font-size: 13px;
  line-height: 20px;
}

.course-basic__routes {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f6f8f7;
  color: #5c6a64;
  font-size: 12px;
  line-height: 18px;
}

.course-basic__routes svg {
  flex-shrink: 0;
  margin-top: 2px;
}

.course-lessons__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.course-lessons__header .course-card__title {
  margin-bottom: 2px;
}

.course-lessons__desc {
  margin: 0;
  color: #8a9690;
  font-size: 13px;
  line-height: 19px;
}

.course-lessons__header .el-button {
  height: 36px;
  border-radius: 8px;
  font-weight: 600;
}

.course-lessons__header .el-button :deep(> span) {
  gap: 6px;
}

.lesson-table {
  overflow-x: auto;
  --lesson-columns: 24px 40px minmax(120px, 1fr) minmax(180px, 1.3fr) 72px 112px;
}

.lesson-table__head,
.lesson-table__row {
  display: grid;
  min-width: min-content;
  grid-template-columns: var(--lesson-columns);
  align-items: center;
  column-gap: 12px;
  padding: 0 8px;
}

.lesson-table__head {
  height: 40px;
  border-radius: 8px;
  background: #f6f8f7;
  color: #5c6a64;
  font-size: 13px;
}

.lesson-table__row {
  min-height: 53px;
  border-bottom: 1px solid #eef1ef;
  color: #14231e;
  font-size: 14px;
}

.lesson-table__row.is-editing {
  align-items: start;
  padding-top: 10px;
  padding-bottom: 10px;
  background: #fafbfa;
}

.lesson-table__row.is-editing > [role='cell']:first-child,
.lesson-table__row.is-editing .lesson-table__no,
.lesson-table__row.is-editing .is-action {
  min-height: 32px;
  align-items: center;
}

.lesson-table__row.is-editing .lesson-table__no {
  line-height: 32px;
}

.lesson-table__row.is-dragging {
  opacity: 0.5;
}

.lesson-table__handle-cell {
  display: flex;
  justify-content: center;
}

.lesson-table__handle {
  display: flex;
  color: #b4beb9;
  cursor: grab;
}

.lesson-table__handle:hover {
  color: #5c6a64;
}

.lesson-table__no {
  color: #8a9690;
  font-variant-numeric: tabular-nums;
}

.lesson-table__name {
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lesson-table__video {
  color: #0e7c5a;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13px;
  text-decoration: none;
}

.lesson-table__video:hover {
  text-decoration: underline;
}

.lesson-table__muted {
  color: #8a9690;
}

.lesson-table__empty {
  padding: 32px 0;
  color: #8a9690;
  font-size: 14px;
  text-align: center;
}

.lesson-table__empty.is-placeholder {
  border-radius: 8px;
  background: #f6f8f7;
}

.lesson-edit__field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.lesson-edit__field .is-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}

.lesson-edit__page {
  width: 100%;
}

.lesson-edit__error,
.lesson-edit__ok {
  font-size: 12px;
  line-height: 16px;
  word-break: break-all;
}

.lesson-edit__error {
  color: var(--el-color-danger);
}

.lesson-edit__ok {
  color: #0e7c5a;
}

.is-action {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.is-action .el-button {
  margin: 0;
  font-weight: 600;
}
</style>
