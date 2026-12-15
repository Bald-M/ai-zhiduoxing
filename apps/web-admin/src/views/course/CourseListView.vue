<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  deleteCourse,
  downloadCourseImportTemplate,
  fetchCourses,
  fetchSubjectOptions,
  reorderCourses,
  updateCourseStatus,
  type CourseListItem,
  type CourseStatus,
  type SubjectOption,
} from '@/api/course'
import { IconGripVertical, IconPlus, IconSearch } from '@/icons'
import { useSessionStore } from '@/stores/session'
import CourseImportDialog from './components/CourseImportDialog.vue'

/** A04 课程库（API 设计 ADM-21、ADM-25–27、ADM-91、ADM-92） */
const router = useRouter()
const session = useSessionStore()

const PAGE_SIZE = 8
/** 排序模式一次加载整个阶段（ADM-26 要求提交该阶段全部课程 ID） */
const SORT_MODE_PAGE_SIZE = 100

const canCreate = computed(() => session.hasPermission('course:create'))
const canUpdate = computed(() => session.hasPermission('course:update'))
const canToggle = computed(() => session.hasPermission('course:toggle'))
const canDelete = computed(() => session.hasPermission('course:delete'))
const canImport = computed(() => session.hasPermission('course:import'))
const hasRowActions = computed(() => canUpdate.value || canToggle.value || canDelete.value)

const subjects = ref<SubjectOption[]>([])
const keyword = ref('')
const subjectId = ref<number | undefined>()
const subjectStageId = ref<number | undefined>()
const status = ref<CourseStatus | undefined>()

const courses = ref<CourseListItem[]>([])
const total = ref(0)
const allCount = ref<number | null>(null)
const page = ref(1)
const loading = ref(true)
const loadFailed = ref(false)
const pendingCourseId = ref<number | null>(null)
const importVisible = ref(false)
const downloading = ref(false)

const stageOptions = computed(
  () => subjects.value.find((subject) => subject.subjectId === subjectId.value)?.stages ?? [],
)

/** 只有筛选到某一阶段、且没有关键词和状态筛选时才能拖动排序（API 设计 5.4 实现确认 4） */
const sortMode = computed(
  () => subjectStageId.value !== undefined && !keyword.value.trim() && !status.value,
)
/** 阶段课程超过一次可加载的上限时无法提交全部 ID，不提供拖动 */
const stageFullyLoaded = computed(() => courses.value.length === total.value)
const canSort = computed(
  () => sortMode.value && canUpdate.value && courses.value.length > 1 && stageFullyLoaded.value,
)
const isFiltered = computed(
  () => !!keyword.value.trim() || subjectId.value !== undefined || !!status.value,
)

/** 分页说明中的筛选范围，如"（大模型）" */
const scopeLabel = computed(() => {
  const subject = subjects.value.find((item) => item.subjectId === subjectId.value)
  if (!subject) return ''
  const stage = stageOptions.value.find((item) => item.subjectStageId === subjectStageId.value)
  return stage ? `（${subject.name} · 第 ${stage.stageNo} 阶段）` : `（${subject.name}）`
})

function stageLabel(course: CourseListItem) {
  return `${course.stage.subjectName} · 第 ${course.stage.stageNo} 阶段`
}

