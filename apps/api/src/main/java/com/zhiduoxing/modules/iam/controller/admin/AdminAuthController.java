package com.zhiduoxing.modules.iam.controller.admin;

import com.zhiduoxing.common.response.ApiResponse;
import com.zhiduoxing.common.web.ClientIpResolver;
import com.zhiduoxing.modules.iam.dto.AdminLoginRequest;
import com.zhiduoxing.modules.iam.dto.AdminLoginResponse;
import com.zhiduoxing.modules.iam.dto.CurrentUserResponse;
import com.zhiduoxing.modules.iam.service.AdminAuthService;
import com.zhiduoxing.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 后台登录与当前用户（API 设计 5.1，ADM-01–03）。 */
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    public AdminAuthController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    /** ADM-01 后台登录（免登录）。 */
    @PostMapping("/login")
    public ApiResponse<AdminLoginResponse> login(
            @Valid @RequestBody AdminLoginRequest request, HttpServletRequest httpRequest) {
        return ApiResponse.ok(
                adminAuthService.login(request, ClientIpResolver.resolve(httpRequest)));
    }

    /** ADM-02 退出登录：吊销当前令牌。认证过滤器把令牌放在 credentials 中。 */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(Authentication authentication) {
        adminAuthService.logout((String) authentication.getCredentials());
        return ApiResponse.ok();
    }

    /** ADM-03 当前用户、角色和权限点。 */
    @GetMapping("/me")
    public ApiResponse<CurrentUserResponse> me(@AuthenticationPrincipal AdminPrincipal principal) {
        return ApiResponse.ok(adminAuthService.currentUser(principal));
    }
}
