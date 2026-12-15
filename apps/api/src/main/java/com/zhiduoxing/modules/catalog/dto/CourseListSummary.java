package com.zhiduoxing.modules.catalog.dto;

/**
 * 课程列表统计（ADM-21 summary）。
 *
 * @param allCount 全部课程数，不受筛选影响
 */
public record CourseListSummary(long allCount) {}