/** 只采用最后一次请求的结果：快速切换筛选或翻页时，先发出的请求可能后返回 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  loading.value = true
  loadFailed.value = false
  try {
    const result = await fetchCourses({
      keyword: keyword.value.trim() || undefined,
      subjectId: subjectId.value,
      subjectStageId: subjectStageId.value,
      status: status.value,
      page: sortMode.value ? 1 : page.value,
      pageSize: sortMode.value ? SORT_MODE_PAGE_SIZE : PAGE_SIZE,
    })
    if (seq !== loadSeq) return
    // 删除后当前页可能已空：退回上一页
    if (result.items.length === 0 && page.value > 1 && !sortMode.value) {
      page.value -= 1
      return load()
    }
    courses.value = result.items
    total.value = result.total
    allCount.value = result.summary?.allCount ?? null
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

async function loadSubjects() {
  try {
    subjects.value = await fetchSubjectOptions()
  } catch {
    // 下拉加载失败不影响列表，按全部学科展示
  }
}

function reload() {
  page.value = 1
  load()
}

let keywordTimer: ReturnType<typeof setTimeout> | undefined
watch(keyword, () => {
  clearTimeout(keywordTimer)
  keywordTimer = setTimeout(reload, 300)
})

function onSubjectChange() {
  subjectStageId.value = undefined
  reload()
}

function changePage(next: number) {
  page.value = next
  load()
}

function openCreate() {
  router.push({ name: 'course-create' })
}

function openEdit(course: CourseListItem) {
  router.push({ name: 'course-edit', params: { courseId: course.courseId } })
}

async function toggleStatus(course: CourseListItem) {
  const disabling = course.status === 'ENABLED'
  if (disabling) {
    const confirmed = await ElMessageBox.confirm(
      `停用后学员在前台看不到"${course.name}"，引用它的学习路线也不再展示这门课；学员已有的学习记录会保留。确定停用吗？`,
      '停用课程',
      { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
    )
      .then(() => true)
      .catch(() => false)
    if (!confirmed) return
  }
  pendingCourseId.value = course.courseId
  try {
    await updateCourseStatus(course.courseId, disabling ? 'DISABLED' : 'ENABLED')
    ElMessage.success(disabling ? '课程已停用' : '课程已启用')
    await load()
  } catch {
    // 错误已由请求封装提示
  } finally {
    pendingCourseId.value = null
  }
}

async function removeCourse(course: CourseListItem) {
  const confirmed = await ElMessageBox.confirm(
    `删除后不可恢复，课程下的 ${course.lessonCount} 个课时会一并删除。确定删除"${course.name}"吗？`,
    '删除课程',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  pendingCourseId.value = course.courseId
  let rejectedMessage = ''
  try {
    await deleteCourse(course.courseId)
    ElMessage.success('课程已删除')
    allCount.value = allCount.value === null ? null : allCount.value - 1
    await load()
  } catch (error) {
    const apiError = error as ApiError
    if (
      apiError.code === 'COURSE_REFERENCED_BY_ROUTE' ||
      apiError.code === 'COURSE_HAS_LEARNING_RECORDS'
    ) {
      rejectedMessage = apiError.message
    } else if (apiError.code !== 'UNAUTHENTICATED') {
      ElMessage.error(apiError.message)
      // 课程可能已被他人删除，以服务器数据为准
      await load()
    }
  } finally {
    pendingCourseId.value = null
  }
  if (rejectedMessage) {
    await ElMessageBox.alert(rejectedMessage + '。', '无法删除课程', {
      type: 'warning',
      confirmButtonText: '知道了',
    }).catch(() => undefined)
    await load()
  }
}

async function downloadTemplate() {
  downloading.value = true
  try {
    const { blob, fileName } = await downloadCourseImportTemplate()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName ?? '课程导入模板.xlsx'
    link.click()
    URL.revokeObjectURL(url)
  } catch {
    // 错误已由请求封装提示
  } finally {
    downloading.value = false
  }
}

/* ---------- 阶段内拖动排序 ---------- */
const draggingId = ref<number | null>(null)
let orderBeforeDrag: number[] = []
const savingOrder = ref(false)

function onDragStart(event: DragEvent, course: CourseListItem) {
  if (!event.dataTransfer) return
  draggingId.value = course.courseId
  orderBeforeDrag = courses.value.map((item) => item.courseId)
  event.dataTransfer.effectAllowed = 'move'
  event.dataTransfer.setData('text/plain', String(course.courseId))
  const row = (event.target as HTMLElement).closest('.course-table__row')
  if (row) event.dataTransfer.setDragImage(row, 24, 30)
}

