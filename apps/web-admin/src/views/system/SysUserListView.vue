<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, ref } from 'vue'
import { SUPER_ADMIN_ROLE_CODE } from '@/api/role'
import {
  deleteSysUser,
  fetchSysUsers,
  updateSysUserStatus,
  type SysUserListItem,
} from '@/api/sysUser'
import { IconInfo, IconPlus } from '@/icons'
import { useSessionStore } from '@/stores/session'
import SysUserFormDialog from './components/SysUserFormDialog.vue'
import SysUserPasswordDialog from './components/SysUserPasswordDialog.vue'

/** A13 系统用户（API 设计 ADM-67–73） */
const session = useSessionStore()

const PAGE_SIZE = 10

const users = ref<SysUserListItem[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(true)
const loadFailed = ref(false)
/** 正在启停或删除的用户，防止重复点击 */
const pendingUserId = ref<number | null>(null)

const formVisible = ref(false)
const editingUserId = ref<number | null>(null)
const passwordVisible = ref(false)
const passwordUser = ref<SysUserListItem | null>(null)

const canCreate = computed(() => session.hasPermission('sys_user:create'))
const canUpdate = computed(() => session.hasPermission('sys_user:update'))
const canToggle = computed(() => session.hasPermission('sys_user:toggle'))
const canDelete = computed(() => session.hasPermission('sys_user:delete'))
const operatorIsSuperAdmin = computed(() => session.user?.superAdmin ?? false)

type RowAction = 'edit' | 'disable' | 'enable' | 'resetPassword' | 'delete'

const ACTION_LABELS: Record<RowAction, string> = {
  edit: '编辑',
  disable: '停用',
  enable: '启用',
  resetPassword: '重置密码',
  delete: '删除',
}

function isSuperAdmin(user: SysUserListItem) {
  return user.roles.some((role) => role.code === SUPER_ADMIN_ROLE_CODE)
}

/** 按原型 A13：本人只显示提示；启用的用户可编辑、停用、重置密码，已停用的可编辑、启用、删除 */
function rowActions(user: SysUserListItem): RowAction[] {
  if (user.self || (isSuperAdmin(user) && !operatorIsSuperAdmin.value)) return []
  const enabled = user.status === 'ENABLED'
  const actions: RowAction[] = []
  if (canUpdate.value) actions.push('edit')
  if (canToggle.value) actions.push(enabled ? 'disable' : 'enable')
  if (enabled && canUpdate.value) actions.push('resetPassword')
  if (!enabled && canDelete.value) actions.push('delete')
  return actions
}

function rowHint(user: SysUserListItem) {
  if (user.self) return '不能停用自己'
  if (isSuperAdmin(user) && !operatorIsSuperAdmin.value) return '仅超级管理员可操作'
  return ''
}

/** 停用用户整行弱化 */
function rowClassName({ row }: { row: SysUserListItem }) {
  return row.status === 'DISABLED' ? 'is-disabled' : ''
}

const pad = (value: number) => String(value).padStart(2, '0')

/** 今天 09:02 / 昨天 18:21 / 12-06 14:33 / 跨年显示完整日期 */
function formatLastLogin(value: string | null) {
  if (!value) return '从未登录'
  const time = new Date(value)
  const now = new Date()
  const clock = `${pad(time.getHours())}:${pad(time.getMinutes())}`
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const dayMs = 24 * 60 * 60 * 1000
  if (time.getTime() >= startOfToday) return `今天 ${clock}`
  if (time.getTime() >= startOfToday - dayMs) return `昨天 ${clock}`
  const date = `${pad(time.getMonth() + 1)}-${pad(time.getDate())}`
  if (time.getFullYear() === now.getFullYear()) return `${date} ${clock}`
  return `${time.getFullYear()}-${date}`
}

/** 只采用最后一次请求的结果：快速翻页或保存后刷新时，先发出的请求可能后返回 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  loading.value = true
  loadFailed.value = false
  try {
    const result = await fetchSysUsers({ page: page.value, pageSize: PAGE_SIZE })
    if (seq !== loadSeq) return
    // 删除后当前页可能已空：退回上一页
    if (result.items.length === 0 && page.value > 1) {
      page.value -= 1
      return load()
    }
    users.value = result.items
    total.value = result.total
  } catch {
    if (seq === loadSeq) loadFailed.value = true
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

function changePage(next: number) {
  page.value = next
  load()
}

function openCreate() {
  editingUserId.value = null
  formVisible.value = true
}

async function confirmDanger(message: string, title: string, confirmText: string) {
  return ElMessageBox.confirm(message, title, {
    type: 'warning',
    confirmButtonText: confirmText,
    cancelButtonText: '取消',
  })
    .then(() => true)
    .catch(() => false)
}

async function runAction(user: SysUserListItem, action: RowAction) {
  if (action === 'edit') {
    editingUserId.value = user.userId
    formVisible.value = true
    return
  }
  if (action === 'resetPassword') {
    passwordUser.value = user
    passwordVisible.value = true
    return
  }
  if (
    action === 'disable' &&
    !(await confirmDanger(
      `停用后"${user.realName}"将立即退出并无法登录后台，已留下的操作日志不受影响。确定停用吗？`,
      '停用用户',
      '停用',
    ))
  ) {
    return
  }
  if (
    action === 'delete' &&
    !(await confirmDanger(
      `删除后不可恢复，确定删除"${user.realName}"（账号 ${user.username}）吗？操作日志会保留。`,
      '删除用户',
      '删除',
    ))
  ) {
    return
  }
  pendingUserId.value = user.userId
  try {
    if (action === 'delete') {
      await deleteSysUser(user.userId)
      ElMessage.success('用户已删除')
    } else {
      await updateSysUserStatus(user.userId, action === 'disable' ? 'DISABLED' : 'ENABLED')
      ElMessage.success(action === 'disable' ? '用户已停用' : '用户已启用')
    }
    await load()
  } catch {
    // 错误已由请求封装提示
  } finally {
    pendingUserId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="sys-user-page">
    <header class="sys-user-page__header">
      <div class="sys-user-page__heading">
        <h1 class="sys-user-page__title">系统用户</h1>
        <span class="sys-user-page__desc">
          <template v-if="!loadFailed && !loading">共 {{ total }} 人 · </template>
          后台账号与学员账号相互独立 · 一个用户可以有多个角色，权限取并集
        </span>
      </div>
      <el-button v-if="canCreate" type="primary" class="sys-user-page__create" @click="openCreate">
        <IconPlus :size="16" aria-hidden="true" />
        <span>新增用户</span>
      </el-button>
    </header>

    <section class="sys-user-card">
      <div v-if="loadFailed" class="sys-user-page__state">
        <p class="sys-user-page__state-text">系统用户加载失败</p>
        <el-button @click="load">重新加载</el-button>
      </div>
      <el-table
        v-else
        v-loading="loading"
        :data="users"
        row-key="userId"
        class="sys-user-table"
        :row-class-name="rowClassName"
      >
        <template #empty>
          <el-empty v-if="!loading" description="暂无系统用户" :image-size="80" />
          <span v-else></span>
        </template>
        <el-table-column label="用户" min-width="220">
          <template #default="{ row }">
            <div class="user-cell">
              <span class="user-cell__avatar" :class="{ 'is-self': row.self }" aria-hidden="true">
                {{ row.realName.slice(0, 1) }}
              </span>
              <span class="user-cell__text">
                <span class="user-cell__name">
                  {{ row.realName }}
                  <span v-if="row.self" class="user-cell__self">（我）</span>
                </span>
                <span class="user-cell__account">账号 {{ row.username }}</span>
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="角色" min-width="300">
          <template #default="{ row }">
            <div class="role-tags">
              <span
                v-for="role in row.roles"
                :key="role.roleId"
                class="role-tag"
                :class="{ 'is-super': role.code === SUPER_ADMIN_ROLE_CODE }"
              >
                {{ role.name }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" width="160">
          <template #default="{ row }">
            <span class="cell-muted-when-disabled">{{ formatLastLogin(row.lastLoginAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <span class="status" :class="row.status === 'ENABLED' ? 'is-enabled' : 'is-disabled'">
              {{ row.status === 'ENABLED' ? '启用' : '停用' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" align="right">
          <template #default="{ row }">
            <span v-if="rowHint(row)" class="row-hint">{{ rowHint(row) }}</span>
            <div v-else class="row-actions">
              <el-button
                v-for="action in rowActions(row)"
                :key="action"
                link
                :type="action === 'delete' ? 'danger' : 'primary'"
                :disabled="pendingUserId === row.userId"
                @click="runAction(row, action)"
              >
                {{ ACTION_LABELS[action] }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!loadFailed && total > PAGE_SIZE" class="sys-user-page__pager">
        <el-pagination
          layout="prev, pager, next"
          :total="total"
          :page-size="PAGE_SIZE"
          :current-page="page"
          @current-change="changePage"
        />
      </div>
    </section>

    <p class="sys-user-page__hint">
      <IconInfo :size="14" aria-hidden="true" />
      <span
        >停用后该账号立即无法登录后台；已留下的操作日志不受影响。超级管理员不能停用或删除自己。</span
      >
    </p>

    <SysUserFormDialog
      v-model="formVisible"
      :user-id="editingUserId"
      :operator-is-super-admin="operatorIsSuperAdmin"
      @saved="load"
    />
    <SysUserPasswordDialog v-model="passwordVisible" :user="passwordUser" />
  </div>
</template>

<style scoped>
.sys-user-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sys-user-page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.sys-user-page__heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
  min-width: 0;
}

.sys-user-page__title {
  margin: 0;
  color: #14231e;
  font-size: 24px;
  font-weight: 700;
  line-height: 36px;
  white-space: nowrap;
}

.sys-user-page__desc {
  color: #5c6a64;
  font-size: 14px;
  line-height: 20px;
}

.sys-user-page__create {
  height: 36px;
  padding: 0 16px;
  border-radius: 8px;
  font-weight: 600;
}

.sys-user-page__create :deep(> span) {
  gap: 6px;
}

.sys-user-card {
  box-sizing: border-box;
  padding: 12px 20px;
  border: 1px solid #e6ebe8;
  border-radius: 12px;
  background: #fff;
}

.sys-user-page__state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 240px;
}

.sys-user-page__state-text {
  margin: 0;
  color: #5c6a64;
  font-size: 14px;
}

.sys-user-table {
  --el-table-header-bg-color: #f6f8f7;
  --el-table-border-color: #eef1ef;
  --el-table-row-hover-bg-color: #fafbfa;
}

.sys-user-table :deep(th.el-table__cell) {
  height: 40px;
  color: #5c6a64;
  font-size: 13px;
  font-weight: 600;
}

.sys-user-table :deep(th.el-table__cell:first-child) {
  border-top-left-radius: 8px;
  border-bottom-left-radius: 8px;
}

.sys-user-table :deep(th.el-table__cell:last-child) {
  border-top-right-radius: 8px;
  border-bottom-right-radius: 8px;
}

.sys-user-table :deep(td.el-table__cell) {
  height: 64px;
}

.sys-user-table :deep(.el-table__inner-wrapper::before) {
  display: none;
}

.sys-user-table :deep(.el-table__row:last-child td.el-table__cell) {
  border-bottom: 0;
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.user-cell__avatar {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: #eef1ef;
  color: #3a4843;
  font-size: 14px;
  font-weight: 600;
}

.user-cell__avatar.is-self {
  background: #e3f1ea;
  color: #0e7c5a;
}

.user-cell__text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.user-cell__name {
  color: #14231e;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.user-cell__self {
  margin-left: 4px;
  color: #8a9690;
  font-size: 12px;
  font-weight: 400;
}

.user-cell__account {
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.role-tag {
  padding: 2px 8px;
  border-radius: 4px;
  background: #eef1ef;
  color: #3a4843;
  font-size: 12px;
  line-height: 18px;
}

.role-tag.is-super {
  background: #14231e;
  color: #fff;
  font-weight: 600;
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.status::before {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  content: '';
}

.status.is-enabled {
  color: #14231e;
}

.status.is-enabled::before {
  background: #0e7c5a;
}

.status.is-disabled {
  color: #8a9690;
}

.status.is-disabled::before {
  background: #b4beb9;
}

/* 停用用户整行弱化（原型 A13） */
.sys-user-table :deep(.is-disabled) .user-cell__name,
.sys-user-table :deep(.is-disabled) .cell-muted-when-disabled {
  color: #8a9690;
}

.sys-user-table :deep(.is-disabled) .role-tag {
  background: #f6f8f7;
  color: #8a9690;
}

.row-hint {
  color: #b4beb9;
  font-size: 13px;
}

.row-actions {
  display: inline-flex;
  gap: 4px;
}

.row-actions .el-button {
  font-weight: 600;
}

.sys-user-page__pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
}

.sys-user-page__hint {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  color: #8a9690;
  font-size: 12px;
  line-height: 18px;
}
</style>
