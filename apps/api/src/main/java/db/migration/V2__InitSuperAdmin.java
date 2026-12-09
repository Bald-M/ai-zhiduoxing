package db.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.regex.Pattern;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 创建初始超级管理员（API 设计 2.4）：登录账号和初始密码来自部署环境变量 INIT_SUPER_ADMIN_USERNAME、
 * INIT_SUPER_ADMIN_PASSWORD，不写入仓库。密码用 BCrypt 加密后入库，并关联预置角色 SUPER_ADMIN。
 */
public class V2__InitSuperAdmin extends BaseJavaMigration {

    private static final String USERNAME_PLACEHOLDER = "init-super-admin-username";
    private static final String PASSWORD_PLACEHOLDER = "init-super-admin-password";
    private static final String REAL_NAME = "超级管理员";

    /** 与 API 设计 2.7 的后台登录账号、密码规则一致。 */
    private static final Pattern USERNAME_RULE = Pattern.compile("^[A-Za-z0-9_]{4,32}$");

    private static final Pattern PASSWORD_RULE =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,64}$");

    @Override
    public void migrate(Context context) throws SQLException {
        Map<String, String> placeholders = context.getConfiguration().getPlaceholders();
        String username = placeholders.getOrDefault(USERNAME_PLACEHOLDER, "").trim();
        String password = placeholders.getOrDefault(PASSWORD_PLACEHOLDER, "");
        if (!USERNAME_RULE.matcher(username).matches()) {
            throw new IllegalStateException("INIT_SUPER_ADMIN_USERNAME 未配置或不合法：需 4–32 位字母、数字、下划线");
        }
        if (!PASSWORD_RULE.matcher(password).matches()) {
            throw new IllegalStateException("INIT_SUPER_ADMIN_PASSWORD 未配置或不合法：需 8–64 位且同时包含字母和数字");
        }

        Connection connection = context.getConnection();
        long userId =
                insertUser(connection, username, new BCryptPasswordEncoder().encode(password));
        long roleId = findSuperAdminRoleId(connection);
        try (PreparedStatement statement =
                connection.prepareStatement(
                        "INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)")) {
            statement.setLong(1, userId);
            statement.setLong(2, roleId);
            statement.executeUpdate();
        }
    }

    private static long insertUser(Connection connection, String username, String passwordHash)
            throws SQLException {
        try (PreparedStatement statement =
                connection.prepareStatement(
                        "INSERT INTO sys_user (username, password_hash, real_name, status)"
                                + " VALUES (?, ?, ?, 'ENABLED') RETURNING id")) {
            statement.setString(1, username);
            statement.setString(2, passwordHash);
            statement.setString(3, REAL_NAME);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        }
    }

    private static long findSuperAdminRoleId(Connection connection) throws SQLException {
        try (PreparedStatement statement =
                        connection.prepareStatement(
                                "SELECT id FROM sys_role WHERE code = 'SUPER_ADMIN'");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new IllegalStateException("缺少预置角色 SUPER_ADMIN，请先执行 V1 迁移");
            }
            return resultSet.getLong(1);
        }
    }
}
