<script setup lang="ts">
import { ElMessage } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  fetchModuleOptions,
  fetchOperationLogs,
  fetchSysUserOptions,
  OPERATION_TYPE_LABELS,
  operationTypeLabel,
  RESULT_LABELS,
  type ModuleOption,
  type OperationLogListItem,
  type OperationLogQuery,
  type OperationResult,
  type OperationType,
  type SysUserOption,
} from '@/api/operationLog'
import OperationLogDetailDrawer from './components/OperationLogDetailDrawer.vue'
import { formatDateTime } from './operationLogFormat'

/** A15 操作日志（API 设计 ADM-81、ADM-82、ADM-88、ADM-89）：只读，不提供修改、删除和导出 */
const PAGE_SIZE = 10
/** 与后端一致：时间跨度不超过 366 天 */
const MAX_RANGE_MS = 366 * 24 * 60 * 60 * 1000

interface LogFilters {
  operatorId: number | undefined
  module: string | undefined
  operationType: OperationType | undefined
  result: OperationResult | undefined
  timeRange: [Date, Date]
}

/** 默认最近 7 天：6 天前 00:00 至今天 23:59:59 */
function defaultFilters(): LogFilters {
  const today = new Date()
  const start = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 6)
  const end = new Date(today.getFullYear(), today.getMonth(), today.getDate(), 23, 59, 59)
  return {
    operatorId: undefined,
    module: undefined,
    operationType: undefined,
    result: undefined,
    timeRange: [start, end],
  }
}

/** 其他页面可带 ?module= 进入，预选模块（如参数配置页"在操作日志中查看全部"） */
const route = useRoute()
const initialModule = typeof route.query.module === 'string' ? route.query.module : undefined

/** 筛选栏正在编辑的条件；点"查询"后才生效 */
const draft = ref<LogFilters>({ ...defaultFilters(), module: initialModule })
/** 当前列表使用的条件，翻页沿用它 */
const applied = ref<LogFilters>({ ...defaultFilters(), module: initialModule })

