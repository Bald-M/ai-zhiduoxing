package com.zhiduoxing.modules.iam.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * 编辑系统用户（ADM-70）：登录账号可以修改，规则同新增（已确认 A7）；状态走 ADM-71。
 *
 * @param username 登录账号，4–32 位字母、数字、下划线，唯一
 * @param realName 姓名，1–32 字
 * @param roleIds 角色 ID，1–500 个且不重复，整体替换
 */
public record SysUserUpdateRequest(
        @NotBlank
                @Pattern(
                        regexp = SysUserRules.USERNAME_PATTERN,
                        message = SysUserRules.USERNAME_MESSAGE)
                String username,
        @NotBlank @Size(max = 32) String realName,
        @NotEmpty @Size(max = 500) @UniqueElements List<@NotNull Long> roleIds) {}
