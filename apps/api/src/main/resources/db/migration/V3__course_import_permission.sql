-- 课程库 Excel 导入（2026-12-15 确认，API 设计 2.4、ADM-91、ADM-92）：
-- 新增权限点 course:import，并按预置角色"内容运营"的默认权限（course:*）授予。
INSERT INTO sys_permission (code, menu_code, menu_name, action, sort_order)
VALUES ('course:import', 'course', '课程库', 'IMPORT', 36);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.code = 'course:import'
WHERE r.code = 'CONTENT_OPERATOR';
