package com.zhiduoxing.modules.catalog.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.catalog.dto.CourseCreateRequest;
import com.zhiduoxing.modules.catalog.dto.CourseCreatedResponse;
import com.zhiduoxing.modules.catalog.dto.CourseDetailResponse;
import com.zhiduoxing.modules.catalog.dto.CourseImportResult;
import com.zhiduoxing.modules.catalog.dto.CourseListItem;
import com.zhiduoxing.modules.catalog.dto.CourseStatusRequest;
import com.zhiduoxing.modules.catalog.dto.CourseUpdateRequest;
import com.zhiduoxing.modules.catalog.dto.CourseUpdatedResponse;
import com.zhiduoxing.modules.catalog.dto.IdOrderRequest;
import com.zhiduoxing.modules.catalog.service.CourseImportService;
import com.zhiduoxing.modules.catalog.service.CourseService;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 课程库（API 设计 5.4，ADM-21–27）与课程导入（ADM-91、ADM-92）。 */
@RestController
@Validated
@RequestMapping("/api/admin")
public class CourseController {

    private static final String LOG_MODULE = "course";
    private static final MediaType XLSX =
            MediaType.parseMediaType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final CourseService courseService;
    private final CourseImportService courseImportService;

    public CourseController(CourseService courseService, CourseImportService courseImportService) {
        this.courseService = courseService;
        this.courseImportService = courseImportService;
    }

    /** ADM-21 课程列表：keyword 模糊匹配课程名，按学科、阶段、课程顺序排列。 */
    @GetMapping("/courses")
    @RequirePermission("course:view")
    public ApiResponse<PageResult<CourseListItem>> list(
            @RequestParam(required = false) @Size(max = 100) String keyword,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long subjectStageId,
            @RequestParam(required = false) @Pattern(regexp = "^(ENABLED|DISABLED)?$")
                    String status,
            @Valid PageQuery pageQuery) {
        return ApiResponse.ok(
                courseService.list(
                        keyword,
                        subjectId,
                        subjectStageId,
                        status == null || status.isEmpty() ? null : status,
                        pageQuery));
    }

    /** ADM-91 下载课程导入模板；失败时仍返回统一 JSON。 */
    @GetMapping("/courses/import-template")
    @RequirePermission("course:import")
    public ResponseEntity<byte[]> importTemplate() {
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(
                                        CourseImportService.TEMPLATE_FILE_NAME,
                                        StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .body(courseImportService.template());
    }

    /** ADM-92 课程 Excel 导入：全部行通过才导入。 */
    @PostMapping(value = "/courses/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("course:import")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.IMPORT)
    public ApiResponse<CourseImportResult> importCourses(@RequestPart("file") MultipartFile file) {
        return ApiResponse.ok(courseImportService.importFile(file));
    }

    /** ADM-22 课程详情：含课时（hasLearningRecords）和引用该课程的路线。 */
    @GetMapping("/courses/{courseId}")
    @RequirePermission("course:view")
    public ApiResponse<CourseDetailResponse> detail(@PathVariable long courseId) {
        return ApiResponse.ok(courseService.detail(courseId));
    }

    /** ADM-23 新增课程。 */
    @PostMapping("/courses")
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("course:create")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<CourseCreatedResponse> create(
            @Valid @RequestBody CourseCreateRequest request) {
        return ApiResponse.ok(new CourseCreatedResponse(courseService.create(request)));
    }

    /** ADM-24 编辑课程基本信息；更换阶段时返回受影响的路线数。 */
    @PutMapping("/courses/{courseId}")
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<CourseUpdatedResponse> update(
            @PathVariable long courseId, @Valid @RequestBody CourseUpdateRequest request) {
        return ApiResponse.ok(new CourseUpdatedResponse(courseService.update(courseId, request)));
    }

    /** ADM-25 启用 / 停用课程，日志按目标状态记为 ENABLE / DISABLE。 */
    @PatchMapping("/courses/{courseId}/status")
    @RequirePermission("course:toggle")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.ENABLE)
    public ApiResponse<Void> updateStatus(
            @PathVariable long courseId, @Valid @RequestBody CourseStatusRequest request) {
        courseService.updateStatus(courseId, request.status());
        return ApiResponse.ok();
    }

    /** ADM-26 课程排序（阶段内）。 */
    @PutMapping("/subject-stages/{stageId}/courses/order")
    @RequirePermission("course:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> reorder(
            @PathVariable long stageId, @Valid @RequestBody IdOrderRequest request) {
        courseService.reorder(stageId, request.ids());
        return ApiResponse.ok();
    }

    /** ADM-27 删除课程。 */
    @DeleteMapping("/courses/{courseId}")
    @RequirePermission("course:delete")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(@PathVariable long courseId) {
        courseService.delete(courseId);
        return ApiResponse.ok();
    }
}
