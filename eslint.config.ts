import skipFormatting from '@vue/eslint-config-prettier/skip-formatting'
import { defineConfigWithVueTs, vueTsConfigs } from '@vue/eslint-config-typescript'
import pluginVue from 'eslint-plugin-vue'

export default defineConfigWithVueTs(
  {
    name: 'zhiduoxing/files-to-lint',
    files: ['**/*.{ts,mts,tsx,vue}'],
  },
  {
    name: 'zhiduoxing/files-to-ignore',
    ignores: ['**/dist/**', '**/node_modules/**', 'apps/api/**'],
  },
  pluginVue.configs['flat/recommended'],
  vueTsConfigs.recommended,
  // 格式交给 Prettier，ESLint 只管代码质量
  skipFormatting,
)
