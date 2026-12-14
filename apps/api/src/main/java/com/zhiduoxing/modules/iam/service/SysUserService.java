package com.zhiduoxing.modules.iam.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiduoxing.common.error.BizException;
import com.zhiduoxing.common.error.CommonErrorCode;
import com.zhiduoxing.common.response.PageQuery;
import com.zhiduoxing.common.response.PageResult;
import com.zhiduoxing.modules.auditlog.aop.AuditContext;
import com.zhiduoxing.modules.auditlog.aop.OperationType;
import com.zhiduoxing.modules.iam.dto.RoleOption;
import com.zhiduoxing.modules.iam.dto.RoleSummary;
import com.zhiduoxing.modules.iam.dto.SysUserCreateRequest;
import com.zhiduoxing.modules.iam.dto.SysUserDetailResponse;
import com.zhiduoxing.modules.iam.dto.SysUserListItem;
import com.zhiduoxing.modules.iam.dto.SysUserUpdateRequest;
import com.zhiduoxing.modules.iam.entity.SysRole;
import com.zhiduoxing.modules.iam.entity.SysUser;
import com.zhiduoxing.modules.iam.error.SysUserErrorCode;
import com.zhiduoxing.modules.iam.mapper.SysRoleMapper;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper.SysUserRow;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper.UserRole;
import com.zhiduoxing.security.AdminPrincipal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统用户管理（API 设计 5.9，ADM-67–73、ADM-90）。
 *
 * <p>超级管理员保护（已确认 A7）：只有超级管理员能授予 / 取消超级管理员角色或操作其他超级管理员；系统中至少保留一个启用的超级管理员。
 * 写操作先锁用户行，可能减少启用超级管理员人数的操作再锁超级管理员角色行后计数，并发时不会同时通过检查。
 */
@Service
public class SysUserService {

    private static final String LOG_TARGET_SYS_USER = "SYS_USER";

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final AdminSessionService adminSessionService;

    public SysUserService(
            SysUserMapper sysUserMapper,
            SysRoleMapper sysRoleMapper,
            PasswordEncoder passwordEncoder,
            AdminSessionService adminSessionService) {
        this.sysUserMapper = sysUserMapper;
        this.sysRoleMapper = sysRoleMapper;
        this.passwordEncoder = passwordEncoder;
        this.adminSessionService = adminSessionService;
    }

