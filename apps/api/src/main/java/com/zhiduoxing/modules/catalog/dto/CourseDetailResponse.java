package com.zhiduoxing.modules.catalog.dto;

import java.util.List;

/**
 * 课程详情（ADM-22）。
 *
 * @param courseId 课程 ID
 * @param name 课程名
 * @param description 简介，可空
 * @param stage 所属学科阶段
 * @param status ENABLED 启用、DISABLED 停用
 * @param lessons 课时，按课程内顺序
 * @param referencedRoutes 引用该课程的路线，按路线顺序
 */
public record CourseDetailResponse(
        long courseId,
        String name,
        String description,
        StageRef stage,
        String status,
        List<LessonItem> lessons,
        List<RouteRef> referencedRoutes) {

    /**
     * @param lessonId 课时 ID
     * @param name 课时名
     * @param video 视频
     * @param sortOrder 课程内顺序
     * @param hasLearningRecords 派生：是否有学员足迹或已学完记录，有则不能删除
     */
    public record LessonItem(
            long lessonId,
            String name,
            VideoInfo video,
            int sortOrder,
            boolean hasLearningRecords) {}

    /**
     * @param routeId 路线 ID
     * @param routeName 路线名
     */
    public record RouteRef(long routeId, String routeName) {}
}
