package com.zhiduoxing.modules.auditlog.service;

/**
 * 一条待写入的操作日志，字段与 sys_operation_log 对应。
 *
 * @param operatorId 操作人；登录失败且账号不存在时为空
 * @param operatorName 操作人姓名快照；登录失败时为尝试的账号
 * @param module 权限点的 menu_code；后台登录为 sys_user
 * @param operationType LOGIN、CREATE 等
 * @param targetType 操作对象类型，如 SYS_USER
 * @param targetId 操作对象 ID
 * @param targetDesc 操作对象描述
 * @param success 是否成功
 * @param resultMessage 失败原因（即响应的 message）
 * @param detail 结构化明细，序列化为 JSON；没有时为空
 * @param clientIp 客户端 IP
 */
public record OperationLogRecord(
        Long operatorId,
        String operatorName,
        String module,
        String operationType,
        String targetType,
        Long targetId,
        String targetDesc,
        boolean success,
        String resultMessage,
        Object detail,
        String clientIp) {}