const logs = ref<OperationLogListItem[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(true)
const loadFailed = ref(false)

const operatorOptions = ref<SysUserOption[]>([])
const moduleOptions = ref<ModuleOption[]>([])
const operationTypeOptions = Object.entries(OPERATION_TYPE_LABELS) as [OperationType, string][]
const resultOptions = Object.entries(RESULT_LABELS) as [OperationResult, string][]

const detailVisible = ref(false)
const detailLogId = ref<number | null>(null)

/** 结束时间含当秒：补到 .999，闭区间不会漏掉该秒内的日志 */
function inclusiveEndOf(end: Date) {
  const inclusiveEnd = new Date(end.getTime())
  inclusiveEnd.setMilliseconds(999)
  return inclusiveEnd
}

function toQuery(filters: LogFilters): OperationLogQuery {
  const [start, end] = filters.timeRange
  const inclusiveEnd = inclusiveEndOf(end)
  return {
    operatorId: filters.operatorId,
    module: filters.module,
    operationType: filters.operationType,
    result: filters.result,
    startTime: start.toISOString(),
    endTime: inclusiveEnd.toISOString(),
    page: page.value,
    pageSize: PAGE_SIZE,
  }
}

/** 只采用最后一次请求的结果：快速翻页或连续查询时，先发出的请求可能后返回 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  loading.value = true
  loadFailed.value = false
  try {
    const result = await fetchOperationLogs(toQuery(applied.value))
    if (seq !== loadSeq) return
    logs.value = result.items
    total.value = result.total
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function search() {
  const [start, end] = draft.value.timeRange
  if (inclusiveEndOf(end).getTime() - start.getTime() > MAX_RANGE_MS) {
    ElMessage.warning('时间范围不能超过 366 天')
    return
  }
  applied.value = { ...draft.value, timeRange: [start, end] }
  page.value = 1
  load()
}

function reset() {
  draft.value = defaultFilters()
  search()
}

function changePage(next: number) {
  page.value = next
  load()
}

function openDetail(row: OperationLogListItem) {
  detailLogId.value = row.logId
  detailVisible.value = true
}

/** 选项只影响筛选，加载失败时列表照常可用 */
async function loadOptions() {
  const [operators, modules] = await Promise.allSettled([
    fetchSysUserOptions(),
    fetchModuleOptions(),
  ])
  if (operators.status === 'fulfilled') operatorOptions.value = operators.value
  if (modules.status === 'fulfilled') moduleOptions.value = modules.value
  if (operators.status === 'rejected' || modules.status === 'rejected') {
    ElMessage.warning('筛选选项加载失败，可刷新页面重试')
  }
}

onMounted(() => {
  load()
  loadOptions()
})
</script>

<template>
  <div class="log-page">
    <header class="log-page__heading">
      <h1 class="log-page__title">操作日志</h1>
      <span class="log-page__desc">记录后台的关键操作 · 只读，不能修改或删除</span>
    </header>

    <section class="log-card">
      <form class="log-filters" @submit.prevent="search">
        <el-select
          v-model="draft.operatorId"
          class="log-filters__select"
          placeholder="全部"
          clearable
          filterable
          aria-label="操作人"
        >
          <template #prefix>操作人：</template>
          <el-option
            v-for="option in operatorOptions"
            :key="option.userId"
            :label="option.realName"
            :value="option.userId"
          >
            <span>{{ option.realName }}</span>
            <span class="log-filters__option-hint">{{ option.username }}</span>
          </el-option>
        </el-select>
        <el-select
          v-model="draft.module"
          class="log-filters__select"
          placeholder="全部"
          clearable
          aria-label="模块"
        >
          <template #prefix>模块：</template>
          <el-option
            v-for="option in moduleOptions"
            :key="option.module"
            :label="option.name"
            :value="option.module"
          />
        </el-select>
        <el-select
          v-model="draft.operationType"
          class="log-filters__select"
          placeholder="全部"
          clearable
          aria-label="操作类型"
        >
          <template #prefix>操作类型：</template>
          <el-option
            v-for="[value, label] in operationTypeOptions"
            :key="value"
            :label="label"
            :value="value"
          />
        </el-select>
        <el-select
          v-model="draft.result"
          class="log-filters__select log-filters__select--narrow"
          placeholder="全部"
          clearable
          aria-label="结果"
        >
          <template #prefix>结果：</template>
          <el-option
            v-for="[value, label] in resultOptions"
            :key="value"
            :label="label"
            :value="value"
          />
        </el-select>
        <el-date-picker
          v-model="draft.timeRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          format="YYYY-MM-DD HH:mm"
          :default-time="[new Date(2000, 0, 1, 0, 0, 0), new Date(2000, 0, 1, 23, 59, 59)]"
          :clearable="false"
          aria-label="时间范围"
        />
        <el-button class="log-filters__submit" native-type="submit" :loading="loading">
          查询
        </el-button>
        <el-button link class="log-filters__reset" @click="reset">重置</el-button>
      </form>

      <div v-if="loadFailed" class="log-page__state">
        <p class="log-page__state-text">操作日志加载失败</p>
        <el-button @click="load">重新加载</el-button>
      </div>
      <template v-else>
        <el-table v-loading="loading" :data="logs" row-key="logId" class="log-table">
          <template #empty>
            <el-empty
              v-if="!loading"
              description="没有符合条件的操作日志，可调整筛选条件或时间范围"
              :image-size="80"
            />
            <span v-else></span>
          </template>
          <el-table-column label="时间" width="180">
            <template #default="{ row }">
              <span class="log-table__time">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作人" width="120" prop="operatorName" show-overflow-tooltip />
          <el-table-column label="模块" width="112">
            <template #default="{ row }">{{ row.moduleName ?? row.module }}</template>
          </el-table-column>
          <el-table-column label="操作类型" width="96">
            <template #default="{ row }">
              {{ operationTypeLabel(row.operationType, row.module) }}
            </template>
          </el-table-column>
          <el-table-column label="操作对象" min-width="280" show-overflow-tooltip>
            <template #default="{ row }">{{ row.targetDesc || '—' }}</template>
          </el-table-column>
          <el-table-column label="结果" min-width="220" show-overflow-tooltip>
            <template #default="{ row }">
              <span
                class="log-result"
                :class="row.result === 'SUCCESS' ? 'is-success' : 'is-failure'"
              >
                {{ RESULT_LABELS[row.result as OperationResult]
                }}<template v-if="row.resultMessage"> · {{ row.resultMessage }}</template>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="72" align="right">
            <template #default="{ row }">
              <el-button link type="primary" class="log-table__detail" @click="openDetail(row)">
                详情
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <footer v-if="total > 0" class="log-page__footer">
          <span class="log-page__total">共 {{ total }} 条，每页 {{ PAGE_SIZE }} 条</span>
          <el-pagination
            v-if="total > PAGE_SIZE"
            layout="prev, pager, next"
            background
            class="log-page__pager"
            :total="total"
            :page-size="PAGE_SIZE"
            :current-page="page"
            @current-change="changePage"
          />
        </footer>
      </template>
    </section>

    <OperationLogDetailDrawer v-model="detailVisible" :log-id="detailLogId" />
  </div>
</template>

<style scoped>
.log-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.log-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.log-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
  white-space: nowrap;
}

