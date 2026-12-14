package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑学科（ADM-12），只改学科名。
 *
 * @param name 学科名，1–32 字，全局唯一
 */
public record SubjectUpdateRequest(
        @NotBlank @Size(max = SubjectRules.NAME_MAX_LENGTH) String name) {}
