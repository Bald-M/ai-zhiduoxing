package com.zhiduoxing.modules.iam.service;

import com.zhiduoxing.modules.iam.mapper.SysUserMapper;
import com.zhiduoxing.modules.iam.mapper.SysUserMapper.UserPermissionCode;
import com.zhiduoxing.security.AdminPrincipal;
import com.zhiduoxing.security.AdminTokenService;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 后台会话中的权限集合：登录时写入，角色或角色权限变更后刷新已登录用户的会话（API 设计 2.3）。 */
@Service
public class AdminSessionService {

    private static final Logger log = LoggerFactory.getLogger(AdminSessionService.class);

    private final SysUserMapper sysUserMapper;
    private final AdminTokenService adminTokenService;

    public AdminSessionService(SysUserMapper sysUserMapper, AdminTokenService adminTokenService) {
        this.sysUserMapper = sysUserMapper;
        this.adminTokenService = adminTokenService;
    }

    /** 按当前角色计算用户的会话主体：超级管理员为全部权限点，其余为全部角色的权限并集。 */
    public AdminPrincipal principalOf(long userId) {
        return principalsOf(List.of(userId)).get(userId);
    }

    /** 刷新这些用户已登录会话中的权限集合。在事务中调用时于提交后执行，避免回滚后会话已被改写；只按用户批量查询，不逐个查库。 */
    public void refreshPermissions(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        List<Long> ids = List.copyOf(userIds);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            refreshQuietly(ids);
                        }
                    });
        } else {
            refreshQuietly(ids);
        }
    }

    /**
     * 立即吊销该用户全部令牌（停用、删除、重置密码）。先在事务内吊销，Redis 不可用时接口报错、数据库回滚，不会出现"已停用但令牌仍有效"；
     * 提交后再吊销一次，清掉提交前这段时间里用旧状态登录签发的令牌；提交后才签发的由登录时的复查（AdminAuthService）拦下。
     */
    public void revokeAll(long userId) {
        adminTokenService.revokeAll(userId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            try {
                                adminTokenService.revokeAll(userId);
                            } catch (RuntimeException ex) {
                                log.error("提交后再次吊销后台令牌失败：userId={}", userId, ex);
                            }
                        }
                    });
        }
    }

    /** 数据库变更已提交，刷新失败（如 Redis 短暂不可用）不能让接口报错；会话最迟随令牌过期（8 小时）更新。 */
    private void refreshQuietly(List<Long> userIds) {
        try {
            doRefresh(userIds);
        } catch (RuntimeException ex) {
            log.error("刷新后台会话权限失败：userIds={}", userIds, ex);
        }
    }

    private void doRefresh(List<Long> userIds) {
        principalsOf(userIds).values().forEach(adminTokenService::refresh);
    }

    private Map<Long, AdminPrincipal> principalsOf(List<Long> userIds) {
        Set<Long> superAdminIds = sysUserMapper.selectSuperAdminUserIds(userIds);
        List<String> allPermissions =
                superAdminIds.isEmpty() ? List.of() : sysUserMapper.selectAllPermissionCodes();
        Map<Long, Set<String>> permissionsByUser = new LinkedHashMap<>();
        if (superAdminIds.size() < userIds.size()) {
            for (UserPermissionCode row : sysUserMapper.selectPermissionCodesOfUsers(userIds)) {
                permissionsByUser
                        .computeIfAbsent(row.userId(), id -> new LinkedHashSet<>())
                        .add(row.code());
            }
        }
        Map<Long, AdminPrincipal> principals = new LinkedHashMap<>();
        for (Long userId : userIds) {
            boolean superAdmin = superAdminIds.contains(userId);
            Set<String> permissions =
                    superAdmin
                            ? new LinkedHashSet<>(allPermissions)
                            : permissionsByUser.getOrDefault(userId, new LinkedHashSet<>());
            principals.put(userId, new AdminPrincipal(userId, superAdmin, permissions));
        }
        return principals;
    }
}
