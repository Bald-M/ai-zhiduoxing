package com.zhiduoxing.security;

import java.util.Set;

/**
 * 后台已认证主体，即存放在 Redis 中的后台会话：登录时写入用户权限并集（架构 4.2 M2）。 Controller 中用 {@code @AuthenticationPrincipal
 * AdminPrincipal} 获取。
 *
 * @param userId 系统用户 ID
 * @param superAdmin 是否超级管理员（拥有全部权限点，由程序识别）
 * @param permissions 权限点编码，如 course:update
 */
public record AdminPrincipal(long userId, boolean superAdmin, Set<String> permissions) {

    public boolean hasPermission(String permission) {
        return superAdmin || permissions.contains(permission);
    }
}
