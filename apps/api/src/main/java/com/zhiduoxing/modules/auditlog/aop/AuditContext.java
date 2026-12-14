package com.zhiduoxing.modules.auditlog.aop;

/**
 * 当前请求的操作日志内容，由 Service 在业务执行过程中填写操作对象和明细。 抛出业务异常之前先填写，失败日志也能带上操作对象。只在 {@link AuditLog}
 * 标注的接口内生效，其他调用路径中的填写会被忽略。
 */
public final class AuditContext {

    private static final ThreadLocal<Entry> CURRENT = new ThreadLocal<>();

    private AuditContext() {}

    /**
     * @param targetType 操作对象类型，如 ROLE
     * @param targetId 操作对象 ID，导入时为空
     * @param targetDesc 操作对象描述，如角色名
     */
    public static void setTarget(String targetType, Long targetId, String targetDesc) {
        Entry entry = CURRENT.get();
        if (entry != null) {
            entry.targetType = targetType;
            entry.targetId = targetId;
            entry.targetDesc = targetDesc;
        }
    }

    /** 结构化明细，序列化为 JSON 写入 detail，如权限变更前后的权限点。 */
    public static void setDetail(Object detail) {
        Entry entry = CURRENT.get();
        if (entry != null) {
            entry.detail = detail;
        }
    }

    /** 同一接口按请求内容记不同操作类型时（如启用 / 停用共用一个接口），覆盖 {@link AuditLog} 声明的类型。 */
    public static void setOperationType(OperationType operationType) {
        Entry entry = CURRENT.get();
        if (entry != null) {
            entry.operationType = operationType;
        }
    }

    static Entry begin() {
        Entry entry = new Entry();
        CURRENT.set(entry);
        return entry;
    }

    static void end() {
        CURRENT.remove();
    }

    static final class Entry {
        String targetType;
        Long targetId;
        String targetDesc;
        Object detail;
        OperationType operationType;
    }
}
