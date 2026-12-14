package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * 启用 / 停用学科（ADM-13）。
 *
 * @param status ENABLED 启用、DISABLED 停用
 */
public record SubjectStatusRequest(
        @NotNull
                @Pattern(
                        regexp = SubjectRules.STATUS_PATTERN,
                        message = SubjectRules.STATUS_MESSAGE)
                String status) {}
