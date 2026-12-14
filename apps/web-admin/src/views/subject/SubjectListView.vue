<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import {
  deleteSubject,
  fetchSubjects,
  reorderSubjects,
  updateSubjectStatus,
  type SubjectListItem,
} from '@/api/subject'
import { IconGripVertical, IconPencil, IconPlus, IconTrash } from '@/icons'
import { useSessionStore } from '@/stores/session'
import SubjectFormDialog from './components/SubjectFormDialog.vue'

/** A03 学科管理：左侧学科列表（拖动排序、启停），右侧当前学科及其阶段（API 设计 ADM-10–15） */
const session = useSessionStore()

const subjects = ref<SubjectListItem[]>([])
const loading = ref(true)
const loadFailed = ref(false)
const selectedSubjectId = ref<number | null>(null)
const togglingId = ref<number | null>(null)

/** 拖动中的学科，以及拖动开始时的顺序（用于判断是否需要保存） */
const draggingId = ref<number | null>(null)
let orderBeforeDrag: number[] = []
const savingOrder = ref(false)

const dialogVisible = ref(false)
const editingSubject = ref<SubjectListItem | null>(null)

const canCreate = computed(() => session.hasPermission('subject:create'))
const canUpdate = computed(() => session.hasPermission('subject:update'))
const canToggle = computed(() => session.hasPermission('subject:toggle'))
const canDelete = computed(() => session.hasPermission('subject:delete'))
/** 只有一个学科时无需排序 */
const canSort = computed(() => canUpdate.value && subjects.value.length > 1)

const selectedSubject = computed(
  () => subjects.value.find((subject) => subject.subjectId === selectedSubjectId.value) ?? null,
)

function subjectMeta(subject: SubjectListItem) {
  return `${subject.stageCount} 个阶段 · ${subject.courseCount} 门课程`
}

/** 只采用最后一次加载的结果，避免较早的请求晚到时覆盖新数据 */
let loadSeq = 0

