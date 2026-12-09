package com.zhiduoxing.testsupport;

import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.error.UniqueConstraintErrorCodes;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** 测试用：登记 uk_sys_role_name，验证唯一约束到业务错误码的映射。 */
@Component
public class ProbeUniqueConstraintErrorCodes implements UniqueConstraintErrorCodes {

    @Override
    public Map<String, ErrorCode> mappings() {
        return Map.of("uk_sys_role_name", ProbeErrorCode.ROLE_NAME_DUPLICATED);
    }

    enum ProbeErrorCode implements ErrorCode {
        ROLE_NAME_DUPLICATED;

        @Override
        public String code() {
            return name();
        }

        @Override
        public HttpStatus httpStatus() {
            return HttpStatus.CONFLICT;
        }

        @Override
        public String defaultMessage() {
            return "角色名已存在";
        }
    }
}
