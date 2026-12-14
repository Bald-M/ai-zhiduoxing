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

/** ADM-16 学科阶段列表项 */
export interface SubjectStageListItem {
  subjectStageId: number
  /** 派生：学科内按排序的序号，从 1 开始 */
  stageNo: number
  name: string
  sortOrder: number
  /** 以下数量均含停用的课程和题目 */
  courseCount: number
  practiceQuestionCount: number
  interviewQuestionCount: number
}

/** ADM-16 学科阶段列表（不分页，按排序） */
export function fetchSubjectStages(subjectId: number) {
  return http.get<SubjectStageListItem[]>(`/admin/subjects/${subjectId}/stages`)
}

/** ADM-17 新增学科阶段；错误由弹窗自行展示 */
export function createSubjectStage(subjectId: number, name: string) {
  return http.post<{ subjectStageId: number }>(
    `/admin/subjects/${subjectId}/stages`,
    { name },
    { silent: true },
  )
}

/** ADM-18 编辑学科阶段名；错误由弹窗自行展示 */
export function updateSubjectStage(stageId: number, name: string) {
  return http.put<null>(`/admin/subject-stages/${stageId}`, { name }, { silent: true })
}

/** ADM-19 学科阶段排序：提交该学科全部阶段 ID */
export function reorderSubjectStages(subjectId: number, ids: number[]) {
  return http.put<null>(`/admin/subjects/${subjectId}/stages/order`, { ids })
}

/** ADM-20 删除学科阶段；被拒原因由页面弹窗展示 */
export function deleteSubjectStage(stageId: number) {
  return http.delete<null>(`/admin/subject-stages/${stageId}`, { silent: true })
}
