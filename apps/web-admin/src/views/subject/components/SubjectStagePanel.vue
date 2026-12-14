<script setup lang="ts">
import type { ApiError } from '@zhiduoxing/shared'
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, ref, watch } from 'vue'
import {
  deleteSubjectStage,
  fetchSubjectStages,
  reorderSubjectStages,
  type SubjectListItem,
  type SubjectStageListItem,
} from '@/api/subject'
import { IconGripVertical, IconPlus } from '@/icons'
import { useSessionStore } from '@/stores/session'
import SubjectStageFormDialog from './SubjectStageFormDialog.vue'

/** A03 右侧：当前学科的阶段列表与维护（ADM-16–20）；维护操作统一使用 subject:update */
const props = defineProps<{ subject: SubjectListItem }>()
const emit = defineEmits<{ stageCountChange: [count: number] }>()

const session = useSessionStore()
const canUpdate = computed(() => session.hasPermission('subject:update'))

const stages = ref<SubjectStageListItem[]>([])
const loading = ref(true)
const loadFailed = ref(false)
/** 只有一个阶段时无需排序 */
const canSort = computed(() => canUpdate.value && stages.value.length > 1)

const draggingId = ref<number | null>(null)
let orderBeforeDrag: number[] = []
const savingOrder = ref(false)
const deletingId = ref<number | null>(null)

const dialogVisible = ref(false)
const editingStage = ref<SubjectStageListItem | null>(null)

/** 切换学科后只采用最后一次请求的结果，避免上一个学科的阶段晚到时覆盖 */
let loadSeq = 0

async function loadStages() {
  const seq = ++loadSeq
  const subjectId = props.subject.subjectId
  loading.value = true
  loadFailed.value = false
  try {
    const list = await fetchSubjectStages(subjectId)
    if (seq !== loadSeq) return
    stages.value = list
    emit('stageCountChange', list.length)
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () => props.subject.subjectId,
  () => {
    stages.value = []
    loadStages()
  },
  { immediate: true },
)

function onDragStart(event: DragEvent, stage: SubjectStageListItem) {
  if (!event.dataTransfer) return
  draggingId.value = stage.subjectStageId
  orderBeforeDrag = stages.value.map((item) => item.subjectStageId)
  event.dataTransfer.effectAllowed = 'move'
  event.dataTransfer.setData('text/plain', String(stage.subjectStageId))
  const row = (event.target as HTMLElement).closest('.stage-table__row')
  if (row) event.dataTransfer.setDragImage(row, 24, 26)
}

/** 拖过其他阶段时即时调整本地顺序，松手后统一保存 */
function onDragOver(event: DragEvent, target: SubjectStageListItem) {
  if (draggingId.value === null) return
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  if (draggingId.value === target.subjectStageId) return
  const list = stages.value
  const from = list.findIndex((item) => item.subjectStageId === draggingId.value)
  const to = list.findIndex((item) => item.subjectStageId === target.subjectStageId)
  if (from < 0 || to < 0) return
  const [moved] = list.splice(from, 1)
  list.splice(to, 0, moved!)
}

/** 整张表格都可放下，行间隙松手也算有效拖动 */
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
    stages.value.sort((a, b) => position.get(a.subjectStageId)! - position.get(b.subjectStageId)!)
    return
  }
  const ids = stages.value.map((item) => item.subjectStageId)
  if (ids.every((id, index) => id === orderBeforeDrag[index])) return
  savingOrder.value = true
  try {
    await reorderSubjectStages(props.subject.subjectId, ids)
    ElMessage.success('阶段顺序已保存')
  } catch {
    // 错误已由请求封装提示；保存失败（含数据已被他人修改）时以服务器顺序为准
  } finally {
    savingOrder.value = false
    // 阶段序号由服务器按新顺序派生，保存成功或失败都重新加载
    await loadStages()
  }
}

function openCreate() {
  editingStage.value = null
  dialogVisible.value = true
}

function openEdit(stage: SubjectStageListItem) {
  editingStage.value = stage
  dialogVisible.value = true
}

