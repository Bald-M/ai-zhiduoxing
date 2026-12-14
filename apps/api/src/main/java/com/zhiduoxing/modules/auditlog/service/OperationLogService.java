package com.zhiduoxing.modules.auditlog.service;

/** 操作日志写入（API 设计 2.10）。目前只有后台登录使用；后台写接口的 {@code @AuditLog} 切面实现时复用本接口。 写入失败只记服务端错误日志，不影响业务结果。 */
public interface OperationLogService {

    void record(OperationLogRecord record);
}
