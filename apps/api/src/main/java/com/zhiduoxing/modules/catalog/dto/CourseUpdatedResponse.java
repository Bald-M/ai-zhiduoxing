package com.zhiduoxing.modules.catalog.dto;

/**
 * @param affectedRouteCount 更换学科阶段时，引用该课程的路线数（面试范围会随之变化）；未换阶段为 0
 */
public record CourseUpdatedResponse(int affectedRouteCount) {}
