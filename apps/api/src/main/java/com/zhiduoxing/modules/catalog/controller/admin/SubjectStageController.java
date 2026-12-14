package com.zhiduoxing.modules.catalog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.SubjectStageCreatedResponse;
import com.zhiduoxing.modules.catalog.dto.SubjectStageListItem;
import com.zhiduoxing.modules.catalog.dto.SubjectStageNameRequest;
import com.zhiduoxing.modules.catalog.dto.SubjectStageOrderRequest;
import com.zhiduoxing.modules.catalog.service.SubjectStageService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 学科阶段管理（API 设计 5.3，ADM-16–20）：维护操作统一使用 subject:update。 */
@RestController
@RequestMapping("/api/admin")
public class SubjectStageController {

    private static final String LOG_MODULE = "subject";

    private final SubjectStageService subjectStageService;

    public SubjectStageController(SubjectStageService subjectStageService) {
        this.subjectStageService = subjectStageService;
    }

    /** ADM-16 学科阶段列表（不分页，按 sort_order）。 */
    @GetMapping("/subjects/{subjectId}/stages")
    @RequirePermission("subject:view")
    public ApiResponse<List<SubjectStageListItem>> list(@PathVariable long subjectId) {
        return ApiResponse.ok(subjectStageService.list(subjectId));
    }

    /** ADM-17 新增学科阶段。 */
    @PostMapping("/subjects/{subjectId}/stages")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<SubjectStageCreatedResponse> create(
            @PathVariable long subjectId, @Valid @RequestBody SubjectStageNameRequest request) {
        return ApiResponse.ok(
                new SubjectStageCreatedResponse(
                        subjectStageService.create(subjectId, request.name())));
    }

    /** ADM-19 学科阶段排序。 */
    @PutMapping("/subjects/{subjectId}/stages/order")
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> reorder(
            @PathVariable long subjectId, @Valid @RequestBody SubjectStageOrderRequest request) {
        subjectStageService.reorder(subjectId, request.ids());
        return ApiResponse.ok();
    }

    /** ADM-18 编辑学科阶段。 */
    @PutMapping("/subject-stages/{stageId}")
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(
            @PathVariable long stageId, @Valid @RequestBody SubjectStageNameRequest request) {
        subjectStageService.rename(stageId, request.name());
        return ApiResponse.ok();
    }

    /** ADM-20 删除学科阶段。 */
    @DeleteMapping("/subject-stages/{stageId}")
    @RequirePermission("subject:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(@PathVariable long stageId) {
        subjectStageService.delete(stageId);
        return ApiResponse.ok();
    }
}
