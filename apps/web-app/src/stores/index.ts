import { createPinia } from 'pinia'

/** 单独导出 pinia 实例，供组件之外（如请求封装）使用 store。 */
export const pinia = createPinia()