/** 拖过其他课程时即时调整本地顺序，松手后统一保存 */
function onDragOver(event: DragEvent, target: CourseListItem) {
  if (draggingId.value === null) return
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  if (draggingId.value === target.courseId) return
  const list = courses.value
  const from = list.findIndex((item) => item.courseId === draggingId.value)
  const to = list.findIndex((item) => item.courseId === target.courseId)
  if (from < 0 || to < 0) return
  const [moved] = list.splice(from, 1)
  list.splice(to, 0, moved!)
}

function onTableDragOver(event: DragEvent) {
  if (draggingId.value === null) return
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
}

/** 按 Esc 取消或在表格外松手时恢复原顺序，不保存 */
async function onDragEnd(event: DragEvent) {
  if (draggingId.value === null) return
  draggingId.value = null
  if (event.dataTransfer?.dropEffect === 'none') {
    const position = new Map(orderBeforeDrag.map((id, index) => [id, index]))
    courses.value.sort((a, b) => position.get(a.courseId)! - position.get(b.courseId)!)
    return
  }
  const ids = courses.value.map((item) => item.courseId)
  if (ids.every((id, index) => id === orderBeforeDrag[index])) return
  savingOrder.value = true
  try {
    await reorderCourses(subjectStageId.value!, ids)
    ElMessage.success('课程顺序已保存')
  } catch {
    // 错误已由请求封装提示；保存失败（含数据已被他人修改）时以服务器顺序为准
  } finally {
    savingOrder.value = false
    await load()
  }
}

onMounted(() => {
  loadSubjects()
  load()
})
</script>

