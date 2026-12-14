<script setup lang="ts">
import { ApiError } from '@zhiduoxing/shared'
import { ElMessage } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import {
  fetchSysParamRecentChanges,
  fetchSysParams,
  updateSysParams,
  type SysParam,
  type SysParamChange,
  type SysParamRecentChange,
} from '@/api/sysParam'
import { IconCheck, IconChevronRight, IconListChecks, IconMessageSquareText } from '@/icons'
import { useSessionStore } from '@/stores/session'

/** A16 参数配置（API 设计 ADM-83–85）：只提交修改过的参数，每次修改记入操作日志 */
const session = useSessionStore()

/** 分组顺序与图标（原型 A16） */
const GROUP_ICONS: Record<string, typeof IconListChecks> = {
  'AI 模拟面试': IconMessageSquareText,
  刷题: IconListChecks,
}

const params = ref<SysParam[]>([])
const loading = ref(true)
const loadFailed = ref(false)
/** 输入框内容，按参数键；与 paramValue 不同即为已修改 */
const drafts = ref<Record<string, string>>({})
/** 保存时后端返回的字段错误，按参数键；再次编辑该参数时清除 */
const serverErrors = ref<Record<string, string>>({})
const saving = ref(false)

const recentChanges = ref<SysParamRecentChange[]>([])
const recentLoading = ref(true)
const recentFailed = ref(false)

const canUpdate = computed(() => session.hasPermission('sys_param:update'))
const canViewLogs = computed(() => session.hasPermission('operation_log:view'))

const groups = computed(() => {
  const result: { name: string; items: SysParam[] }[] = []
  for (const param of params.value) {
    const group = result.find((item) => item.name === param.group)
    if (group) group.items.push(param)
    else result.push({ name: param.group, items: [param] })
  }
  return result
})

/** 按数值比较："03"、" 3" 与 3 视为未修改；非整数内容视为已修改，由校验提示 */
function isChanged(param: SysParam) {
  const text = drafts.value[param.paramKey]?.trim() ?? ''
  return !/^-?\d+$/.test(text) || Number(text) !== param.paramValue
}

const changedParams = computed(() => params.value.filter(isChanged))
const dirty = computed(() => changedParams.value.length > 0)

/** 与后端一致：必须为整数且在允许范围内 */
function validate(param: SysParam): string | null {
  const text = drafts.value[param.paramKey]?.trim() ?? ''
  if (text === '') return '请填写参数值'
  if (!/^-?\d+$/.test(text)) return '必须为整数'
  const value = Number(text)
  if (value < param.minValue || value > param.maxValue) {
    return `取值范围为 ${param.minValue}–${param.maxValue}`
  }
  return null
}

function errorOf(param: SysParam) {
  return serverErrors.value[param.paramKey] ?? validate(param)
}

const hasErrors = computed(() => changedParams.value.some((param) => errorOf(param) !== null))

function resetDrafts() {
  drafts.value = Object.fromEntries(
    params.value.map((param) => [param.paramKey, String(param.paramValue)]),
  )
  serverErrors.value = {}
}

function onInput(param: SysParam, value: string) {
  drafts.value[param.paramKey] = value
  delete serverErrors.value[param.paramKey]
}

