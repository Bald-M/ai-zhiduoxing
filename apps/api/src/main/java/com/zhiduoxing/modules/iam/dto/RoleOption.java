package com.zhiduoxing.modules.iam.dto;

/**
 * 分配角色时的可选角色（ADM-90）：只含选择所需字段，不需要 role:view。
 *
 * @param roleId 角色 ID
 * @param code 预置角色编码，自定义角色为空
 * @param name 角色名称
 * @param description 说明
 */
public record RoleOption(long roleId, String code, String name, String description) {}
