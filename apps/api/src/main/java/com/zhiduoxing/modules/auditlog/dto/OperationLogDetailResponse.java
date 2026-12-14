package com.zhiduoxing.modules.auditlog.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.OffsetDateTime;

/**
 * 操作日志详情（ADM-82）：列表字段 + 操作对象、结构化明细和客户端 IP。
 *
 * @param targetType 操作对象类型，如 SYS_USER；导入时为空
 * @param targetId 操作对象 ID
 * @param detail 结构化明细，原样输出数据库中的 JSON；没有时为空
 * @param clientIp 客户端 IP
 */
public record OperationLogDetailResponse(
        long logId,
        OffsetDateTime createdAt,
        Long operatorId,
        String operatorName,
        String module,
        String moduleName,
        String operationType,
        String targetDesc,
        String result,
        String resultMessage,
        String targetType,
        Long targetId,
        @JsonRawValue String detail,
        String clientIp) {}
