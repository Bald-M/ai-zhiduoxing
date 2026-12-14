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
  {
    // 管理后台图标统一从 src/icons 引入，便于集中管理
    name: 'zhiduoxing/admin-icons',
    files: ['apps/web-admin/src/**/*.{ts,vue}'],
    ignores: ['apps/web-admin/src/icons/**'],
    rules: {
      'no-restricted-imports': [
        'error',
        { paths: [{ name: 'lucide-vue-next', message: '请从 @/icons 引入图标' }] },
      ],
    },
  },
  // 格式交给 Prettier，ESLint 只管代码质量
  skipFormatting,
)
