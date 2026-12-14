package com.zhiduoxing.modules.iam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.iam.dto.RoleCreateRequest;
import com.zhiduoxing.modules.iam.dto.RoleCreatedResponse;
import com.zhiduoxing.modules.iam.dto.RoleDetailResponse;
import com.zhiduoxing.modules.iam.dto.RoleListItem;
import com.zhiduoxing.modules.iam.dto.RolePermissionsRequest;
import com.zhiduoxing.modules.iam.dto.RoleUpdateRequest;
import com.zhiduoxing.modules.iam.service.RoleService;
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

/** 角色管理（API 设计 5.9，ADM-74、ADM-75、ADM-77–80）。 */
@RestController
@RequestMapping("/api/admin/roles")
public class RoleController {

    private static final String LOG_MODULE = "role";

    private final RoleService roleService;

    public RoleController(RoleService roleService) {
        this.roleService = roleService;
    }

    /** ADM-74 角色列表（不分页）。 */
    @GetMapping
    @RequirePermission("role:view")
    public ApiResponse<List<RoleListItem>> list() {
        return ApiResponse.ok(roleService.list());
    }

    /** ADM-75 角色详情，含权限点和使用者。 */
    @GetMapping("/{roleId}")
    @RequirePermission("role:view")
    public ApiResponse<RoleDetailResponse> detail(@PathVariable long roleId) {
        return ApiResponse.ok(roleService.detail(roleId));
    }

    /** ADM-77 新增角色。 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission("role:create")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.CREATE)
    public ApiResponse<RoleCreatedResponse> create(@Valid @RequestBody RoleCreateRequest request) {
        return ApiResponse.ok(new RoleCreatedResponse(roleService.create(request)));
    }

    /** ADM-78 编辑角色名称与说明。 */
    @PutMapping("/{roleId}")
    @RequirePermission("role:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> update(
            @PathVariable long roleId, @Valid @RequestBody RoleUpdateRequest request) {
        roleService.update(roleId, request);
        return ApiResponse.ok();
    }

    /** ADM-79 配置角色权限。 */
    @PutMapping("/{roleId}/permissions")
    @RequirePermission("role:update")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.UPDATE)
    public ApiResponse<Void> updatePermissions(
            @PathVariable long roleId, @Valid @RequestBody RolePermissionsRequest request) {
        roleService.updatePermissions(roleId, request.permissionIds());
        return ApiResponse.ok();
    }

    /** ADM-80 删除角色。 */
    @DeleteMapping("/{roleId}")
    @RequirePermission("role:delete")
    @AuditLog(module = LOG_MODULE, operationType = OperationType.DELETE)
    public ApiResponse<Void> delete(@PathVariable long roleId) {
        roleService.delete(roleId);
        return ApiResponse.ok();
    }
}
