package com.zhiduoxing.modules.iam.dto;

/**
 * 系统用户选项（ADM-88），含已停用的用户，用于操作日志按操作人筛选。
 *
 * @param userId 系统用户 ID
 * @param realName 姓名
 * @param username 登录账号
 */
public record SysUserOption(long userId, String realName, String username) {}