async function loadParams() {
  loading.value = true
  loadFailed.value = false
  try {
    params.value = await fetchSysParams()
    resetDrafts()
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

async function loadRecentChanges() {
  recentLoading.value = true
  recentFailed.value = false
  try {
    recentChanges.value = await fetchSysParamRecentChanges()
  } catch {
    recentFailed.value = true
  } finally {
    recentLoading.value = false
  }
}

/** 后端字段错误形如 items[1].paramValue，按提交顺序对应回参数 */
function applyServerErrors(error: ApiError, items: SysParamChange[]) {
  const mapped: Record<string, string> = {}
  for (const item of error.errors) {
    const index = Number(/^items\[(\d+)]/.exec(item.field ?? '')?.[1])
    const key = items[index]?.paramKey
    if (key) mapped[key] = item.message
  }
  serverErrors.value = mapped
  return Object.keys(mapped).length > 0
}

async function save() {
  if (hasErrors.value) {
    ElMessage.warning('请先修正标红的参数')
    return
  }
  const items = changedParams.value.map((param) => ({
    paramKey: param.paramKey,
    paramValue: Number(drafts.value[param.paramKey]!.trim()),
  }))
  saving.value = true
  try {
    await updateSysParams(items)
    ElMessage.success('参数已保存，之后发起的面试和作答按新值执行')
    await Promise.all([loadParams(), loadRecentChanges()])
  } catch (error) {
    if (!(error instanceof ApiError && applyServerErrors(error, items))) {
      ElMessage.error(error instanceof ApiError ? error.message : '保存失败，请稍后重试')
    }
  } finally {
    saving.value = false
  }
}

const pad = (value: number) => String(value).padStart(2, '0')

/** 2026-12-07 18:22（原型 A16） */
function formatTime(value: string) {
  const time = new Date(value)
  return (
    `${time.getFullYear()}-${pad(time.getMonth() + 1)}-${pad(time.getDate())} ` +
    `${pad(time.getHours())}:${pad(time.getMinutes())}`
  )
}

onMounted(() => {
  loadParams()
  loadRecentChanges()
})
</script>

<template>
  <div class="param-page">
    <header class="param-page__header">
      <div class="param-page__heading">
        <h1 class="param-page__title">参数配置</h1>
        <span class="param-page__desc"
          >学员端刷题与模拟面试的业务参数 · 每次修改都会记入操作日志</span
        >
      </div>
      <div v-if="canUpdate && params.length > 0 && !loadFailed" class="param-page__actions">
        <el-button :disabled="!dirty || saving" @click="resetDrafts">放弃修改</el-button>
        <el-button type="primary" :disabled="!dirty" :loading="saving" @click="save">
          <IconCheck v-if="!saving" :size="16" aria-hidden="true" />
          <span>保存参数</span>
        </el-button>
      </div>
    </header>

    <div class="param-page__body">
      <section v-loading="loading" class="param-card param-list" aria-label="系统参数">
        <div v-if="loadFailed" class="param-page__state">
          <p class="param-page__state-text">参数加载失败</p>
          <el-button @click="loadParams">重新加载</el-button>
        </div>

        <template v-else>
          <div v-for="group in groups" :key="group.name" class="param-group">
            <h2 class="param-group__title">
              <component
                :is="GROUP_ICONS[group.name] ?? IconListChecks"
                :size="18"
                aria-hidden="true"
              />
              <span>{{ group.name }}</span>
            </h2>
            <div v-for="param in group.items" :key="param.paramKey" class="param-row">
              <div class="param-row__text">
                <label class="param-row__name" :for="`param-${param.paramKey}`">
                  {{ param.paramName }}
                </label>
                <p class="param-row__desc">{{ param.description }}</p>
              </div>
              <div class="param-row__field">
                <el-input
                  :id="`param-${param.paramKey}`"
                  class="param-row__input"
                  :class="{ 'is-error': errorOf(param) }"
                  :model-value="drafts[param.paramKey]"
                  :disabled="!canUpdate || saving"
                  inputmode="numeric"
                  :aria-invalid="errorOf(param) !== null"
                  @update:model-value="(value: string) => onInput(param, value)"
                >
                  <template #suffix>
                    <span class="param-row__unit">{{ param.unit.replace('/', ' / ') }}</span>
                  </template>
                </el-input>
                <p v-if="errorOf(param)" class="param-row__error" role="alert">
                  {{ errorOf(param) }}
                </p>
              </div>
            </div>
          </div>
        </template>
      </section>

      <aside v-loading="recentLoading" class="param-card recent" aria-label="最近修改">
        <h2 class="recent__title">最近修改</h2>
        <div v-if="recentFailed" class="recent__state">
          <span>最近修改加载失败</span>
          <el-button text type="primary" @click="loadRecentChanges">重试</el-button>
        </div>
        <p v-else-if="!recentLoading && recentChanges.length === 0" class="recent__state">
          暂无修改记录
        </p>
        <ul v-else class="recent__list">
          <li
            v-for="(change, index) in recentChanges"
            :key="`${change.createdAt}-${index}`"
            class="recent__item"
          >
            <span class="recent__desc">{{ change.targetDesc }}</span>
            <span class="recent__meta">
              {{ change.operatorName }} · {{ formatTime(change.createdAt) }}
            </span>
          </li>
        </ul>
        <router-link
          v-if="canViewLogs"
          class="recent__link"
          :to="{ name: 'operation-logs', query: { module: 'sys_param' } }"
        >
          <span>在操作日志中查看全部</span>
          <IconChevronRight :size="14" aria-hidden="true" />
        </router-link>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.param-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.param-page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.param-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.param-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
}

.param-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.param-page__actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
}

