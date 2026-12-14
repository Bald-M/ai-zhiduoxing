package com.zhiduoxing.modules.iam.dto;

import java.util.List;

/**
 * 当前登录的系统用户（ADM-03 CurrentUser）。
 *
 * @param id 系统用户 ID
 * @param username 登录账号
 * @param realName 姓名
 * @param roles 角色
 * @param superAdmin 是否超级管理员
 * @param permissions 权限点编码；超级管理员为全部权限点
 */
public record CurrentUserResponse(
        long id,
        String username,
        String realName,
        List<RoleSummary> roles,
        boolean superAdmin,
        List<String> permissions) {}
