package com.zhiduoxing.modules.iam.error;

import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.error.UniqueConstraintErrorCodes;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 并发下应用层重名检查漏过时，按唯一约束返回业务错误码。 */
@Component
class IamUniqueConstraintErrorCodes implements UniqueConstraintErrorCodes {

    @Override
    public Map<String, ErrorCode> mappings() {
        return Map.of(
                "uk_sys_role_name", RoleErrorCode.ROLE_NAME_DUPLICATED,
                "uk_sys_user_username", SysUserErrorCode.SYS_USER_USERNAME_DUPLICATED);
    }
}
