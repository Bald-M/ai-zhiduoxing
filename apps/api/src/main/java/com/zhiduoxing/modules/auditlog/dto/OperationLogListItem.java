package com.zhiduoxing.modules.auditlog.dto;

import java.time.OffsetDateTime;

/**
 * 操作日志列表项（ADM-81）。
 *
 * @param logId 日志 ID
 * @param createdAt 操作时间
 * @param operatorId 操作人；登录失败且账号不存在时为空
 * @param operatorName 操作人姓名快照；登录失败时为尝试的账号
 * @param module 模块，取值同权限点 menu_code
 * @param moduleName 派生：菜单名称
 * @param operationType LOGIN、CREATE 等
 * @param targetDesc 操作对象描述
 * @param result SUCCESS / FAILURE
 * @param resultMessage 失败原因或说明
 */
public record OperationLogListItem(
        long logId,
        OffsetDateTime createdAt,
        Long operatorId,
        String operatorName,
        String module,
        String moduleName,
        String operationType,
        String targetDesc,
        String result,
        String resultMessage) {}
