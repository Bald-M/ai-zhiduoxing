package com.zhiduoxing.testsupport;

import com.zhiduoxing.modules.iam.service.AdminSessionService;
import com.zhiduoxing.security.AdminTokenService;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 测试用后台账号：直接写库建用户、分配角色，并按当前角色签发后台令牌（与登录写入的会话一致）。 */
@Component
public class AdminAccounts {

    private final JdbcTemplate jdbcTemplate;
    private final AdminSessionService adminSessionService;
    private final AdminTokenService adminTokenService;

    AdminAccounts(
            JdbcTemplate jdbcTemplate,
            AdminSessionService adminSessionService,
            AdminTokenService adminTokenService) {
        this.jdbcTemplate = jdbcTemplate;
        this.adminSessionService = adminSessionService;
        this.adminTokenService = adminTokenService;
    }

    /** 新建启用的系统用户，账号随机，避免用例之间互相影响。 */
    public long createUser(String realName) {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return jdbcTemplate.queryForObject(
                "INSERT INTO sys_user (username, password_hash, real_name, status)"
                        + " VALUES (?, 'not-used', ?, 'ENABLED') RETURNING id",
                Long.class,
                username,
                realName);
    }

    public void assignRole(long userId, long roleId) {
        jdbcTemplate.update(
                "INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    public long presetRoleId(String code) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE code = ?", Long.class, code);
    }

    /** 建一个自定义角色并授予这些权限点。 */
    public long createRole(String name, String... permissionCodes) {
        long roleId =
                jdbcTemplate.queryForObject(
                        "INSERT INTO sys_role (name, is_preset) VALUES (?, false) RETURNING id",
                        Long.class,
                        name);
        for (String code : permissionCodes) {
            jdbcTemplate.update(
                    "INSERT INTO sys_role_permission (role_id, permission_id)"
                            + " SELECT ?, id FROM sys_permission WHERE code = ?",
                    roleId,
                    code);
        }
        return roleId;
    }

    /** 建用户、分配角色并签发令牌，返回 Authorization 请求头的值。 */
    public String bearerOf(long userId) {
        return "Bearer " + adminTokenService.issue(adminSessionService.principalOf(userId)).token();
    }

    public String newUserWithRole(String realName, long roleId) {
        long userId = createUser(realName);
        assignRole(userId, roleId);
        return bearerOf(userId);
    }
}