<template>
  <div class="course-page">
    <header class="course-page__header">
      <div class="course-page__heading">
        <h1 class="course-page__title">课程库</h1>
        <span class="course-page__desc">
          <template v-if="allCount !== null">共 {{ allCount }} 门课程 · </template>
          被学习路线引用的课程不能删除，只能停用
        </span>
      </div>
      <div class="course-page__actions">
        <template v-if="canImport">
          <el-button
            class="course-page__secondary"
            :loading="downloading"
            @click="downloadTemplate"
          >
            下载模板
          </el-button>
          <el-button class="course-page__secondary" @click="importVisible = true">
            批量导入
          </el-button>
        </template>
        <el-button v-if="canCreate" type="primary" class="course-page__create" @click="openCreate">
          <IconPlus :size="16" aria-hidden="true" />
          <span>新增课程</span>
        </el-button>
      </div>
    </header>

    <section class="course-card">
      <div class="course-filters">
        <el-input
          v-model="keyword"
          class="course-filters__search"
          placeholder="搜索课程名称"
          clearable
          maxlength="100"
          aria-label="搜索课程名称"
        >
          <template #prefix><IconSearch :size="16" aria-hidden="true" /></template>
        </el-input>
        <el-select
          v-model="subjectId"
          class="course-filters__select"
          placeholder="全部学科"
          clearable
          aria-label="按学科筛选"
          @change="onSubjectChange"
        >
          <template #prefix>学科：</template>
          <el-option
            v-for="subject in subjects"
            :key="subject.subjectId"
            :label="subject.status === 'DISABLED' ? `${subject.name}（已停用）` : subject.name"
            :value="subject.subjectId"
          />
        </el-select>
        <el-select
          v-model="subjectStageId"
          class="course-filters__select"
          :placeholder="subjectId === undefined ? '先选择学科' : '全部阶段'"
          :disabled="subjectId === undefined"
          clearable
          aria-label="按学科阶段筛选"
          @change="reload"
        >
          <el-option
            v-for="stage in stageOptions"
            :key="stage.subjectStageId"
            :label="`第 ${stage.stageNo} 阶段 · ${stage.name}`"
            :value="stage.subjectStageId"
          />
        </el-select>
        <el-select
          v-model="status"
          class="course-filters__status"
          placeholder="全部状态"
          clearable
          aria-label="按状态筛选"
          @change="reload"
        >
          <el-option label="启用" value="ENABLED" />
          <el-option label="停用" value="DISABLED" />
        </el-select>
      </div>

      <div v-if="loadFailed" class="course-page__state">
        <p class="course-page__state-text">课程加载失败</p>
        <el-button @click="load">重新加载</el-button>
      </div>

      <div v-else-if="!loading && courses.length === 0" class="course-page__state">
        <el-empty :image-size="80" :description="isFiltered ? '没有符合条件的课程' : '还没有课程'">
          <el-button v-if="!isFiltered && canCreate" type="primary" @click="openCreate">
            新增课程
          </el-button>
        </el-empty>
      </div>

      <div
        v-else
        v-loading="loading || savingOrder"
        class="course-table"
        :class="{ 'is-readonly': !hasRowActions }"
        role="table"
        aria-label="课程列表"
        @dragover="onTableDragOver"
        @drop.prevent
      >
        <div class="course-table__head" role="row">
          <span role="columnheader"></span>
          <span role="columnheader">课程</span>
          <span role="columnheader">学科阶段</span>
          <span role="columnheader" class="is-number">课时</span>
          <span role="columnheader">被路线引用</span>
          <span role="columnheader">状态</span>
          <span v-if="hasRowActions" role="columnheader" class="is-action">操作</span>
        </div>
        <div
          v-for="course in courses"
          :key="course.courseId"
          class="course-table__row"
          :class="{
            'is-dragging': course.courseId === draggingId,
            'is-disabled': course.status === 'DISABLED',
          }"
          role="row"
          @dragover.prevent="onDragOver($event, course)"
          @drop.prevent
        >
          <span class="course-table__handle-cell" role="cell">
            <span
              v-if="canSort"
              class="course-table__handle"
              draggable="true"
              :aria-label="`拖动调整「${course.name}」的顺序`"
              @dragstart="onDragStart($event, course)"
              @dragend="onDragEnd"
            >
              <IconGripVertical :size="16" aria-hidden="true" />
            </span>
          </span>
          <span class="course-cell" role="cell">
            <span class="course-cell__name" :title="course.name">{{ course.name }}</span>
            <span v-if="course.description" class="course-cell__desc" :title="course.description">
              {{ course.description }}
            </span>
          </span>
          <span role="cell" class="course-table__stage">{{ stageLabel(course) }}</span>
          <span role="cell" class="is-number course-table__strong">{{ course.lessonCount }}</span>
          <span role="cell" class="course-table__muted">
            {{
              course.referencedRouteCount > 0 ? `${course.referencedRouteCount} 条路线` : '未被引用'
            }}
          </span>
          <span role="cell">
            <span class="status" :class="course.status === 'ENABLED' ? 'is-enabled' : 'is-off'">
              {{ course.status === 'ENABLED' ? '启用' : '停用' }}
            </span>
          </span>
          <span v-if="hasRowActions" role="cell" class="is-action">
            <el-button v-if="canUpdate" link type="primary" @click="openEdit(course)">
              编辑
            </el-button>
            <el-button
              v-if="canToggle"
              link
              type="primary"
              :disabled="pendingCourseId === course.courseId"
              @click="toggleStatus(course)"
            >
              {{ course.status === 'ENABLED' ? '停用' : '启用' }}
            </el-button>
            <template v-if="canDelete">
              <el-tooltip
                v-if="course.referencedRouteCount > 0"
                :content="`被 ${course.referencedRouteCount} 条学习路线引用，不能删除，只能停用`"
                placement="top"
              >
                <span class="course-table__delete-disabled" tabindex="0">删除</span>
              </el-tooltip>
              <el-button
                v-else
                link
                type="danger"
                :disabled="pendingCourseId === course.courseId"
                @click="removeCourse(course)"
              >
                删除
              </el-button>
            </template>
          </span>
        </div>
      </div>

      <footer v-if="!loadFailed && courses.length > 0" class="course-page__footer">
        <span v-if="sortMode" class="course-page__footer-text">
          共 {{ total }} 门{{ scopeLabel }}
          <template v-if="canSort"> · 拖动左侧手柄调整顺序</template>
        </span>
        <span v-else class="course-page__footer-text">
          共 {{ total }} 门{{ scopeLabel }}，每页 {{ PAGE_SIZE }} 门
          <template v-if="canUpdate"> · 选择学科阶段后可拖动排序</template>
        </span>
        <el-pagination
          v-if="!sortMode && total > PAGE_SIZE"
          layout="prev, pager, next"
          :total="total"
          :page-size="PAGE_SIZE"
          :current-page="page"
          @current-change="changePage"
        />
      </footer>
    </section>

    <CourseImportDialog v-model="importVisible" @imported="reload" />
  </div>
