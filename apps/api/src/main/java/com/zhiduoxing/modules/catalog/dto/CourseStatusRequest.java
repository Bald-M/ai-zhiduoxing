package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 启用 / 停用课程（ADM-25）。
 *
 * @param status ENABLED 启用、DISABLED 停用
 */
public record CourseStatusRequest(
        @NotNull @Pattern(regexp = CourseRules.STATUS_PATTERN, message = CourseRules.STATUS_MESSAGE)
                String status) {}
