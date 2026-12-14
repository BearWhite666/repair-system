package edu.campus.repair.common.security;

import java.time.Instant;
import java.util.List;

/**
 * JWT 解析后的声明。
 *
 * @param userId 用户 ID
 * @param roles 角色码
 * @param permissions 权限码
 * @param tokenVersion 失效版本
 * @param mustChangePassword 是否必须改密
 * @param jti token 唯一 ID
 * @param expiresAt 过期时间
 */
public record JwtClaims(
        long userId,
        List<String> roles,
        List<String> permissions,
        int tokenVersion,
        boolean mustChangePassword,
        String jti,
        Instant expiresAt
) {
}