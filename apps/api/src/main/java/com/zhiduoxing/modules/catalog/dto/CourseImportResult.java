package com.zhiduoxing.modules.catalog.dto;

/**
 * 课程导入结果（ADM-92）。
 *
 * @param importedCourseCount 新增课程数
 * @param importedLessonCount 新增课时数
 */
public record CourseImportResult(int importedCourseCount, int importedLessonCount) {}
