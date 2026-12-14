package com.zhiduoxing.modules.auditlog.dto;

import java.time.OffsetDateTime;

/**
 * 某模块的最近一条成功操作（如参数配置页"最近修改"，ADM-85）。
 *
 * @param targetDesc 操作对象描述，如"每日面试次数上限：2 → 3"
 * @param operatorName 操作人姓名快照
 * @param createdAt 操作时间
 */
public record RecentOperationItem(
        String targetDesc, String operatorName, OffsetDateTime createdAt) {}
