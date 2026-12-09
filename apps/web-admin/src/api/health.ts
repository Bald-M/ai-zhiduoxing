import { http } from './http'

export type ComponentStatus = 'UP' | 'DOWN'

export interface HealthStatus {
  status: ComponentStatus
  components: Record<string, ComponentStatus>
}

/** 健康检查：页面自行展示失败状态，不弹全局提示。 */
export function fetchHealth() {
  return http.get<HealthStatus>('/health', { silent: true })
}
