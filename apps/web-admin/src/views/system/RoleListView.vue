<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { fetchCurrentUser } from '@/api/auth'
import {
  SUPER_ADMIN_ROLE_CODE,
  deleteRole,
  fetchPermissionMatrix,
  fetchRole,
  fetchRoles,
  updateRolePermissions,
  type PermissionAction,
  type PermissionMenu,
  type RoleDetail,
  type RoleListItem,
} from '@/api/role'
import { IconChevronRight, IconInfo, IconLock, IconPencil, IconPlus, IconTrash } from '@/icons'
import { useSessionStore } from '@/stores/session'
import RoleFormDialog from './components/RoleFormDialog.vue'

/** A14 角色管理：左侧角色列表，右侧"菜单 × 操作"权限矩阵（API 设计 ADM-74–80） */
const session = useSessionStore()
const router = useRouter()

const ACTION_COLUMNS: { action: PermissionAction; label: string }[] = [
  { action: 'VIEW', label: '查看' },
  { action: 'CREATE', label: '新增' },
  { action: 'UPDATE', label: '编辑' },
  { action: 'DELETE', label: '删除' },
  { action: 'TOGGLE', label: '启用停用' },
  { action: 'IMPORT', label: '导入' },
]

const roles = ref<RoleListItem[]>([])
const matrix = ref<PermissionMenu[]>([])
const listLoading = ref(true)
const listFailed = ref(false)

const selectedRoleId = ref<number | null>(null)
const detail = ref<RoleDetail | null>(null)
const detailLoading = ref(false)
const detailFailed = ref(false)
/** 当前勾选的权限点；与 detail.permissionIds 不同即为未保存 */
const checkedIds = ref(new Set<number>())
const saving = ref(false)

const dialogVisible = ref(false)
const editingRole = ref<RoleDetail | null>(null)

const canCreate = computed(() => session.hasPermission('role:create'))
const canUpdate = computed(() => session.hasPermission('role:update'))
const canDelete = computed(() => session.hasPermission('role:delete'))
const isSuperAdminRole = computed(() => detail.value?.code === SUPER_ADMIN_ROLE_CODE)
/** 超级管理员角色固定拥有全部权限；没有编辑权限时只读 */
const matrixReadonly = computed(() => isSuperAdminRole.value || !canUpdate.value)
const presetRoles = computed(() => roles.value.filter((role) => role.isPreset))
const customRoles = computed(() => roles.value.filter((role) => !role.isPreset))

const dirty = computed(() => {
  if (!detail.value) return false
  const saved = detail.value.permissionIds
  return saved.length !== checkedIds.value.size || saved.some((id) => !checkedIds.value.has(id))
})

const subtitle = computed(() => {
  const role = detail.value
  if (!role) return ''
  const parts: string[] = []
  if (role.description) parts.push(role.description)
  if (role.isPreset) parts.push('预置角色不能删除')
  parts.push(
    role.users.length > 0
      ? `${role.users.length} 人使用此角色：${role.users.map((user) => user.realName).join('、')}`
      : '暂无用户使用此角色',
  )
  return parts.join(' · ')
})

function roleMeta(role: RoleListItem) {
  return `${role.isPreset ? '预置' : '自定义'} · ${role.userCount} 人`
}

function actionOf(menu: PermissionMenu, action: PermissionAction) {
  return menu.actions.find((item) => item.action === action)
}

/** 该菜单有的操作全部勾选时整行高亮（原型 A14） */
function isMenuFullyChecked(menu: PermissionMenu) {
  return menu.actions.every((item) => checkedIds.value.has(item.permissionId))
}

/** 勾选任一操作自动勾选"查看"；取消"查看"时同一菜单的其他操作一并取消（Q11） */
function toggle(menu: PermissionMenu, action: PermissionAction, checked: boolean) {
  const next = new Set(checkedIds.value)
  const target = actionOf(menu, action)
  if (!target) return
  const view = actionOf(menu, 'VIEW')
  if (checked) {
    next.add(target.permissionId)
    if (view) next.add(view.permissionId)
  } else if (action === 'VIEW') {
    menu.actions.forEach((item) => next.delete(item.permissionId))
  } else {
    next.delete(target.permissionId)
  }
  checkedIds.value = next
}