.log-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.log-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
  box-sizing: border-box;
  padding: 16px 20px 20px;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.log-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.log-filters__select {
  width: 156px;
}

.log-filters__select--narrow {
  width: 124px;
}

.log-filters__select :deep(.el-select__wrapper) {
  min-height: 36px;
  border-radius: 8px;
}

.log-filters__select :deep(.el-select__prefix) {
  color: #14231e;
  font-size: 14px;
}

.log-filters__option-hint {
  float: right;
  margin-left: 12px;
  color: #8a9690;
  font-size: 12px;
}

/* Element Plus 在编辑器自身上声明宽度变量，需在同一元素上覆盖 */
.log-filters :deep(.el-date-editor--datetimerange) {
  --el-date-editor-datetimerange-width: 320px;
  flex: none;
  box-sizing: border-box;
  height: 36px;
  border-radius: 8px;
}

.log-filters__submit {
  height: 36px;
  padding: 0 18px;
  border: 0;
  border-radius: 8px;
  background: #14231e;
  color: #fff;
  font-weight: 600;
}

.log-filters__submit:hover,
.log-filters__submit:focus-visible {
  background: #2b3a35;
  color: #fff;
}

.log-filters__reset {
  color: #3a4843;
}

.log-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
}

.log-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.log-table {
  --el-table-header-bg-color: #f6f8f7;
  --el-table-border-color: #eef1ef;
  --el-table-row-hover-bg-color: #fafbfa;
  color: #14231e;
}

.log-table :deep(th.el-table__cell) {
  height: 40px;
  color: #5c6a64;
  font-size: 13px;
  font-weight: 600;
}

.log-table :deep(th.el-table__cell:first-child) {
  border-top-left-radius: 8px;
  border-bottom-left-radius: 8px;
}

.log-table :deep(th.el-table__cell:last-child) {
  border-top-right-radius: 8px;
  border-bottom-right-radius: 8px;
}

.log-table :deep(td.el-table__cell) {
  height: 52px;
}

.log-table :deep(.el-table__inner-wrapper::before) {
  display: none;
}

.log-table__time {
  font-variant-numeric: tabular-nums;
  font-size: 13px;
  font-weight: 600;
}

.log-table__detail {
  font-weight: 600;
}

.log-result {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.log-result::before {
  flex-shrink: 0;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  content: '';
}

.log-result.is-success::before {
  background: #0e7c5a;
}

.log-result.is-failure {
  color: #d03b32;
}

.log-result.is-failure::before {
  background: #d03b32;
}

.log-page__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

/* 原型 A15：方形描边页码，当前页实心主色 */
.log-page__pager {
  --el-pagination-button-bg-color: #fff;
  --el-pagination-button-width: 32px;
  --el-pagination-button-height: 32px;
}

.log-page__pager :deep(.btn-prev),
.log-page__pager :deep(.btn-next),
.log-page__pager :deep(.el-pager li) {
  border: 1px solid #dce2de;
  border-radius: 6px;
}

.log-page__pager :deep(.el-pager li.is-active) {
  border-color: #0e7c5a;
}

.log-page__total {
  color: #5c6a64;
  font-size: 13px;
}
</style>
