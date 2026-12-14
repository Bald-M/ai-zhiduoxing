package com.zhiduoxing.modules.iam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.iam.dto.RoleOption;
import com.zhiduoxing.modules.iam.dto.SysUserCreateRequest;
import com.zhiduoxing.modules.iam.dto.SysUserCreatedResponse;
import com.zhiduoxing.modules.iam.dto.SysUserDetailResponse;
import com.zhiduoxing.modules.iam.dto.SysUserListItem;
import com.zhiduoxing.modules.iam.dto.SysUserPasswordRequest;
import com.zhiduoxing.modules.iam.dto.SysUserStatusRequest;
import com.zhiduoxing.modules.iam.dto.SysUserUpdateRequest;
import com.zhiduoxing.modules.iam.service.SysUserService;
import com.zhiduoxing.security.AdminPrincipal;
import com.zhiduoxing.security.RequirePermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 系统用户管理（API 设计 5.9，ADM-67–73、ADM-90）。 */
@Validated
@RestController
@RequestMapping("/api/admin/sys-users")
public class SysUserController {

    private static final String LOG_MODULE = "sys_user";

    private final SysUserService sysUserService;

    public SysUserController(SysUserService sysUserService) {
        this.sysUserService = sysUserService;
    }

    /** ADM-67 系统用户列表：keyword 匹配登录账号或姓名。 */
    @GetMapping
    @RequirePermission("sys_user:view")
    public ApiResponse<PageResult<SysUserListItem>> list(
            @RequestParam(required = false) @Size(max = 32) String keyword,
            @RequestParam(required = false) @Pattern(regexp = "^(ENABLED|DISABLED)$") String status,
            @Valid PageQuery pageQuery,
            @AuthenticationPrincipal AdminPrincipal operator) {
        return ApiResponse.ok(
                sysUserService.list(
                        keyword,
                        status == null || status.isEmpty() ? null : status,
                        pageQuery,
                        operator.userId()));
    }

    /** ADM-90 分配角色时的可选角色：编辑系统用户不必另有 role:view。 */
    @GetMapping("/role-options")
    @RequirePermission("sys_user:view")
    public ApiResponse<List<RoleOption>> roleOptions() {
        return ApiResponse.ok(sysUserService.roleOptions());
    }

    /** ADM-68 系统用户详情。 */
    @GetMapping("/{userId}")
    @RequirePermission("sys_user:view")
    public ApiResponse<SysUserDetailResponse> detail(@PathVariable long userId) {
        return ApiResponse.ok(sysUserService.detail(userId));
    }

    /** ADM-69 新增系统用户。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("sys_user:create")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<SysUserCreatedResponse> create(
            @Valid @RequestBody SysUserCreateRequest request,
            @AuthenticationPrincipal AdminPrincipal operator) {
        return ApiResponse.ok(new SysUserCreatedResponse(sysUserService.create(request, operator)));
    }

    /** ADM-70 编辑系统用户（登录账号、姓名、角色）。 */
    @PutMapping("/{userId}")
    @RequirePermission("sys_user:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(
            @PathVariable long userId,
            @Valid @RequestBody SysUserUpdateRequest request,
            @AuthenticationPrincipal AdminPrincipal operator) {
        sysUserService.update(userId, request, operator);
        return ApiResponse.ok();
    }

    /** ADM-71 启用 / 停用系统用户；日志类型由 Service 按目标状态记为 ENABLE 或 DISABLE。 */
    @PatchMapping("/{userId}/status")
    @RequirePermission("sys_user:toggle")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DISABLE)
    public ApiResponse<Void> updateStatus(
            @PathVariable long userId,
            @Valid @RequestBody SysUserStatusRequest request,
            @AuthenticationPrincipal AdminPrincipal operator) {
        sysUserService.updateStatus(userId, request.status(), operator);
        return ApiResponse.ok();
    }

    /** ADM-72 重置系统用户密码。 */
    @PutMapping("/{userId}/password")
    @RequirePermission("sys_user:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.RESET_PASSWORD)
    public ApiResponse<Void> resetPassword(
            @PathVariable long userId,
            @Valid @RequestBody SysUserPasswordRequest request,
            @AuthenticationPrincipal AdminPrincipal operator) {
        sysUserService.resetPassword(userId, request.newPassword(), operator);
        return ApiResponse.ok();
    }

    /** ADM-73 删除系统用户。 */
    @DeleteMapping("/{userId}")
    @RequirePermission("sys_user:delete")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(
            @PathVariable long userId, @AuthenticationPrincipal AdminPrincipal operator) {
        sysUserService.delete(userId, operator);
        return ApiResponse.ok();
    }
}
