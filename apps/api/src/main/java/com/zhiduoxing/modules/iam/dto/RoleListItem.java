package com.zhiduoxing.modules.iam.dto;

/**
 * 角色列表项（ADM-74）。
 *
 * @param roleId 角色 ID
 * @param code 预置角色编码，自定义角色为空
 * @param name 角色名称
 * @param description 说明
 * @param isPreset 是否预置角色
 * @param userCount 派生：分配了该角色的用户数，含已停用用户
 */
public record RoleListItem(
        long roleId,
        String code,
        String name,
        String description,
        boolean isPreset,
        int userCount) {}
