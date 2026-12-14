package com.zhiduoxing.modules.iam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiduoxing.modules.iam.dto.RoleSummary;
import com.zhiduoxing.modules.iam.entity.SysUser;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /** 用户 ID 与其拥有的一个权限点编码。 */
    record UserPermissionCode(long userId, String code) {}

    @Select(
            """
            SELECT r.id AS role_id, r.name, r.code
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE ur.user_id = #{userId}
            ORDER BY r.id
            """)
    List<RoleSummary> selectRoles(long userId);

    /** 多个用户各自的权限点并集，按权限点顺序。 */
    @Select(
            """
            <script>
            SELECT x.user_id, x.code
            FROM (
                SELECT DISTINCT ur.user_id, p.code, p.sort_order
                FROM sys_user_role ur
                JOIN sys_role_permission rp ON rp.role_id = ur.role_id
                JOIN sys_permission p ON p.id = rp.permission_id
                WHERE ur.user_id IN
                <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ) x
            ORDER BY x.user_id, x.sort_order
            </script>
            """)
    List<UserPermissionCode> selectPermissionCodesOfUsers(
            @Param("userIds") Collection<Long> userIds);

    /** 给定用户中拥有超级管理员角色的用户。 */
    @Select(
            """
            <script>
            SELECT ur.user_id
            FROM sys_user_role ur
            JOIN sys_role r ON r.id = ur.role_id
            WHERE r.code = 'SUPER_ADMIN' AND ur.user_id IN
            <foreach collection="userIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    Set<Long> selectSuperAdminUserIds(@Param("userIds") Collection<Long> userIds);

    @Select("SELECT code FROM sys_permission ORDER BY sort_order")
    List<String> selectAllPermissionCodes();

    /** 只更新最近登录时间：登录不算对账号资料的修改，不动 updated_at。 */
    @Update("UPDATE sys_user SET last_login_at = now() WHERE id = #{userId}")
    void updateLastLoginAt(long userId);
}
