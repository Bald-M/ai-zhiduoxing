<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  fetchOperationLog,
  operationTypeLabel,
  RESULT_LABELS,
  TARGET_TYPE_LABELS,
  type OperationLogDetail,
} from '@/api/operationLog'
import { formatDateTime } from '../operationLogFormat'

/** 日志详情（ADM-82）：完整展示日志的全部字段，只读 */
const props = defineProps<{ logId: number | null }>()
const visible = defineModel<boolean>({ required: true })

const log = ref<OperationLogDetail | null>(null)
const loading = ref(false)
const errorMessage = ref('')

/** 登录失败且账号不存在时没有操作人 ID，操作人一栏是尝试登录的账号 */
const isAttemptedAccount = computed(
  () => log.value?.operationType === 'LOGIN' && log.value.result === 'FAILURE',
)

const target = computed(() => {
  if (!log.value?.targetType) return '—'
  const label = TARGET_TYPE_LABELS[log.value.targetType] ?? log.value.targetType
  return log.value.targetId == null ? label : `${label} · ID ${log.value.targetId}`
})

const detailJson = computed(() =>
  log.value?.detail == null ? '' : JSON.stringify(log.value.detail, null, 2),
)

/** 只采用最后打开的那条日志的结果 */
let loadSeq = 0

async function load() {
  if (props.logId == null) return
  const seq = ++loadSeq
  loading.value = true
  errorMessage.value = ''
  log.value = null
  try {
    const result = await fetchOperationLog(props.logId)
    if (seq === loadSeq) log.value = result
  } catch (error) {
    if (seq === loadSeq) {
      errorMessage.value = error instanceof Error ? error.message : '日志详情加载失败'
    }
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

watch(
  () => [visible.value, props.logId] as const,
  ([open]) => {
    if (open) load()
  },
)
</script>

<template>
  <el-drawer v-model="visible" title="日志详情" size="520px" class="log-detail">
    <div v-if="errorMessage" class="log-detail__state">
      <p class="log-detail__state-text">{{ errorMessage }}</p>
      <el-button @click="load">重新加载</el-button>
    </div>
    <div v-else v-loading="loading" class="log-detail__body">
      <template v-if="log">
        <el-descriptions :column="1" border class="log-detail__fields">
          <el-descriptions-item label="操作时间">{{
            formatDateTime(log.createdAt)
          }}</el-descriptions-item>
          <el-descriptions-item :label="isAttemptedAccount ? '尝试的账号' : '操作人'">
            {{ log.operatorName }}
            <span v-if="log.operatorId == null" class="log-detail__hint">（账号不存在）</span>
          </el-descriptions-item>
          <el-descriptions-item label="客户端 IP">{{ log.clientIp ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="模块">{{
            log.moduleName ?? log.module
          }}</el-descriptions-item>
          <el-descriptions-item label="操作类型">
            {{ operationTypeLabel(log.operationType, log.module) }}
          </el-descriptions-item>
          <el-descriptions-item label="操作对象">{{ log.targetDesc || '—' }}</el-descriptions-item>
          <el-descriptions-item label="对象类型">{{ target }}</el-descriptions-item>
          <el-descriptions-item label="结果">
            <span
              class="log-detail__result"
              :class="log.result === 'SUCCESS' ? 'is-success' : 'is-failure'"
            >
              {{ RESULT_LABELS[log.result] }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="结果说明">{{
            log.resultMessage || '—'
          }}</el-descriptions-item>
        </el-descriptions>
        <section class="log-detail__section">
          <h3 class="log-detail__section-title">明细</h3>
          <pre v-if="detailJson" class="log-detail__json">{{ detailJson }}</pre>
          <p v-else class="log-detail__empty">本次操作没有结构化明细</p>
        </section>
      </template>
    </div>
  </el-drawer>
</template>

<style scoped>
.log-detail__body {
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-height: 240px;
}

.log-detail__fields :deep(.el-descriptions__label) {
  width: 112px;
  color: #5c6a64;
  font-weight: 400;
}

.log-detail__fields :deep(.el-descriptions__content) {
  color: #14231e;
  word-break: break-all;
}

.log-detail__hint {
  color: #8a9690;
  font-size: 12px;
}

.log-detail__result {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.log-detail__result::before {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  content: '';
}

.log-detail__result.is-success::before {
  background: #0e7c5a;
}

.log-detail__result.is-failure {
  color: #d03b32;
}

.log-detail__result.is-failure::before {
  background: #d03b32;
}

.log-detail__section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.log-detail__section-title {
  margin: 0;
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
}

.log-detail__json {
  overflow: auto;
  max-height: 360px;
  margin: 0;
  padding: 12px 16px;
  border-radius: 8px;
  background: #f6f8f7;
  color: #14231e;
  font-family: 'SF Mono', Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 18px;
  white-space: pre-wrap;
  word-break: break-all;
}

.log-detail__empty {
  margin: 0;
  color: #8a9690;
  font-size: 13px;
}

.log-detail__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 240px;
}

.log-detail__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}
</style>
