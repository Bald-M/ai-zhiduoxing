package com.zhiduoxing.modules.auditlog.service;

/** 操作日志写入（API 设计 2.10）：后台写接口经 {@code @AuditLog} 切面写入，后台登录由登录服务直接写入。 写入失败只记服务端错误日志，不影响业务结果。 */
public interface OperationLogService {

    void record(OperationLogRecord record);
}
