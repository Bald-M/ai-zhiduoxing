package com.zhiduoxing.modules.catalog.dto;

/**
 * 课程列表项（ADM-21）。
 *
 * @param courseId 课程 ID
 * @param name 课程名
 * @param description 简介，可空
 * @param stage 所属学科阶段
 * @param lessonCount 派生：课时数
 * @param referencedRouteCount 派生：引用该课程的路线数
 * @param status ENABLED 启用、DISABLED 停用
 * @param sortOrder 阶段内顺序
 */
public record CourseListItem(
        long courseId,
        String name,
        String description,
        StageRef stage,
        int lessonCount,
        int referencedRouteCount,
        String status,
        int sortOrder) {}
