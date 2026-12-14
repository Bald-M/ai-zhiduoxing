package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 后台登录请求（ADM-01）。账号格式不在此校验：格式不符的账号同样按"账号或密码错误"处理。
 *
 * @param username 登录账号，1–32 位
 * @param password 密码，1–64 位
 */
public record AdminLoginRequest(
        @NotBlank @Size(max = 32) String username, @NotBlank @Size(max = 64) String password) {}
