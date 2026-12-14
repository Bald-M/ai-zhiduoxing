package com.zhiduoxing.modules.iam.dto;

import java.util.List;

/**
 * 权限点矩阵中的一行菜单（ADM-76）：只列出该菜单有的操作。
 *
 * @param menuCode 菜单编码
 * @param menuName 菜单名称
 * @param actions 该菜单的操作
 */
public record PermissionMenu(String menuCode, String menuName, List<Action> actions) {

    /**
     * @param permissionId 权限点 ID
     * @param code 权限点编码，如 role:update
     * @param action VIEW、CREATE、UPDATE、DELETE、TOGGLE、IMPORT
     */
    public record Action(long permissionId, String code, String action) {}
}
