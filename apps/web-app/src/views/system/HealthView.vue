<script setup lang="ts">
import { ApiError } from '@zhiduoxing/shared'
import { computed, onMounted, ref } from 'vue'
import { fetchHealth, type ComponentStatus, type HealthStatus } from '@/api/health'

const COMPONENT_LABELS: Record<string, string> = {
  database: 'PostgreSQL 数据库',
  redis: 'Redis 缓存',
  rabbitmq: 'RabbitMQ 消息队列',
}

const loading = ref(false)
const health = ref<HealthStatus | null>(null)
const errorMessage = ref<string | null>(null)
const checkedAt = ref<Date | null>(null)

const componentRows = computed(() =>
  Object.entries(health.value?.components ?? {}).map(([key, status]) => ({
    key,
    label: COMPONENT_LABELS[key] ?? key,
    status,
  })),
)

function tagType(status: ComponentStatus) {
  return status === 'UP' ? 'success' : 'danger'
}

async function loadHealth() {
  loading.value = true
  errorMessage.value = null
  try {
    health.value = await fetchHealth()
  } catch (error) {
    // 503 时后端仍在 data 中返回各组件状态
    const apiError = error instanceof ApiError ? error : null
    health.value = (apiError?.data as HealthStatus | null) ?? null
    errorMessage.value = apiError?.message ?? '健康检查失败'
  } finally {
    loading.value = false
    checkedAt.value = new Date()
  }
}

onMounted(loadHealth)
</script>

<template>
  <el-card v-loading="loading" shadow="never">
    <template #header>
      <div class="health-header">
        <span class="health-title">系统状态</span>
        <el-button :loading="loading" @click="loadHealth">重新检查</el-button>
      </div>
    </template>

    <el-alert
      v-if="errorMessage"
      class="health-alert"
      type="error"
      :title="errorMessage"
      :closable="false"
      show-icon
    />
    <el-alert
      v-else-if="health"
      class="health-alert"
      type="success"
      title="后端服务运行正常"
      :closable="false"
      show-icon
    />

    <el-descriptions v-if="componentRows.length" :column="1" border>
      <el-descriptions-item v-for="row in componentRows" :key="row.key" :label="row.label">
        <el-tag :type="tagType(row.status)">{{ row.status }}</el-tag>
      </el-descriptions-item>
    </el-descriptions>
    <el-empty v-else-if="!loading" description="暂无组件状态" />

    <p v-if="checkedAt" class="health-time">检查时间：{{ checkedAt.toLocaleString('zh-CN') }}</p>
  </el-card>
</template>

<style scoped>
.health-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.health-title {
  font-size: 18px;
  font-weight: 600;
}

.health-alert {
  margin-bottom: 16px;
}

.health-time {
  margin: 16px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 14px;
}
</style>
