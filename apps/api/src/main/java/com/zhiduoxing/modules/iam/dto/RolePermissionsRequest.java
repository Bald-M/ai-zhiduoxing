package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * 配置角色权限（ADM-79）。
 *
 * @param permissionIds 授予的全部权限点 ID，可为空数组，最多 500 个且不重复（API 设计 2.7）；缺少"查看"时由服务端补上
 */
public record RolePermissionsRequest(
        @NotNull @Size(max = 500) @UniqueElements List<@NotNull Long> permissionIds) {}
