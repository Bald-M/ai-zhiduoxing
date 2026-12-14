package com.zhiduoxing.modules.iam.dto;

/**
 * 当前用户拥有的角色。
 *
 * @param roleId 角色 ID
 * @param name 角色名称
 * @param code 预置角色编码，自定义角色为空
 */
public record RoleSummary(long roleId, String name, String code) {}
