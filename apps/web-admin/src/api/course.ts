import type { PageResult } from '@zhiduoxing/shared'
import { http } from './http'

export type CourseStatus = 'ENABLED' | 'DISABLED'

/** 学科阶段引用（API 设计 2.2），展示为"大模型 · 第 3 阶段" */
export interface StageRef {
  subjectId: number
  subjectName: string
  subjectStageId: number
  /** 派生：阶段在学科内的序号，从 1 开始 */
  stageNo: number
  stageName: string
}

/** 课时视频（API 设计 2.2） */
export interface VideoInfo {
  bvid: string
  /** 为空表示整个视频 */
  pageNo: number | null
  /** 派生：B 站视频地址 */
  videoUrl: string
}

/** ADM-21 课程列表项 */
export interface CourseListItem {
  courseId: number
  name: string
  description: string | null
  stage: StageRef
  lessonCount: number
  /** 派生：引用该课程的路线数 */
  referencedRouteCount: number
  status: CourseStatus
  sortOrder: number
}

/** ADM-21 统计：全部课程数，不受筛选影响 */
export interface CourseListSummary {
  allCount: number
}

export interface CourseListQuery {
  keyword?: string
  subjectId?: number
  subjectStageId?: number
  status?: CourseStatus
  page: number
  pageSize: number
}

/** ADM-21 课程列表（分页，按学科、阶段、课程顺序） */
export function fetchCourses(query: CourseListQuery) {
  return http.get<PageResult<CourseListItem, CourseListSummary>>('/admin/courses', {
    params: query,
  })
}

export interface LessonItem {
  lessonId: number
  name: string
  video: VideoInfo
  sortOrder: number
  /** 派生：有学员足迹或已学完记录，不能删除 */
  hasLearningRecords: boolean
}

/** ADM-22 课程详情 */
export interface CourseDetail {
  courseId: number
  name: string
  description: string | null
  stage: StageRef
  status: CourseStatus
  lessons: LessonItem[]
  referencedRoutes: { routeId: number; routeName: string }[]
}

/** ADM-22 课程详情（含课时、被引用路线）；加载失败由页面展示 */
export function fetchCourse(courseId: number) {
  return http.get<CourseDetail>(`/admin/courses/${courseId}`, { silent: true })
}

export interface CourseForm {
  subjectStageId: number
  name: string
  description: string
}

/** ADM-23 新增课程；错误由表单自行展示 */
export function createCourse(form: CourseForm & { status: CourseStatus }) {
  return http.post<{ courseId: number }>('/admin/courses', form, { silent: true })
}

/** ADM-24 编辑课程基本信息；更换阶段时返回受影响的路线数 */
export function updateCourse(courseId: number, form: CourseForm) {
  return http.put<{ affectedRouteCount: number }>(`/admin/courses/${courseId}`, form, {
    silent: true,
  })
}

/** ADM-25 启用 / 停用课程 */
export function updateCourseStatus(courseId: number, status: CourseStatus) {
  return http.patch<null>(`/admin/courses/${courseId}/status`, { status })
}

/** ADM-26 课程排序：提交该阶段全部课程 ID */
export function reorderCourses(subjectStageId: number, ids: number[]) {
  return http.put<null>(`/admin/subject-stages/${subjectStageId}/courses/order`, { ids })
}

/** ADM-27 删除课程；被拒原因由页面弹窗展示 */
export function deleteCourse(courseId: number) {
  return http.delete<null>(`/admin/courses/${courseId}`, { silent: true })
}

export interface LessonForm {
  name: string
  /** BV 号或 B 站视频地址 */
  video: string
  pageNo: number | null
}

/** ADM-28 新增课时；错误由行内表单自行展示 */
export function createLesson(courseId: number, form: LessonForm) {
  return http.post<{ lessonId: number }>(`/admin/courses/${courseId}/lessons`, form, {
    silent: true,
  })
}

/** ADM-29 编辑课时；错误由行内表单自行展示 */
export function updateLesson(lessonId: number, form: LessonForm) {
  return http.put<null>(`/admin/lessons/${lessonId}`, form, { silent: true })
}

/** ADM-30 课时排序：提交该课程全部课时 ID */
export function reorderLessons(courseId: number, ids: number[]) {
  return http.put<null>(`/admin/courses/${courseId}/lessons/order`, { ids })
}

/** ADM-31 删除课时；被拒原因由页面弹窗展示 */
export function deleteLesson(lessonId: number) {
  return http.delete<null>(`/admin/lessons/${lessonId}`, { silent: true })
}

/** ADM-91 下载课程导入模板 */
export function downloadCourseImportTemplate() {
  return http.download('/admin/courses/import-template')
}

/** ADM-92 导入结果 */
export interface CourseImportResult {
  importedCourseCount: number
  importedLessonCount: number
}

/** ADM-92 课程 Excel 导入；失败行（errors[].row）由导入弹窗展示 */
export function importCourses(file: File) {
  const form = new FormData()
  form.append('file', file)
  return http.post<CourseImportResult>('/admin/courses/imports', form, {
    silent: true,
    timeout: 60_000,
  })
}

/** ADM-86 学科及其阶段（含停用学科），用于所属阶段选择与筛选 */
export interface SubjectOption {
  subjectId: number
  name: string
  status: CourseStatus
  stages: { subjectStageId: number; stageNo: number; name: string }[]
}

export function fetchSubjectOptions() {
  return http.get<SubjectOption[]>('/admin/options/subjects', { silent: true })
}
