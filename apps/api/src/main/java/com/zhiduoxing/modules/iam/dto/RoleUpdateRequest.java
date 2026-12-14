package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 编辑角色名称与说明（ADM-78）。
 *
 * @param name 角色名称，1–32 字，唯一
 * @param description 说明，最多 200 字，可空
 */
public record RoleUpdateRequest(
        @NotBlank @Size(max = 32) String name, @Size(max = 200) String description) {}
