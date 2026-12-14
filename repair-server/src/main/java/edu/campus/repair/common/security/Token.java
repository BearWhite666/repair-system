package edu.campus.repair.common.security;

import java.time.Instant;

/**
 * 签发的 token。
 *
 * @param value JWT 字符串
 * @param jti token 唯一 ID
 * @param expiresAt 过期时间
 */
public record Token(String value, String jti, Instant expiresAt) {
}