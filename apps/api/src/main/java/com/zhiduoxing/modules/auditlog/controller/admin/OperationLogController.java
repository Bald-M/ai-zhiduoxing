package com.zhiduoxing.modules.auditlog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.dto.OperationLogDetailResponse;
import com.zhiduoxing.modules.auditlog.dto.OperationLogListItem;
import com.zhiduoxing.modules.auditlog.service.OperationLogQueryService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 操作日志查询（API 设计 5.10，ADM-81–82）。日志只读：不提供新增、修改、删除和导出接口。 */
@Validated
@RestController
@RequestMapping("/api/admin/operation-logs")
public class OperationLogController {

    private final OperationLogQueryService operationLogQueryService;

    public OperationLogController(OperationLogQueryService operationLogQueryService) {
        this.operationLogQueryService = operationLogQueryService;
    }

    /** ADM-81 操作日志查询：按时间倒序分页；时间都不传时默认最近 7 天，跨度不超过 366 天。 */
    @GetMapping
    @RequirePermission("operation_log:view")
    public ApiResponse<PageResult<OperationLogListItem>> list(
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) @Size(max = 32) String module,
            @RequestParam(required = false)
                    @Pattern(
                            regexp =
                                    "^(LOGIN|CREATE|UPDATE|DELETE|ENABLE|DISABLE|IMPORT|RESET_PASSWORD)$")
                    String operationType,
            @RequestParam(required = false) @Pattern(regexp = "^(SUCCESS|FAILURE)$") String result,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    OffsetDateTime startTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    OffsetDateTime endTime,
            @Valid PageQuery pageQuery) {
        return ApiResponse.ok(
                operationLogQueryService.list(
                        operatorId,
                        emptyToNull(module),
                        emptyToNull(operationType),
                        emptyToNull(result),
                        startTime,
                        endTime,
                        pageQuery));
    }

    /** ADM-82 操作日志详情。 */
    @GetMapping("/{logId}")
    @RequirePermission("operation_log:view")
    public ApiResponse<OperationLogDetailResponse> detail(@PathVariable long logId) {
        return ApiResponse.ok(operationLogQueryService.detail(logId));
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
