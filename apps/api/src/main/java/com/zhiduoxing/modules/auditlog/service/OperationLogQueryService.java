package com.zhiduoxing.modules.auditlog.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.dto.OperationLogDetailResponse;
import com.zhiduoxing.modules.auditlog.dto.OperationLogListItem;
import com.zhiduoxing.modules.auditlog.dto.RecentOperationItem;
import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper;
import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper.LogFilter;
import com.zhiduoxing.modules.auditlog.mapper.OperationLogMapper.LogRow;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 操作日志查询（API 设计 5.10，ADM-81–82）。日志只读，本服务不提供任何修改。 */
@Service
public class OperationLogQueryService {

    /** 不传时间范围时默认查最近 7 天。 */
    private static final Duration DEFAULT_RANGE = Duration.ofDays(7);

    private static final Duration MAX_RANGE = Duration.ofDays(366);

    private final OperationLogMapper operationLogMapper;
    private final OperationLogModuleNames moduleNames;

    public OperationLogQueryService(
            OperationLogMapper operationLogMapper, OperationLogModuleNames moduleNames) {
        this.operationLogMapper = operationLogMapper;
        this.moduleNames = moduleNames;
    }

    /**
     * 查询条件总带时间范围，配合 (operator_id, created_at)、(module, created_at) 或 created_at 索引，不做全表扫描；
     * 模块名称一次取出后映射，不逐行查询。
     */
    public PageResult<OperationLogListItem> list(
            Long operatorId,
            String module,
            String operationType,
            String result,
            OffsetDateTime startTime,
            OffsetDateTime endTime,
            PageQuery pageQuery) {
        if ((startTime == null) != (endTime == null)) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "开始时间和结束时间需同时填写");
        }
        if (startTime == null) {
            endTime = OffsetDateTime.now();
            startTime = endTime.minus(DEFAULT_RANGE);
        }
        if (startTime.isAfter(endTime)) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "开始时间不能晚于结束时间");
        }
        if (Duration.between(startTime, endTime).compareTo(MAX_RANGE) > 0) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "时间范围不能超过 366 天");
        }
        IPage<LogRow> page =
                operationLogMapper.selectLogPage(
                        Page.of(pageQuery.page(), pageQuery.pageSize()),
                        new LogFilter(
                                operatorId, module, operationType, result, startTime, endTime));
        Map<String, String> names = moduleNames.moduleNames();
        return PageResult.of(
                page.getRecords().stream()
                        .map(row ->
                                new OperationLogListItem(
                                        row.logId(),
                                        row.createdAt(),
                                        row.operatorId(),
                                        row.operatorName(),
                                        row.module(),
                                        names.get(row.module()),
                                        row.operationType(),
                                        row.targetDesc(),
                                        row.result(),
                                        row.resultMessage()))
                        .toList(),
                page.getTotal(),
                page.getCurrent(),
                page.getSize());
    }

    public OperationLogDetailResponse detail(long logId) {
        LogRow row = operationLogMapper.selectLog(logId);
        if (row == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "操作日志不存在");
        }
        return new OperationLogDetailResponse(
                row.logId(),
                row.createdAt(),
                row.operatorId(),
                row.operatorName(),
                row.module(),
                moduleNames.moduleNames().get(row.module()),
                row.operationType(),
                row.targetDesc(),
                row.result(),
                row.resultMessage(),
                row.targetType(),
                row.targetId(),
                row.detail(),
                row.clientIp());
    }

    /** 某模块最近的成功操作，按时间倒序；供只有该模块权限、没有日志权限的页面展示（如 ADM-85）。 */
    public List<RecentOperationItem> recentSuccess(String module, int limit) {
        return operationLogMapper.selectRecentSuccess(module, limit);
    }
}
