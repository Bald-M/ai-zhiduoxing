package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 编辑课程基本信息（ADM-24），不含状态。
 *
 * @param subjectStageId 所属学科阶段；更换后课程排到新阶段最后
 * @param name 课程名，1–100 字，全局唯一
 * @param description 简介，0–500 字
 */
public record CourseUpdateRequest(
        @NotNull Long subjectStageId,
        @NotBlank @Size(max = CourseRules.NAME_MAX_LENGTH) String name,
        @Size(max = CourseRules.DESCRIPTION_MAX_LENGTH) String description) {}