.param-page__actions .el-button {
  height: 36px;
  margin: 0;
  padding: 0 16px;
  border-radius: 8px;
  font-weight: 600;
}

.param-page__actions .el-button:not(.el-button--primary, .is-disabled) {
  border-color: #c9d2cd;
  color: #14231e;
}

.param-page__actions .el-button--primary :deep(> span) {
  gap: 6px;
}

.param-page__body {
  display: grid;
  grid-template-columns: minmax(0, 768px) minmax(280px, 360px);
  align-items: start;
  gap: 16px;
}

.param-card {
  box-sizing: border-box;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.param-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
}

.param-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.param-list {
  min-height: 320px;
  padding: 8px 24px;
}

.param-group__title {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 52px;
  margin: 0;
  border-bottom: 1px solid #eef1ef;
  color: #14231e;
  font-size: 15px;
  font-weight: 700;
}

.param-group__title svg {
  color: #0e7c5a;
}

.param-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  min-height: 84px;
  padding: 12px 0;
  box-sizing: border-box;
}

.param-row + .param-row {
  border-top: 1px solid #eef1ef;
}

.param-row__text {
  min-width: 0;
}

.param-row__name {
  display: block;
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.param-row__desc {
  margin: 4px 0 0;
  color: #5c6a64;
  font-size: 13px;
  line-height: 19px;
}

.param-row__field {
  flex-shrink: 0;
  width: 140px;
}

.param-row__input :deep(.el-input__wrapper) {
  height: 36px;
  padding: 0 12px;
  border-radius: 8px;
  box-shadow: 0 0 0 1px #c9d2cd inset;
}

.param-row__input :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1.5px var(--el-color-primary) inset;
}

.param-row__input.is-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1.5px var(--el-color-danger) inset;
}

.param-row__input :deep(.el-input__inner) {
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
}

.param-row__unit {
  color: #8a9690;
  font-size: 13px;
}

.param-row__error {
  margin: 4px 0 0;
  color: var(--el-color-danger);
  font-size: 12px;
  line-height: 18px;
}

.recent {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 160px;
  padding: 20px;
}

.recent__title {
  margin: 0;
  color: #14231e;
  font-size: 16px;
  font-weight: 700;
  line-height: 23px;
}

.recent__state {
  display: flex;
  align-items: center;
  gap: 4px;
  margin: 0;
  color: #8a9690;
  font-size: 13px;
}

.recent__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.recent__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 12px 0;
}

.recent__item:first-child {
  padding-top: 0;
}

.recent__item:last-child {
  padding-bottom: 0;
}

.recent__item + .recent__item {
  border-top: 1px solid #eef1ef;
}

.recent__desc {
  color: #14231e;
  font-size: 14px;
  line-height: 20px;
}

.recent__meta {
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}

.recent__link {
  display: inline-flex;
  align-items: center;
  align-self: flex-start;
  gap: 4px;
  color: #0e7c5a;
  font-size: 13px;
  line-height: 19px;
  text-decoration: none;
}

.recent__link:hover {
  text-decoration: underline;
}
</style>
