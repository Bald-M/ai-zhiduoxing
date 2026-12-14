package com.zhiduoxing.modules.catalog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.SubjectCreateRequest;
import com.zhiduoxing.modules.catalog.dto.SubjectCreatedResponse;
import com.zhiduoxing.modules.catalog.dto.SubjectListItem;
import com.zhiduoxing.modules.catalog.dto.SubjectOrderRequest;
import com.zhiduoxing.modules.catalog.dto.SubjectStatusRequest;
import com.zhiduoxing.modules.catalog.dto.SubjectUpdateRequest;
import com.zhiduoxing.modules.catalog.service.SubjectService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 学科管理（API 设计 5.3，ADM-10–15）。 */
@RestController
@RequestMapping("/api/admin/subjects")
public class SubjectController {

    private static final String LOG_MODULE = "subject";

    private final SubjectService subjectService;

    public SubjectController(SubjectService subjectService) {
        this.subjectService = subjectService;
    }

    /** ADM-10 学科列表（不分页，按 sort_order）。 */
    @GetMapping
    @RequirePermission("subject:view")
    public ApiResponse<List<SubjectListItem>> list() {
        return ApiResponse.ok(subjectService.list());
    }

    /** ADM-11 新增学科。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("subject:create")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<SubjectCreatedResponse> create(
            @Valid @RequestBody SubjectCreateRequest request) {
        return ApiResponse.ok(new SubjectCreatedResponse(subjectService.create(request)));
    }

    /** ADM-14 学科排序。 */
    @PutMapping("/order")
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> reorder(@Valid @RequestBody SubjectOrderRequest request) {
        subjectService.reorder(request.ids());
        return ApiResponse.ok();
    }

    /** ADM-12 编辑学科。 */
    @PutMapping("/{subjectId}")
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(
            @PathVariable long subjectId, @Valid @RequestBody SubjectUpdateRequest request) {
        subjectService.rename(subjectId, request.name());
        return ApiResponse.ok();
    }

    /** ADM-13 启用 / 停用学科，日志按目标状态记为 ENABLE / DISABLE。 */
    @PatchMapping("/{subjectId}/status")
    @RequirePermission("subject:toggle")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.ENABLE)
    public ApiResponse<Void> updateStatus(
            @PathVariable long subjectId, @Valid @RequestBody SubjectStatusRequest request) {
        subjectService.updateStatus(subjectId, request.status());
        return ApiResponse.ok();
    }

    /** ADM-15 删除学科。 */
    @DeleteMapping("/{subjectId}")
    @RequirePermission("subject:delete")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(@PathVariable long subjectId) {
        subjectService.delete(subjectId);
        return ApiResponse.ok();
    }
}
