package com.zhiduoxing.common.web;

import com.zhiduoxing.common.error.ErrorCode;
import com.zhiduoxing.common.error.UniqueConstraintErrorCodes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/** 按约束名把唯一约束冲突映射为业务错误码（API 设计 2.9），供全局异常处理和操作日志得到一致的错误提示。 */
@Component
public class UniqueConstraintErrorResolver {

    private final Map<String, ErrorCode> errorCodes;

    public UniqueConstraintErrorResolver(List<UniqueConstraintErrorCodes> mappings) {
        Map<String, ErrorCode> merged = new HashMap<>();
        mappings.forEach(mapping -> merged.putAll(mapping.mappings()));
        this.errorCodes = Map.copyOf(merged);
    }

    /** 未登记的约束返回空，属于未预期错误。 */
    public Optional<ErrorCode> resolve(DuplicateKeyException ex) {
        String constraint = constraintName(ex);
        return constraint == null
                ? Optional.empty()
                : Optional.ofNullable(errorCodes.get(constraint));
    }

    private static String constraintName(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof PSQLException psql && psql.getServerErrorMessage() != null) {
                return psql.getServerErrorMessage().getConstraint();
            }
        }
        return null;
    }
}
