package edu.campus.repair.common.security;

import java.time.Instant;

/**
 * 签发的 token。
 *
 * @param value JWT 字符串
 * @param expiresAt 过期时间
 */
public record Token(String value, Instant expiresAt) {
}