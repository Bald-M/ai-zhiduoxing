package com.zhiduoxing.modules.auditlog.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiduoxing.modules.auditlog.dto.RecentOperationItem;
import com.zhiduoxing.modules.auditlog.service.OperationLogRecord;
import java.time.OffsetDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OperationLogMapper {

    /** 列表查询条件；时间范围必填（闭区间），其余为空表示不限。 */
    record LogFilter(
            Long operatorId,
            String module,
            String operationType,
            String result,
            OffsetDateTime startTime,
            OffsetDateTime endTime) {}

    /** 一条日志，字段与表对应，client_ip 转为文本；列表查询不取 detail 和 client_ip。 */
    record LogRow(
            long logId,
            OffsetDateTime createdAt,
            Long operatorId,
            String operatorName,
            String module,
            String operationType,
            String targetType,
            Long targetId,
            String targetDesc,
            String result,
            String resultMessage,
            String detail,
            String clientIp) {}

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

    /**
     * 按时间倒序分页；id 只用于同一时刻的稳定排序。时间范围总在条件中：按操作人走 (operator_id, created_at) 索引， 按模块走 (module,
     * created_at) 索引，否则走 created_at 索引。
     */
    @Select(
            """
            <script>
            SELECT id AS log_id, created_at, operator_id, operator_name, module, operation_type,
                target_type, target_id, target_desc, result, result_message,
                NULL AS detail, NULL AS client_ip
            FROM sys_operation_log
            WHERE created_at &gt;= #{f.startTime} AND created_at &lt;= #{f.endTime}
                <if test="f.operatorId != null">AND operator_id = #{f.operatorId}</if>
                <if test="f.module != null">AND module = #{f.module}</if>
                <if test="f.operationType != null">AND operation_type = #{f.operationType}</if>
                <if test="f.result != null">AND result = #{f.result}</if>
            ORDER BY created_at DESC, id DESC
            </script>
            """)
    IPage<LogRow> selectLogPage(IPage<LogRow> page, @Param("f") LogFilter filter);

    @Select(
            """
            SELECT id AS log_id, created_at, operator_id, operator_name, module, operation_type,
                target_type, target_id, target_desc, result, result_message,
                detail::text AS detail, host(client_ip) AS client_ip
            FROM sys_operation_log
            WHERE id = #{logId}
            """)
    LogRow selectLog(long logId);

    /** 某模块最近的成功操作，走 (module, created_at DESC) 索引。 */
    @Select(
            """
            SELECT target_desc, operator_name, created_at
            FROM sys_operation_log
            WHERE module = #{module} AND result = 'SUCCESS'
            ORDER BY created_at DESC, id DESC
            LIMIT #{limit}
            """)
    List<RecentOperationItem> selectRecentSuccess(
            @Param("module") String module, @Param("limit") int limit);
}
