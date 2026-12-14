package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 新增学科（ADM-11）。
 *
 * @param name 学科名，1–32 字，全局唯一
 * @param status ENABLED 启用、DISABLED 停用，必填
 */
public record SubjectCreateRequest(
        @NotBlank @Size(max = SubjectRules.NAME_MAX_LENGTH) String name,
        @NotNull
                @Pattern(
                        regexp = SubjectRules.STATUS_PATTERN,
                        message = SubjectRules.STATUS_MESSAGE)
                String status) {}