async function confirmDiscard() {
  if (!dirty.value) return true
  return ElMessageBox.confirm('当前角色的权限还没有保存，确定放弃修改吗？', '放弃修改', {
    type: 'warning',
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑',
  })
    .then(() => true)
    .catch(() => false)
}

async function loadList(preferredRoleId?: number) {
  listLoading.value = true
  listFailed.value = false
  try {
    const [roleList, permissionMatrix] = await Promise.all([
      fetchRoles(),
      matrix.value.length > 0 ? Promise.resolve(matrix.value) : fetchPermissionMatrix(),
    ])
    roles.value = roleList
    matrix.value = permissionMatrix
    const keep = roleList.find((role) => role.roleId === (preferredRoleId ?? selectedRoleId.value))
    const target = keep ?? roleList[0]
    if (target) {
      await loadDetail(target.roleId)
    } else {
      selectedRoleId.value = null
      detail.value = null
    }
  } catch {
    listFailed.value = true
  } finally {
    listLoading.value = false
  }
}

async function loadDetail(roleId: number) {
  selectedRoleId.value = roleId
  detailLoading.value = true
  detailFailed.value = false
  try {
    const role = await fetchRole(roleId)
    // 连续切换角色时只采用最后一次选择的结果
    if (roleId !== selectedRoleId.value) return
    detail.value = role
    checkedIds.value = new Set(role.permissionIds)
  } catch {
    if (roleId !== selectedRoleId.value) return
    detail.value = null
    detailFailed.value = true
  } finally {
    if (roleId === selectedRoleId.value) detailLoading.value = false
  }
}

async function selectRole(roleId: number) {
  if (roleId === selectedRoleId.value || !(await confirmDiscard())) return
  await loadDetail(roleId)
}

async function savePermissions() {
  if (!detail.value) return
  saving.value = true
  try {
    await updateRolePermissions(detail.value.roleId, [...checkedIds.value])
    ElMessage.success('权限已保存，使用该角色的用户立即生效')
    await loadDetail(detail.value.roleId)
    // 当前账号也可能使用此角色：同步菜单和按钮的显隐；失去本页权限时交给路由守卫改去有权限的页面
    session.setUser(await fetchCurrentUser())
    if (!session.hasPermission('role:view')) await router.replace({ path: '/' })
  } catch {
    // 错误已由请求封装提示
  } finally {
    saving.value = false
  }
}

async function openCreate() {
  if (!(await confirmDiscard())) return
  editingRole.value = null
  dialogVisible.value = true
}

async function openEdit() {
  // 保存名称后会重新加载角色详情，未保存的勾选会丢失
  if (!(await confirmDiscard())) return
  editingRole.value = detail.value
  dialogVisible.value = true
}

async function onSaved(roleId: number) {
  await loadList(roleId)
}

async function removeRole() {
  const role = detail.value
  if (!role) return
  const confirmed = await ElMessageBox.confirm(
    `删除后不可恢复，确定删除角色"${role.name}"吗？`,
    '删除角色',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false)
  if (!confirmed) return
  try {
    await deleteRole(role.roleId)
    ElMessage.success('角色已删除')
    selectedRoleId.value = null
    await loadList()
  } catch {
    // 预置角色、有人使用等错误已由请求封装提示
  }
}

onBeforeRouteLeave(() => confirmDiscard())

onMounted(() => loadList())
</script>

