package com.zhiduoxing.modules.iam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.iam.dto.PermissionMenu;
import com.zhiduoxing.modules.iam.service.RoleService;
import com.zhiduoxing.security.RequirePermission;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 权限点矩阵（API 设计 5.9，ADM-76），供角色管理配置权限。 */
@RestController
@RequestMapping("/api/admin/permissions")
public class PermissionController {

    private final RoleService roleService;

    public PermissionController(RoleService roleService) {
        this.roleService = roleService;
    }

    /** ADM-76 权限点矩阵。 */
    @GetMapping
    @RequirePermission("role:view")
    public ApiResponse<List<PermissionMenu>> list() {
        return ApiResponse.ok(roleService.permissionMatrix());
    }
}
