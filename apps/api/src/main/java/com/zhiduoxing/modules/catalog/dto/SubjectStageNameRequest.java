package com.zhiduoxing.modules.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增 / 编辑学科阶段（ADM-17、ADM-18），只有阶段名。
 *
 * @param name 阶段名，1–64 字，学科内唯一
 */
public record SubjectStageNameRequest(
        @NotBlank @Size(max = SubjectRules.STAGE_NAME_MAX_LENGTH) String name) {}