<template>
  <div class="role-page">
    <header class="role-page__header">
      <div class="role-page__heading">
        <h1 class="role-page__title">角色管理</h1>
        <span class="role-page__desc">权限控制到菜单和操作，不区分数据范围</span>
      </div>
      <el-button v-if="canCreate" type="primary" class="role-page__create" @click="openCreate">
        <IconPlus :size="16" aria-hidden="true" />
        <span>新增角色</span>
      </el-button>
    </header>

    <div v-if="listFailed" class="role-card role-page__state">
      <p class="role-page__state-text">角色列表加载失败</p>
      <el-button @click="loadList()">重新加载</el-button>
    </div>

    <div v-else v-loading="listLoading && roles.length === 0" class="role-page__body">
      <nav class="role-card role-list" aria-label="角色列表">
        <el-empty v-if="!listLoading && roles.length === 0" description="暂无角色" />
        <template v-for="(group, index) in [presetRoles, customRoles]" :key="index">
          <div v-if="index === 1 && group.length > 0" class="role-list__divider"></div>
          <button
            v-for="role in group"
            :key="role.roleId"
            type="button"
            class="role-list__item"
            :class="{ 'is-active': role.roleId === selectedRoleId }"
            @click="selectRole(role.roleId)"
          >
            <span class="role-list__text">
              <span class="role-list__name">{{ role.name }}</span>
              <span class="role-list__meta">{{ roleMeta(role) }}</span>
            </span>
            <IconChevronRight
              v-if="role.roleId === selectedRoleId"
              class="role-list__icon is-active"
              :size="16"
              aria-hidden="true"
            />
            <IconLock
              v-else-if="role.code === SUPER_ADMIN_ROLE_CODE"
              class="role-list__icon"
              :size="16"
              aria-label="拥有全部权限"
            />
          </button>
        </template>
      </nav>

      <section v-loading="detailLoading" class="role-card role-detail">
        <div v-if="detailFailed" class="role-page__state">
          <p class="role-page__state-text">角色详情加载失败</p>
          <el-button v-if="selectedRoleId !== null" @click="loadDetail(selectedRoleId)">
            重新加载
          </el-button>
        </div>

        <template v-else-if="detail">
          <div class="role-detail__header">
            <div class="role-detail__heading">
              <h2 class="role-detail__title">{{ detail.name }} 的权限</h2>
              <p class="role-detail__subtitle">{{ subtitle }}</p>
            </div>
            <div class="role-detail__actions">
              <el-button v-if="canUpdate" text @click="openEdit">
                <IconPencil :size="14" aria-hidden="true" />
                <span class="role-detail__action-text">编辑</span>
              </el-button>
              <el-button
                v-if="canDelete && !detail.isPreset"
                text
                type="danger"
                @click="removeRole"
              >
                <IconTrash :size="14" aria-hidden="true" />
                <span class="role-detail__action-text">删除</span>
              </el-button>
              <el-button
                v-if="canUpdate && !isSuperAdminRole"
                type="primary"
                :loading="saving"
                :disabled="!dirty"
                @click="savePermissions"
              >
                保存权限
              </el-button>
            </div>
          </div>

          <div class="permission-matrix" role="table" aria-label="权限矩阵">
            <div class="permission-matrix__row is-head" role="row">
              <span class="permission-matrix__menu" role="columnheader">菜单</span>
              <span
                v-for="column in ACTION_COLUMNS"
                :key="column.action"
                class="permission-matrix__cell"
                role="columnheader"
              >
                {{ column.label }}
              </span>
            </div>
            <div
              v-for="menu in matrix"
              :key="menu.menuCode"
              class="permission-matrix__row"
              :class="{ 'is-full': isMenuFullyChecked(menu) }"
              role="row"
            >
              <span class="permission-matrix__menu" role="cell">{{ menu.menuName }}</span>
              <span
                v-for="column in ACTION_COLUMNS"
                :key="column.action"
                class="permission-matrix__cell"
                role="cell"
              >
                <el-checkbox
                  v-if="actionOf(menu, column.action)"
                  :model-value="checkedIds.has(actionOf(menu, column.action)!.permissionId)"
                  :disabled="matrixReadonly"
                  :aria-label="`${menu.menuName}-${column.label}`"
                  @change="
                    (value: string | number | boolean) =>
                      toggle(menu, column.action, Boolean(value))
                  "
                />
                <span v-else class="permission-matrix__none" aria-label="无此操作">—</span>
              </span>
            </div>
          </div>

          <p class="role-detail__hint">
            <IconInfo :size="14" aria-hidden="true" />
            <span>
              <template v-if="isSuperAdminRole">超级管理员拥有全部权限，不可修改；</template>
              "—" 表示该菜单没有这个操作；勾选任一操作会自动勾选"查看"
            </span>
          </p>
        </template>
      </section>
    </div>

    <RoleFormDialog v-model="dialogVisible" :role="editingRole" @saved="onSaved" />
  </div>
