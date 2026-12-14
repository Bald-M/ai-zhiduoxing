package com.zhiduoxing.modules.iam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.modules.iam.dto.ModuleOption;
import com.zhiduoxing.modules.iam.dto.SysUserOption;
import com.zhiduoxing.modules.iam.service.AdminOptionService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 后台账号与权限相关的下拉选项（API 设计 5.12）：只需登录，不校验权限点（API 设计 2.4 第 4 条）。 */
@RestController
@RequestMapping("/api/admin/options")
public class AdminOptionController {

    private final AdminOptionService adminOptionService;

    public AdminOptionController(AdminOptionService adminOptionService) {
        this.adminOptionService = adminOptionService;
    }

    /** ADM-88 系统用户选项，含已停用。 */
    @GetMapping("/sys-users")
    public ApiResponse<List<SysUserOption>> sysUsers() {
        return ApiResponse.ok(adminOptionService.sysUserOptions());
    }

    /** ADM-89 日志模块选项，取自权限点菜单。 */
    @GetMapping("/modules")
    public ApiResponse<List<ModuleOption>> modules() {
        return ApiResponse.ok(adminOptionService.moduleOptions());
    }
}
