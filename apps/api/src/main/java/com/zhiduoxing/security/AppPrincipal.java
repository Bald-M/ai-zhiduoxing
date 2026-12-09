package com.zhiduoxing.security;

/**
 * 学员端已认证主体，Controller 中用 {@code @AuthenticationPrincipal AppPrincipal} 获取。
 *
 * @param studentId 学员 ID
 */
public record AppPrincipal(long studentId) {}
