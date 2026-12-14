package edu.campus.repair.common.dto;

/**
 * 登录结果。
 *
 * @param token JWT
 * @param tokenType 认证类型
 * @param expiresIn 有效期秒数
 * @param user 当前用户
 */
public record LoginResult(String token, String tokenType, long expiresIn, CurrentUser user) {
}