async function loadSubjects(preferredSubjectId?: number) {
  const seq = ++loadSeq
  loading.value = true
  loadFailed.value = false
  try {
    const list = await fetchSubjects()
    if (seq !== loadSeq) return
    subjects.value = list
    const keep = list.find(
      (subject) => subject.subjectId === (preferredSubjectId ?? selectedSubjectId.value),
    )
    selectedSubjectId.value = (keep ?? list[0])?.subjectId ?? null
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function confirmAction(message: string, title: string, confirmText: string) {
  return ElMessageBox.confirm(message, title, {
    type: 'warning',
    confirmButtonText: confirmText,
    cancelButtonText: '取消',
  })
    .then(() => true)
    .catch(() => false)
}

/** 停用需二次确认，启用直接执行；开关状态由接口结果决定，所以始终返回 false 交由本函数更新 */
async function toggleStatus(subject: SubjectListItem) {
  const disable = subject.status === 'ENABLED'
  if (
    disable &&
    !(await confirmAction(
      `停用后"${subject.name}"及其下阶段、课程、题目在学员前台不可见，学员已有的学习和练习记录会保留。确定停用吗？`,
      '停用学科',
      '停用',
    ))
  ) {
    return false
  }
  togglingId.value = subject.subjectId
  try {
    const status = disable ? 'DISABLED' : 'ENABLED'
    await updateSubjectStatus(subject.subjectId, status)
    subject.status = status
    ElMessage.success(disable ? '学科已停用' : '学科已启用')
  } catch {
    // 错误已由请求封装提示
  } finally {
    togglingId.value = null
  }
  return false
}

function onDragStart(event: DragEvent, subject: SubjectListItem) {
  if (!event.dataTransfer) return
  draggingId.value = subject.subjectId
  orderBeforeDrag = subjects.value.map((item) => item.subjectId)
  event.dataTransfer.effectAllowed = 'move'
  event.dataTransfer.setData('text/plain', String(subject.subjectId))
  // 从手柄拖动时以整张学科卡片作为拖动影像
  const card = (event.target as HTMLElement).closest('.subject-list__item')
  if (card) event.dataTransfer.setDragImage(card, 24, 30)
}

/** 拖过其他学科时即时调整本地顺序，松手后统一保存 */
function onDragOver(event: DragEvent, target: SubjectListItem) {
  if (draggingId.value === null) return
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  if (draggingId.value === target.subjectId) return
  const list = subjects.value
  const from = list.findIndex((item) => item.subjectId === draggingId.value)
  const to = list.findIndex((item) => item.subjectId === target.subjectId)
  if (from < 0 || to < 0) return
  const [moved] = list.splice(from, 1)
  list.splice(to, 0, moved!)
}

/** 整张列表卡片都可放下，卡片间隙松手也算有效拖动 */
function onListDragOver(event: DragEvent) {
  if (draggingId.value === null) return
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
}

/** 按 Esc 取消或在列表外松手（dropEffect 为 none）时恢复原顺序，不保存 */
async function onDragEnd(event: DragEvent) {
  if (draggingId.value === null) return
  draggingId.value = null
  if (event.dataTransfer?.dropEffect === 'none') {
    const position = new Map(orderBeforeDrag.map((id, index) => [id, index]))
    subjects.value.sort((a, b) => position.get(a.subjectId)! - position.get(b.subjectId)!)
    return
  }
  const ids = subjects.value.map((item) => item.subjectId)
  if (ids.every((id, index) => id === orderBeforeDrag[index])) return
  savingOrder.value = true
  try {
    await reorderSubjects(ids)
    ElMessage.success('学科顺序已保存')
  } catch {
    // 保存失败（含数据已被他人修改）时以服务器顺序为准
    await loadSubjects()
  } finally {
    savingOrder.value = false
  }
}

function openCreate() {
  editingSubject.value = null
  dialogVisible.value = true
}

function openEdit() {
  editingSubject.value = selectedSubject.value
  dialogVisible.value = true
}

async function removeSubject() {
  const subject = selectedSubject.value
  if (!subject) return
  const confirmed = await confirmAction(
    `删除后不可恢复，确定删除学科"${subject.name}"吗？`,
    '删除学科',
    '删除',
  )
  if (!confirmed) return
  try {
    await deleteSubject(subject.subjectId)
    ElMessage.success('学科已删除')
    selectedSubjectId.value = null
    await loadSubjects()
  } catch {
    // 学科下还有阶段等错误已由请求封装提示
  }
}

onMounted(() => loadSubjects())
</script>

<template>
  <div class="subject-page">
    <header class="subject-page__header">
      <div class="subject-page__heading">
        <h1 class="subject-page__title">学科管理</h1>
        <span class="subject-page__desc">
          <template v-if="!loadFailed && !loading">共 {{ subjects.length }} 个学科 · </template>
          停用后前台不可见，已有学员记录保留
        </span>
      </div>
      <el-button v-if="canCreate" type="primary" class="subject-page__create" @click="openCreate">
        <IconPlus :size="16" aria-hidden="true" />
        <span>新增学科</span>
      </el-button>
    </header>

    <div v-if="loadFailed" class="subject-card subject-page__state">
      <p class="subject-page__state-text">学科列表加载失败</p>
      <el-button @click="loadSubjects()">重新加载</el-button>
    </div>

    <div v-else-if="!loading && subjects.length === 0" class="subject-card subject-page__state">
      <el-empty description="还没有学科">
        <el-button v-if="canCreate" type="primary" @click="openCreate">新增学科</el-button>
      </el-empty>
    </div>

    <div v-else v-loading="loading && subjects.length === 0" class="subject-page__body">
      <nav
        v-loading="savingOrder"
        class="subject-card subject-list"
        aria-label="学科列表"
        @dragover="onListDragOver"
        @drop.prevent
      >
        <div class="subject-list__header">
          <h2 class="subject-list__title">学科</h2>
          <span v-if="canSort" class="subject-list__hint">拖动左侧手柄调整顺序</span>
        </div>
        <div
          v-for="subject in subjects"
          :key="subject.subjectId"
          class="subject-list__item"
          :class="{
            'is-active': subject.subjectId === selectedSubjectId,
            'is-dragging': subject.subjectId === draggingId,
          }"
          role="button"
          tabindex="0"
          :aria-current="subject.subjectId === selectedSubjectId ? 'true' : undefined"
          @click="selectedSubjectId = subject.subjectId"
          @keydown.enter.self="selectedSubjectId = subject.subjectId"
          @dragover.prevent="onDragOver($event, subject)"
          @drop.prevent
        >
          <span
            v-if="canSort"
            class="subject-list__handle"
            draggable="true"
            :aria-label="`拖动调整「${subject.name}」的顺序`"
            @click.stop
            @dragstart="onDragStart($event, subject)"
            @dragend="onDragEnd"
          >
            <IconGripVertical :size="16" aria-hidden="true" />
          </span>
          <span class="subject-list__text">
            <span class="subject-list__name">{{ subject.name }}</span>
            <span class="subject-list__meta">{{ subjectMeta(subject) }}</span>
          </span>
          <span v-if="canToggle" class="subject-list__switch" @click.stop>
            <el-switch
              :model-value="subject.status === 'ENABLED'"
              :loading="togglingId === subject.subjectId"
              :before-change="() => toggleStatus(subject)"
              :aria-label="`${subject.name}：${subject.status === 'ENABLED' ? '已启用' : '已停用'}`"
            />
          </span>
          <span
            v-else
            class="subject-status"
            :class="subject.status === 'ENABLED' ? 'is-enabled' : 'is-disabled'"
          >
            {{ subject.status === 'ENABLED' ? '启用' : '停用' }}
          </span>
        </div>
      </nav>

      <section v-if="selectedSubject" class="subject-card stage-panel">
        <div class="stage-panel__header">
          <div class="stage-panel__heading">
            <h2 class="stage-panel__title">{{ selectedSubject.name }} · 学科阶段</h2>
            <p class="stage-panel__subtitle">
              课程、刷题题目和面试题都按阶段归类；阶段支持新增、编辑和排序
            </p>
          </div>
          <div class="stage-panel__actions">
            <el-button v-if="canUpdate" class="stage-panel__button" @click="openEdit">
              <IconPencil :size="16" aria-hidden="true" />
              <span>编辑学科</span>
            </el-button>
            <el-button
              v-if="canDelete"
              class="stage-panel__button"
              type="danger"
              plain
              @click="removeSubject"
            >
              <IconTrash :size="16" aria-hidden="true" />
              <span>删除</span>
            </el-button>
          </div>
        </div>
        <!-- 学科阶段的列表、新增、编辑和排序（ADM-16–20）在下一任务实现，这里先保留区域 -->
        <div class="stage-panel__placeholder">
          <el-empty
            :image-size="80"
            :description="`${selectedSubject.stageCount} 个学科阶段 · 阶段管理将在后续版本开放`"
          />
        </div>
      </section>
    </div>

    <SubjectFormDialog
      v-model="dialogVisible"
      :subject="editingSubject"
      @saved="(subjectId) => loadSubjects(subjectId)"
    />
  </div>
</template>

<style scoped>
.subject-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 100%;
}