</template>

<style scoped>
.role-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 100%;
}

.role-page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.role-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.role-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
}

.role-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.role-page__create {
  gap: 6px;
  height: 36px;
  padding: 0 16px;
  border-radius: 8px;
  font-weight: 600;
}

.role-page__create :deep(> span) {
  gap: 6px;
}

.role-page__body {
  display: grid;
  flex: 1;
  grid-template-columns: 264px minmax(0, 1fr);
  gap: 16px;
  min-height: 600px;
}

.role-card {
  box-sizing: border-box;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.role-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 320px;
}

.role-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.role-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
}

.role-list__divider {
  height: 1px;
  margin: 0 0 4px;
  background: #eef1ef;
}

.role-list__item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-sizing: border-box;
  width: 100%;
  height: 60px;
  padding: 0 12px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.role-list__item:hover {
  background: #f6f8f7;
}

.role-list__item.is-active {
  background: #e3f1ea;
}

.role-list__item:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -2px;
}

.role-list__text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.role-list__name {
  overflow: hidden;
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.role-list__meta {
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}

.is-active .role-list__name {
  color: #0e7c5a;
}

.is-active .role-list__meta {
  color: #3a4843;
}

.role-list__icon {
  flex-shrink: 0;
  color: #b4beb9;
}

.role-list__icon.is-active {
  color: #0e7c5a;
}

.role-detail {
  display: flex;
  flex-direction: column;
  padding: 24px;
}

.role-detail__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.role-detail__heading {
  min-width: 0;
}

.role-detail__title {
  margin: 0;
  color: #14231e;
  font-size: 16px;
  font-weight: 700;
  line-height: 24px;
}

.role-detail__subtitle {
  margin: 4px 0 0;
  color: #5c6a64;
  font-size: 13px;
  line-height: 20px;
}

.role-detail__actions {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 4px;
}

.role-detail__actions .el-button--primary {
  height: 36px;
  margin-left: 8px;
  padding: 0 16px;
  border-radius: 8px;
  font-weight: 600;
}

.role-detail__action-text {
  margin-left: 4px;
}

.permission-matrix {
  display: flex;
  flex-direction: column;
}

.permission-matrix__row {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) repeat(6, 80px);
  align-items: center;
  height: 42px;
  padding: 0 12px;
  border-radius: 8px;
  color: #3a4843;
  font-size: 14px;
}

.permission-matrix__row.is-head {
  height: 40px;
  margin-bottom: 4px;
  background: #f6f8f7;
  color: #5c6a64;
  font-size: 13px;
}

.permission-matrix__row.is-full {
  background: #f3f8f5;
  color: #14231e;
  font-weight: 600;
}

.permission-matrix__cell {
  display: flex;
  justify-content: center;
}

/* 原型 A14 的勾选框为 18px：整体放大 Element Plus 的 14px 勾选框，保持勾号比例；未勾选描边更明显 */
.permission-matrix__cell :deep(.el-checkbox__inner) {
  border-color: #b4beb9;
  transform: scale(1.2857);
}

.permission-matrix__cell :deep(.el-checkbox__input.is-checked .el-checkbox__inner) {
  border-color: var(--el-color-primary);
}

.permission-matrix__none {
  color: #c4ccc8;
}

.role-detail__hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: auto 0 0;
  padding-top: 24px;
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}
</style>
