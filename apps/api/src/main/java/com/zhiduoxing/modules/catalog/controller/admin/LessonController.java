package com.zhiduoxing.modules.catalog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.IdOrderRequest;
import com.zhiduoxing.modules.catalog.dto.LessonCreatedResponse;
import com.zhiduoxing.modules.catalog.dto.LessonRequest;
import com.zhiduoxing.modules.catalog.service.LessonService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 课时维护（API 设计 5.4，ADM-28–31），写操作都归 course:update（已确认 A6）。 */
@RestController
@RequestMapping("/api/admin")
public class LessonController {

    private static final String LOG_MODULE = "course";

    private final LessonService lessonService;

    public LessonController(LessonService lessonService) {
        this.lessonService = lessonService;
    }

    /** ADM-28 新增课时。 */
    @PostMapping("/courses/{courseId}/lessons")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<LessonCreatedResponse> create(
            @PathVariable long courseId, @Valid @RequestBody LessonRequest request) {
        return ApiResponse.ok(new LessonCreatedResponse(lessonService.create(courseId, request)));
    }

    /** ADM-29 编辑课时。 */
    @PutMapping("/lessons/{lessonId}")
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(
            @PathVariable long lessonId, @Valid @RequestBody LessonRequest request) {
        lessonService.update(lessonId, request);
        return ApiResponse.ok();
    }

    /** ADM-30 课时排序。 */
    @PutMapping("/courses/{courseId}/lessons/order")
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> reorder(
            @PathVariable long courseId, @Valid @RequestBody IdOrderRequest request) {
        lessonService.reorder(courseId, request.ids());
        return ApiResponse.ok();
    }

    /** ADM-31 删除课时。 */
    @DeleteMapping("/lessons/{lessonId}")
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(@PathVariable long lessonId) {
        lessonService.delete(lessonId);
        return ApiResponse.ok();
    }
}
