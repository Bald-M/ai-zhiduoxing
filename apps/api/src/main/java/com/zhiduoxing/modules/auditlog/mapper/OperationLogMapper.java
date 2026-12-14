package com.zhiduoxing.modules.auditlog.mapper;

import com.zhiduoxing.modules.auditlog.service.OperationLogRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OperationLogMapper {

    /** client_ip 为 inet、detail 为 jsonb 类型，需显式转换。 */
    @Insert(
            """
            INSERT INTO sys_operation_log (operator_id, operator_name, module, operation_type,
                target_type, target_id, target_desc, result, result_message, detail, client_ip)
            VALUES (#{r.operatorId}, #{r.operatorName}, #{r.module}, #{r.operationType},
                #{r.targetType}, #{r.targetId}, #{r.targetDesc}, #{result}, #{r.resultMessage},
                CAST(#{detailJson} AS jsonb), CAST(#{r.clientIp} AS inet))
            """)
    void insert(
            @Param("r") OperationLogRecord record,
            @Param("result") String result,
            @Param("detailJson") String detailJson);

    /** 操作人姓名快照：取操作发生时的姓名。 */
    @Select("SELECT real_name FROM sys_user WHERE id = #{userId}")
    String selectOperatorName(long userId);
}