async function removeStage(stage: SubjectStageListItem) {
  const confirmed = await ElMessageBox.confirm(
    `删除后不可恢复，确定删除"第 ${stage.stageNo} 阶段 · ${stage.name}"吗？`,
    '删除阶段',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  deletingId.value = stage.subjectStageId
  let rejectedMessage = ''
  try {
    await deleteSubjectStage(stage.subjectStageId)
    ElMessage.success('阶段已删除')
    await loadStages()
  } catch (error) {
    const apiError = error as ApiError
    if (apiError.code === 'SUBJECT_STAGE_IN_USE') {
      rejectedMessage = apiError.message
    } else if (apiError.code !== 'UNAUTHENTICATED') {
      ElMessage.error(apiError.message)
      // 阶段可能已被他人删除，以服务器数据为准
      await loadStages()
    }
  } finally {
    deletingId.value = null
  }
  if (rejectedMessage) {
    await ElMessageBox.alert(
      `${rejectedMessage}。请先把这些课程和题目移到其他阶段或删除；要对学员下线，可停用所属学科。`,
      '无法删除阶段',
      { type: 'warning', confirmButtonText: '知道了' },
    ).catch(() => undefined)
  }
}
</script>

<template>
  <section class="subject-card stage-panel">
    <div class="stage-panel__header">
      <div class="stage-panel__heading">
        <h2 class="stage-panel__title">{{ subject.name }} · 学科阶段</h2>
        <p class="stage-panel__subtitle">
          课程、刷题题目和面试题都按阶段归类；阶段支持新增、编辑和排序
        </p>
      </div>
      <div class="stage-panel__actions">
        <slot name="subject-actions" />
        <el-button
          v-if="canUpdate"
          class="stage-panel__create"
          :disabled="loadFailed"
          @click="openCreate"
        >
          <IconPlus :size="16" aria-hidden="true" />
          <span>新增阶段</span>
        </el-button>
      </div>
    </div>

    <div v-if="loadFailed" class="stage-panel__state">
      <p class="stage-panel__state-text">学科阶段加载失败</p>
      <el-button @click="loadStages">重新加载</el-button>
    </div>

    <div v-else-if="!loading && stages.length === 0" class="stage-panel__state">
      <el-empty :image-size="80" description="还没有学科阶段">
        <el-button v-if="canUpdate" type="primary" @click="openCreate">新增阶段</el-button>
      </el-empty>
    </div>

    <div
      v-else
      v-loading="loading || savingOrder"
      class="stage-table"
      :class="{ 'is-readonly': !canUpdate }"
      role="table"
      :aria-label="`${subject.name}的学科阶段`"
      @dragover="onTableDragOver"
      @drop.prevent
    >
      <div class="stage-table__head" role="row">
        <span role="columnheader" class="stage-table__handle-cell"></span>
        <span role="columnheader">阶段</span>
        <span role="columnheader">阶段名称</span>
        <span role="columnheader" class="is-number">课程</span>
        <span role="columnheader" class="is-number">刷题题目</span>
        <span role="columnheader" class="is-number">面试题</span>
        <span v-if="canUpdate" role="columnheader" class="is-action">操作</span>
      </div>
      <div
        v-for="stage in stages"
        :key="stage.subjectStageId"
        class="stage-table__row"
        :class="{ 'is-dragging': stage.subjectStageId === draggingId }"
        role="row"
        @dragover.prevent="onDragOver($event, stage)"
        @drop.prevent
      >
        <span class="stage-table__handle-cell" role="cell">
          <span
            v-if="canSort"
            class="stage-table__handle"
            draggable="true"
            :aria-label="`拖动调整「${stage.name}」的顺序`"
            @dragstart="onDragStart($event, stage)"
            @dragend="onDragEnd"
          >
            <IconGripVertical :size="16" aria-hidden="true" />
          </span>
        </span>
        <span role="cell" class="stage-table__no">第 {{ stage.stageNo }} 阶段</span>
        <span role="cell" class="stage-table__name" :title="stage.name">{{ stage.name }}</span>
        <span role="cell" class="is-number">{{ stage.courseCount }}</span>
        <span role="cell" class="is-number">{{ stage.practiceQuestionCount }}</span>
        <span role="cell" class="is-number">{{ stage.interviewQuestionCount }}</span>
        <span v-if="canUpdate" role="cell" class="is-action">
          <el-button link type="primary" @click="openEdit(stage)">编辑</el-button>
          <el-button
            link
            type="danger"
            :loading="deletingId === stage.subjectStageId"
            @click="removeStage(stage)"
          >
            删除
          </el-button>
        </span>
      </div>
    </div>

    <SubjectStageFormDialog
      v-model="dialogVisible"
      :subject-id="subject.subjectId"
      :subject-name="subject.name"
      :stage="editingStage"
      @saved="loadStages"
    />
  </section>
</template>

<style scoped>
.subject-card {
  box-sizing: border-box;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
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

.stage-panel__create {
  height: 36px;
  margin: 0;
  padding: 0 12px;
  border-radius: 8px;
  --el-button-bg-color: #14231e;
  --el-button-border-color: #14231e;
  --el-button-text-color: #fff;
  --el-button-hover-bg-color: #2a3a34;
  --el-button-hover-border-color: #2a3a34;
  --el-button-hover-text-color: #fff;
  --el-button-active-bg-color: #0b1512;
  --el-button-active-border-color: #0b1512;
  font-weight: 600;
}

.stage-panel__create :deep(> span) {
  gap: 6px;
}

.stage-panel__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 264px;
  border-radius: 8px;
  background: #f6f8f7;
}

.stage-panel__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.stage-table {
  min-height: 120px;
  --stage-columns: 32px 88px minmax(0, 1fr) 56px 80px 64px 88px;
}

.stage-table.is-readonly {
  --stage-columns: 32px 88px minmax(0, 1fr) 56px 80px 64px;
}

.stage-table__head,
.stage-table__row {
  display: grid;
  grid-template-columns: var(--stage-columns);
  align-items: center;
  column-gap: 8px;
  padding: 0 8px;
}

.stage-table__head {
  height: 40px;
  border-radius: 8px;
  background: #f6f8f7;
  color: #5c6a64;
  font-size: 13px;
}

.stage-table__row {
  height: 53px;
  border-bottom: 1px solid #eef1ef;
  color: #14231e;
  font-size: 14px;
}

.stage-table__row:last-child {
  border-bottom: none;
}

.stage-table__row.is-dragging {
  opacity: 0.5;
}

.stage-table__handle-cell {
  display: flex;
  justify-content: center;
}

.stage-table__handle {
  display: flex;
  color: #b4beb9;
  cursor: grab;
}

.stage-table__handle:hover {
  color: #5c6a64;
}

.stage-table__no {
  color: #3d4b45;
}

.stage-table__name {
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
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
}
</style>
