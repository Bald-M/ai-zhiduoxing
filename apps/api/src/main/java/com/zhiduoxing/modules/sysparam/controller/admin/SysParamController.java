package com.zhiduoxing.modules.sysparam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.auditlog.dto.RecentOperationItem;
import com.zhiduoxing.modules.sysparam.dto.SysParamItem;
import com.zhiduoxing.modules.sysparam.dto.SysParamUpdateRequest;
import com.zhiduoxing.modules.sysparam.service.SysParamService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 系统参数配置（API 设计 5.11，ADM-83–85）。 */
@Validated
@RestController
@RequestMapping("/api/admin/sys-params")
public class SysParamController {

    private final SysParamService sysParamService;

    public SysParamController(SysParamService sysParamService) {
        this.sysParamService = sysParamService;
    }

    /** ADM-83 参数列表（不分页），按展示顺序。 */
    @GetMapping
    @RequirePermission("sys_param:view")
    public ApiResponse<List<SysParamItem>> list() {
        return ApiResponse.ok(sysParamService.list());
    }

    /** ADM-84 保存参数：只提交修改过的项，每个值有变化的参数记一条日志。 */
    @PatchMapping
    @RequirePermission("sys_param:update")
    @AuditLog(module = SysParamService.LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(@Valid @RequestBody SysParamUpdateRequest request) {
        sysParamService.update(request.items());
        return ApiResponse.ok();
    }

    /** ADM-85 参数最近修改记录：只有参数权限、没有日志权限的用户也能看到。 */
    @GetMapping("/recent-changes")
    @RequirePermission("sys_param:view")
    public ApiResponse<List<RecentOperationItem>> recentChanges(
            @RequestParam(defaultValue = "3") @Min(1) @Max(20) int limit) {
        return ApiResponse.ok(sysParamService.recentChanges(limit));
    }
}
