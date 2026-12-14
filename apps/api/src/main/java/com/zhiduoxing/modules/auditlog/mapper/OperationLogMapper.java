package com.zhiduoxing.modules.auditlog.mapper;

import com.zhiduoxing.modules.auditlog.service.OperationLogRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OperationLogMapper {

    /** client_ip 为 inet 类型，需显式转换。 */
    @Insert(
            """
            INSERT INTO sys_operation_log (operator_id, operator_name, module, operation_type,
                target_type, target_id, target_desc, result, result_message, client_ip)
            VALUES (#{r.operatorId}, #{r.operatorName}, #{r.module}, #{r.operationType},
                #{r.targetType}, #{r.targetId}, #{r.targetDesc}, #{result}, #{r.resultMessage},
                CAST(#{r.clientIp} AS inet))
            """)
    void insert(@Param("r") OperationLogRecord record, @Param("result") String result);
}
