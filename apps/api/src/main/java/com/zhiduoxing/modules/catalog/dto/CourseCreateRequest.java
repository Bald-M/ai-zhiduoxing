package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增课程（ADM-23）。
 *
 * @param subjectStageId 所属学科阶段，必须存在
 * @param name 课程名，1–100 字，全局唯一
 * @param description 简介，0–500 字
 * @param status ENABLED 启用、DISABLED 停用
 */
public record CourseCreateRequest(
        @NotNull Long subjectStageId,
        @NotBlank @Size(max = CourseRules.NAME_MAX_LENGTH) String name,
        @Size(max = CourseRules.DESCRIPTION_MAX_LENGTH) String description,
        @NotNull @Pattern(regexp = CourseRules.STATUS_PATTERN, message = CourseRules.STATUS_MESSAGE)
                String status) {}