</template>

<style scoped>
.course-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.course-page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.course-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
  min-width: 0;
}

.course-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
  white-space: nowrap;
}

.course-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.course-page__actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}

.course-page__actions .el-button {
  height: 36px;
  margin: 0;
  border-radius: 8px;
  font-weight: 600;
}

.course-page__create {
  padding: 0 16px;
}

.course-page__create :deep(> span) {
  gap: 6px;
}

.course-card {
  box-sizing: border-box;
  padding: 16px 20px;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.course-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.course-filters__search {
  width: 280px;
}

.course-filters__select {
  width: 160px;
}

.course-filters__status {
  width: 140px;
}

.course-filters :deep(.el-input__wrapper),
.course-filters :deep(.el-select__wrapper) {
  min-height: 36px;
  border-radius: 8px;
}

.course-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
  border-radius: 8px;
  background: #f6f8f7;
}

.course-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.course-table {
  min-height: 160px;
  overflow-x: auto;
  --course-columns: 24px minmax(200px, 1fr) 168px 56px 104px 80px 140px;
}

.course-table.is-readonly {
  --course-columns: 24px minmax(200px, 1fr) 168px 56px 104px 80px;
}

.course-table__head,
.course-table__row {
  display: grid;
  /* 窄屏时表格横向滚动，课程名列不被挤没 */
  min-width: min-content;
  grid-template-columns: var(--course-columns);
  align-items: center;
  column-gap: 16px;
  padding: 0 12px;
}

.course-table__head {
  height: 40px;
  border-radius: 8px;
  background: #f6f8f7;
  color: #5c6a64;
  font-size: 13px;
}

.course-table__row {
  min-height: 60px;
  border-bottom: 1px solid #eef1ef;
  color: #14231e;
  font-size: 14px;
}

.course-table__row:last-child {
  border-bottom: none;
}

.course-table__row.is-dragging {
  opacity: 0.5;
}

.course-table__handle-cell {
  display: flex;
  justify-content: center;
}

.course-table__handle {
  display: flex;
  color: #b4beb9;
  cursor: grab;
}

.course-table__handle:hover {
  color: #5c6a64;
}

.course-cell {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 10px 0;
}

.course-cell__name,
.course-cell__desc {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.course-cell__name {
  font-weight: 600;
  line-height: 20px;
}

.course-cell__desc {
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}

.course-table__stage {
  color: #3d4b45;
  white-space: nowrap;
}

.course-table__strong {
  font-weight: 600;
}

.course-table__muted {
  color: #3d4b45;
}

.course-table__row.is-disabled .course-cell__name,
.course-table__row.is-disabled .course-table__stage,
.course-table__row.is-disabled .course-table__strong,
.course-table__row.is-disabled .course-table__muted {
  color: #8a9690;
}

.is-number {
  text-align: right;
  font-variant-numeric: tabular-nums;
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

.course-table__delete-disabled {
  /* 与链接按钮同宽，操作列各行对齐 */
  padding: 0 3px;
  color: #c4ccc8;
  font-size: 14px;
  font-weight: 600;
  cursor: not-allowed;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.status::before {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  content: '';
}

.status.is-enabled::before {
  background: #0e7c5a;
}

.status.is-off {
  color: #8a9690;
}

.status.is-off::before {
  background: #b4beb9;
}

.course-page__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-top: 16px;
}

.course-page__footer-text {
  color: #5c6a64;
  font-size: 13px;
}
</style>
