package com.zhiduoxing.modules.iam.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.auditlog.service.OperationLogRecord;
import com.zhiduoxing.modules.auditlog.service.OperationLogService;
import com.zhiduoxing.modules.iam.dto.AdminLoginRequest;
import com.zhiduoxing.modules.iam.dto.AdminLoginResponse;
import com.zhiduoxing.modules.iam.dto.CurrentUserResponse;
import com.zhiduoxing.modules.iam.dto.RoleSummary;
import com.zhiduoxing.modules.iam.entity.SysUser;
import com.zhiduoxing.modules.iam.error.AuthErrorCode;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper;
import com.zhiduoxing.security.AdminPrincipal;
import com.zhiduoxing.security.AdminTokenService;
import com.zhiduoxing.security.IssuedToken;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 后台登录、退出与当前用户（ADM-01–03）。 */
@Service
public class AdminAuthService {

    private static final String LOG_MODULE = "sys_user";
    private static final String LOG_TARGET_SYS_USER = "SYS_USER";

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final AdminTokenService adminTokenService;
    private final AdminSessionService adminSessionService;
    private final OperationLogService operationLogService;

    /** 账号不存在时也做一次 BCrypt 比对，使响应耗时与密码错误一致，无法据此判断账号是否存在。 */
    private final String dummyPasswordHash;

    public AdminAuthService(
            SysUserMapper sysUserMapper,
            PasswordEncoder passwordEncoder,
            AdminTokenService adminTokenService,
            AdminSessionService adminSessionService,
            OperationLogService operationLogService) {
        this.sysUserMapper = sysUserMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminTokenService = adminTokenService;
        this.adminSessionService = adminSessionService;
        this.operationLogService = operationLogService;
        this.dummyPasswordHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    /**
     * 先校验密码再判断状态：密码错误一律返回"账号或密码错误"，避免不知道密码的人探测账号是否存在或已停用。 成功、失败都记 LOGIN
     * 日志，失败时操作人记尝试的账号。不开事务，失败日志不会被回滚。
     */
    public AdminLoginResponse login(AdminLoginRequest request, String clientIp) {
        String username = request.username();
        SysUser user =
                sysUserMapper.selectOne(
                        Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username));
        if (user == null) {
            passwordEncoder.matches(request.password(), dummyPasswordHash);
            throw loginFailure(null, username, AuthErrorCode.AUTH_LOGIN_FAILED, clientIp);
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw loginFailure(user.getId(), username, AuthErrorCode.AUTH_LOGIN_FAILED, clientIp);
        }
        if (!SysUser.STATUS_ENABLED.equals(user.getStatus())) {
            throw loginFailure(
                    user.getId(), username, AuthErrorCode.AUTH_ACCOUNT_DISABLED, clientIp);
        }

        List<RoleSummary> roles = sysUserMapper.selectRoles(user.getId());
        AdminPrincipal principal = adminSessionService.principalOf(user.getId());
        IssuedToken issued = adminTokenService.issue(principal);
        ensureStillValid(user, issued.token(), clientIp);
        sysUserMapper.updateLastLoginAt(user.getId());
        operationLogService.record(
                loginLog(user.getId(), user.getRealName(), username, true, null, clientIp));
        return new AdminLoginResponse(
                issued.token(),
                issued.expiresAt().atOffset(ZoneOffset.UTC),
                new CurrentUserResponse(
                        user.getId(),
                        user.getUsername(),
                        user.getRealName(),
                        roles,
                        principal.superAdmin(),
                        List.copyOf(principal.permissions())));
    }

    /**
     * 签发后再查一次账号：校验密码到签发之间，账号可能被停用、删除或重置密码，而那次操作提交后的吊销可能早于本次签发。 令牌签发时已登记到该用户名下，
     * 所以要么这里读到已提交的变更并吊销，要么变更在此之后提交、由其提交后的吊销清掉本令牌。
     */
    private void ensureStillValid(SysUser user, String token, String clientIp) {
        SysUser current = sysUserMapper.selectById(user.getId());
        boolean passwordUnchanged =
                current != null && current.getPasswordHash().equals(user.getPasswordHash());
        if (passwordUnchanged && SysUser.STATUS_ENABLED.equals(current.getStatus())) {
            return;
        }
        adminTokenService.revoke(token);
        AuthErrorCode errorCode =
                passwordUnchanged
                        ? AuthErrorCode.AUTH_ACCOUNT_DISABLED
                        : AuthErrorCode.AUTH_LOGIN_FAILED;
        throw loginFailure(
                current == null ? null : user.getId(), user.getUsername(), errorCode, clientIp);
    }

    public void logout(String token) {
        adminTokenService.revoke(token);
    }

    /** 用户资料和角色实时查库（改名后立即生效），权限点取登录时写入会话的并集。 */
    public CurrentUserResponse currentUser(AdminPrincipal principal) {
        SysUser user = sysUserMapper.selectById(principal.userId());
        if (user == null) {
            throw new BizException(CommonErrorCode.UNAUTHENTICATED);
        }
        return new CurrentUserResponse(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                sysUserMapper.selectRoles(user.getId()),
                principal.superAdmin(),
                List.copyOf(principal.permissions()));
    }

    private BizException loginFailure(
            Long userId, String username, AuthErrorCode errorCode, String clientIp) {
        operationLogService.record(
                loginLog(userId, username, username, false, errorCode.defaultMessage(), clientIp));
        return new BizException(errorCode);
    }

    private static OperationLogRecord loginLog(
            Long userId,
            String operatorName,
            String username,
            boolean success,
            String resultMessage,
            String clientIp) {
        return new OperationLogRecord(
                userId,
                operatorName,
                LOG_MODULE,
                OperationType.LOGIN.name(),
                LOG_TARGET_SYS_USER,
                userId,
                username,
                success,
                resultMessage,
                null,
                clientIp);
    }
}