    /** keyword 匹配登录账号或姓名；角色按本页用户一次查出，不逐个查库。 */
    public PageResult<SysUserListItem> list(
            String keyword, String status, PageQuery pageQuery, long operatorId) {
        IPage<SysUserRow> page =
                sysUserMapper.selectUserPage(
                        Page.of(pageQuery.page(), pageQuery.pageSize()),
                        keyword == null || keyword.isEmpty() ? null : escapeLike(keyword),
                        status);
        List<Long> userIds = page.getRecords().stream().map(SysUserRow::userId).toList();
        Map<Long, List<RoleSummary>> rolesByUser = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            for (UserRole row : sysUserMapper.selectRolesOfUsers(userIds)) {
                rolesByUser
                        .computeIfAbsent(row.userId(), id -> new ArrayList<>())
                        .add(new RoleSummary(row.roleId(), row.name(), row.code()));
            }
        }
        List<SysUserListItem> items =
                page.getRecords().stream()
                        .map(row ->
                                new SysUserListItem(
                                        row.userId(),
                                        row.username(),
                                        row.realName(),
                                        rolesByUser.getOrDefault(row.userId(), List.of()),
                                        row.status(),
                                        row.lastLoginAt(),
                                        row.userId() == operatorId))
                        .toList();
        return PageResult.of(items, page.getTotal(), page.getCurrent(), page.getSize());
    }

    public SysUserDetailResponse detail(long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND, "系统用户不存在");
        }
        return new SysUserDetailResponse(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                user.getStatus(),
                sysUserMapper.selectRoleIds(userId),
                user.getLastLoginAt(),
                user.getCreatedAt());
    }

    public List<RoleOption> roleOptions() {
        return sysRoleMapper.selectRoleOptions();
    }

    /** 新用户还没有会话，不需要刷新。 */
    @Transactional
    public long create(SysUserCreateRequest request, AdminPrincipal operator) {
        AuditContext.setTarget(LOG_TARGET_SYS_USER, null, request.realName());
        Map<Long, SysRole> roles = requireRoles(request.roleIds());
        if (containsSuperAdmin(roles.values())) {
            requireSuperAdmin(operator);
        }
        ensureUsernameAvailable(request.username(), null);

        SysUser user = new SysUser();
        user.setUsername(request.username());
        user.setRealName(request.realName());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setStatus(request.status());
        sysUserMapper.insert(user);
        sysUserMapper.insertRoles(user.getId(), roles.keySet());
        AuditContext.setTarget(LOG_TARGET_SYS_USER, user.getId(), user.getRealName());
        return user.getId();
    }

    /** 角色整体替换；角色有变化时日志写"姓名（角色改为：…）"，提交后刷新该用户会话中的权限。改登录账号不影响已登录会话（已确认 A7）。 */
    @Transactional
    public void update(long userId, SysUserUpdateRequest request, AdminPrincipal operator) {
        SysUser user = requireUserForUpdate(userId);
        AuditContext.setTarget(LOG_TARGET_SYS_USER, userId, request.realName());
        Map<Long, SysRole> newRoles = requireRoles(request.roleIds());
        Set<Long> oldRoleIds = new HashSet<>(sysUserMapper.selectRoleIds(userId));
        boolean wasSuperAdmin = hasSuperAdminRole(oldRoleIds);
        boolean willBeSuperAdmin = containsSuperAdmin(newRoles.values());
        if (wasSuperAdmin || willBeSuperAdmin) {
            requireSuperAdmin(operator);
        }
        if (wasSuperAdmin && !willBeSuperAdmin && isEnabled(user)) {
            ensureNotLastSuperAdmin(userId);
        }
        ensureUsernameAvailable(request.username(), userId);

        user.setUsername(request.username());
        user.setRealName(request.realName());
        sysUserMapper.updateById(user);
        boolean rolesChanged = !oldRoleIds.equals(newRoles.keySet());
        if (rolesChanged) {
            sysUserMapper.deleteRoles(userId);
            sysUserMapper.insertRoles(userId, newRoles.keySet());
            AuditContext.setTarget(
                    LOG_TARGET_SYS_USER,
                    userId,
                    user.getRealName() + "（角色改为：" + roleNames(newRoles.keySet()) + "）");
            adminSessionService.refreshPermissions(List.of(userId));
        }
    }

    /** 不能改自己的状态（Q11）；停用后立即吊销其令牌，历史日志保留。 */
    @Transactional
    public void updateStatus(long userId, String status, AdminPrincipal operator) {
        boolean disable = SysUser.STATUS_DISABLED.equals(status);
        AuditContext.setOperationType(disable ? OperationType.DISABLE : OperationType.ENABLE);
        SysUser user = requireUserForUpdate(userId);
        AuditContext.setTarget(LOG_TARGET_SYS_USER, userId, user.getRealName());
        ensureNotSelf(userId, operator);
        boolean superAdmin = hasSuperAdminRole(sysUserMapper.selectRoleIds(userId));
        if (superAdmin) {
            requireSuperAdmin(operator);
            if (disable && isEnabled(user)) {
                ensureNotLastSuperAdmin(userId);
            }
        }
        user.setStatus(status);
        sysUserMapper.updateById(user);
        if (disable) {
            adminSessionService.revokeAll(userId);
        }
    }

    /** 由操作人直接设置新密码（已确认 A7），重置后吊销该用户全部令牌（A10）；日志不记录密码。 */
    @Transactional
    public void resetPassword(long userId, String newPassword, AdminPrincipal operator) {
        SysUser user = requireUserForUpdate(userId);
        AuditContext.setTarget(LOG_TARGET_SYS_USER, userId, user.getRealName());
        if (hasSuperAdminRole(sysUserMapper.selectRoleIds(userId))) {
            requireSuperAdmin(operator);
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        sysUserMapper.updateById(user);
        adminSessionService.revokeAll(userId);
    }

    /** 只有已停用的用户可删除（D6）；同一事务删除角色关联，操作日志保留姓名快照。 */
    @Transactional
    public void delete(long userId, AdminPrincipal operator) {
        SysUser user = requireUserForUpdate(userId);
        AuditContext.setTarget(LOG_TARGET_SYS_USER, userId, user.getRealName());
        ensureNotSelf(userId, operator);
        if (hasSuperAdminRole(sysUserMapper.selectRoleIds(userId))) {
            requireSuperAdmin(operator);
        }
        if (isEnabled(user)) {
            throw new BizException(SysUserErrorCode.SYS_USER_NOT_DISABLED);
        }
        sysUserMapper.deleteRoles(userId);
        sysUserMapper.deleteById(userId);
        adminSessionService.revokeAll(userId);
    }

    private SysUser requireUserForUpdate(long userId) {
        SysUser user = sysUserMapper.selectByIdForUpdate(userId);
        if (user == null) {
            AuditContext.setTarget(LOG_TARGET_SYS_USER, userId, null);
            throw new BizException(CommonErrorCode.NOT_FOUND, "系统用户不存在");
        }
        return user;
    }

    /** 角色必须都存在，返回按请求顺序排列的角色；加共享锁，事务提交前这些角色不会被删除。 */
    private Map<Long, SysRole> requireRoles(List<Long> roleIds) {
        Map<Long, SysRole> found =
                sysRoleMapper.selectByIdsForShare(roleIds).stream()
                        .collect(Collectors.toMap(SysRole::getId, role -> role));
        if (found.size() != roleIds.size()) {
            throw new BizException(CommonErrorCode.VALIDATION_FAILED, "角色不存在");
        }
        Map<Long, SysRole> ordered = new LinkedHashMap<>();
        roleIds.forEach(id -> ordered.put(id, found.get(id)));
        return ordered;
    }

    private boolean hasSuperAdminRole(Collection<Long> roleIds) {
        return !roleIds.isEmpty() && containsSuperAdmin(sysRoleMapper.selectByIds(roleIds));
    }

    private static boolean containsSuperAdmin(Collection<SysRole> roles) {
        return roles.stream().anyMatch(SysRole::isSuperAdmin);
    }

    private static void requireSuperAdmin(AdminPrincipal operator) {
        if (!operator.superAdmin()) {
            throw new BizException(SysUserErrorCode.SUPER_ADMIN_REQUIRED);
        }
    }

    private static void ensureNotSelf(long userId, AdminPrincipal operator) {
        if (userId == operator.userId()) {
            throw new BizException(SysUserErrorCode.SYS_USER_SELF_OPERATION);
        }
    }

    private void ensureNotLastSuperAdmin(long userId) {
        sysRoleMapper.lockSuperAdminRole();
        if (sysUserMapper.countOtherEnabledSuperAdmins(userId) == 0) {
            throw new BizException(SysUserErrorCode.SUPER_ADMIN_LAST_ONE);
        }
    }

    private void ensureUsernameAvailable(String username, Long excludeUserId) {
        boolean taken =
                sysUserMapper.exists(
                        Wrappers.<SysUser>lambdaQuery()
                                .eq(SysUser::getUsername, username)
                                .ne(excludeUserId != null, SysUser::getId, excludeUserId));
        if (taken) {
            throw new BizException(SysUserErrorCode.SYS_USER_USERNAME_DUPLICATED);
        }
    }

    /** 角色名按角色列表的顺序（预置在前）拼接。 */
    private String roleNames(Set<Long> roleIds) {
        return sysRoleMapper.selectRoleOptions().stream()
                .filter(role -> roleIds.contains(role.roleId()))
                .map(RoleOption::name)
                .collect(Collectors.joining("、"));
    }

    private static boolean isEnabled(SysUser user) {
        return SysUser.STATUS_ENABLED.equals(user.getStatus());
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
