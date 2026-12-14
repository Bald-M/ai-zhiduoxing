package com.zhiduoxing.modules.iam.dto;

import java.util.List;

/**
 * 角色详情（ADM-75）。
 *
 * @param roleId 角色 ID
 * @param code 预置角色编码，自定义角色为空
 * @param name 角色名称
 * @param description 说明
 * @param isPreset 是否预置角色
 * @param permissionIds 已授予的权限点 ID；超级管理员角色为全部
 * @param users 派生：使用该角色的用户
 */
public record RoleDetailResponse(
        long roleId,
        String code,
        String name,
        String description,
        boolean isPreset,
        List<Long> permissionIds,
        List<RoleUser> users) {

    /** 使用该角色的用户。 */
    public record RoleUser(long userId, String realName) {}
}
