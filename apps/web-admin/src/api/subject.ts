import { http } from './http'

export type SubjectStatus = 'ENABLED' | 'DISABLED'

/** ADM-10 学科列表项 */
export interface SubjectListItem {
  subjectId: number
  name: string
  sortOrder: number
  status: SubjectStatus
  /** 学科阶段数 */
  stageCount: number
  /** 其下各阶段的课程总数 */
  courseCount: number
}

/** ADM-10 学科列表（不分页，按排序） */
export function fetchSubjects() {
  return http.get<SubjectListItem[]>('/admin/subjects')
}

/** ADM-11 新增学科；错误由弹窗自行展示 */
export function createSubject(form: { name: string; status: SubjectStatus }) {
  return http.post<{ subjectId: number }>('/admin/subjects', form, { silent: true })
}

/** ADM-12 编辑学科名；错误由弹窗自行展示 */
export function updateSubject(subjectId: number, name: string) {
  return http.put<null>(`/admin/subjects/${subjectId}`, { name }, { silent: true })
}

/** ADM-13 启用 / 停用学科 */
export function updateSubjectStatus(subjectId: number, status: SubjectStatus) {
  return http.patch<null>(`/admin/subjects/${subjectId}/status`, { status })
}

/** ADM-14 学科排序：提交全部学科 ID */
export function reorderSubjects(ids: number[]) {
  return http.put<null>('/admin/subjects/order', { ids })
}

/** ADM-15 删除学科 */
export function deleteSubject(subjectId: number) {
  return http.delete<null>(`/admin/subjects/${subjectId}`)
}