.subject-page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.subject-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.subject-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
}

.subject-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.subject-page__create {
  height: 36px;
  padding: 0 16px;
  border-radius: 8px;
  font-weight: 600;
}

.subject-page__create :deep(> span) {
  gap: 6px;
}

.subject-page__body {
  display: grid;
  grid-template-columns: 360px minmax(0, 1fr);
  align-items: start;
  gap: 16px;
  min-height: 320px;
}

.subject-card {
  box-sizing: border-box;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.subject-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
}

.subject-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.subject-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 16px 12px 12px;
}

.subject-list__header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 0 8px 8px;
}

.subject-list__title {
  margin: 0;
  color: #14231e;
  font-size: 16px;
  font-weight: 700;
  line-height: 24px;
}

.subject-list__hint {
  color: #8a9690;
  font-size: 13px;
  line-height: 20px;
}

.subject-list__item {
  display: flex;
  align-items: center;
  gap: 10px;
  box-sizing: border-box;
  height: 60px;
  padding: 0 12px 0 8px;
  border-radius: 8px;
  cursor: pointer;
}

.subject-list__item:hover {
  background: #f6f8f7;
}

.subject-list__item.is-active {
  background: rgb(14 124 90 / 8%);
}

.subject-list__item.is-dragging {
  opacity: 0.5;
}

.subject-list__item:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -2px;
}

.subject-list__handle {
  display: flex;
  flex-shrink: 0;
  color: #b4beb9;
  cursor: grab;
}

.subject-list__handle:hover {
  color: #5c6a64;
}

.subject-list__text {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.subject-list__name {
  overflow: hidden;
  color: #14231e;
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.subject-list__meta {
  color: #8a9690;
  font-size: 13px;
  line-height: 19px;
}

.is-active .subject-list__name {
  color: #0e7c5a;
}

.is-active .subject-list__meta {
  color: #5c6a64;
}

.subject-list__switch {
  display: flex;
  flex-shrink: 0;
  --el-switch-off-color: #c9d2cd;
}

.subject-status {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.subject-status::before {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  content: '';
}

.subject-status.is-enabled {
  color: #14231e;
}

.subject-status.is-enabled::before {
  background: #0e7c5a;
}

.subject-status.is-disabled {
  color: #8a9690;
}

.subject-status.is-disabled::before {
  background: #b4beb9;
}

.stage-panel {
  display: flex;
  flex-direction: column;
  padding: 20px 24px 24px;
}

.stage-panel__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.stage-panel__heading {
  min-width: 0;
}

.stage-panel__title {
  overflow: hidden;
  margin: 0;
  color: #14231e;
  font-size: 18px;
  font-weight: 700;
  line-height: 26px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stage-panel__subtitle {
  margin: 4px 0 0;
  color: #8a9690;
  font-size: 13px;
  line-height: 19px;
}

.stage-panel__actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}

.stage-panel__button {
  height: 36px;
  margin: 0;
  padding: 0 12px;
  border-radius: 8px;
}

.stage-panel__button :deep(> span) {
  gap: 6px;
}

.stage-panel__button:not(.el-button--danger) {
  border-color: #c9d2cd;
  color: #14231e;
}

.stage-panel__placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 264px;
  border-radius: 8px;
  background: #f6f8f7;
}
</style>
