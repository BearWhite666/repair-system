package edu.campus.repair.common.dto;

import java.util.List;

/**
 * 当前登录用户上下文。
 *
 * @param id 用户 ID
 * @param username 登录名
 * @param displayName 姓名
 * @param roles 角色码
 * @param permissions 权限码
 * @param mustChangePassword 是否必须改密
 */
public record CurrentUser(
        long id,
        String username,
        String displayName,
        List<String> roles,
        List<String> permissions,
        boolean mustChangePassword
) {
    /**
     * 判断业务权限，ADMIN 拥有全部权限。
     * @param permission 权限码
     * @return 是否允许
     */
    public boolean hasPermission(String permission) {
        return hasRole("ADMIN") || permissions.contains(permission);
    }

    /**
     * 判断是否拥有指定角色。
     *
     * @param role 角色码
     * @return 是否拥有
     */
    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}