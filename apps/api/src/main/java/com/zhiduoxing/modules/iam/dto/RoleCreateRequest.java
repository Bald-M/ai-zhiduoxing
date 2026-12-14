package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * 新增角色（ADM-77）。
 *
 * @param name 角色名称，1–32 字，唯一
 * @param description 说明，最多 200 字，可空
 * @param permissionIds 授予的权限点 ID，可为空数组，最多 500 个且不重复（API 设计 2.7）
 */
public record RoleCreateRequest(
        @NotBlank @Size(max = 32) String name,
        @Size(max = 200) String description,
        @NotNull @Size(max = 500) @UniqueElements List<@NotNull Long> permissionIds) {}
