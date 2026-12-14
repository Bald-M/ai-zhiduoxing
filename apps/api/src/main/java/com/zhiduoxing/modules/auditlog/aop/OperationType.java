package com.zhiduoxing.modules.auditlog.aop;

/** 操作类型，取值与 sys_operation_log.operation_type 的 CHECK 约束一致（API 设计 2.10）。 */
public enum OperationType {
    LOGIN,
    /** 新增。 */
    CREATE,
    /** 编辑，含排序、权限变更、参数修改。 */
    UPDATE,
    DELETE,
    ENABLE,
    /** 停用，含禁用学员。 */
    DISABLE,
    IMPORT,
    RESET_PASSWORD
}
