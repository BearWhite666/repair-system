package edu.campus.repair.common.security;

/**
 * JWT 解析失败异常。
 */
public class JwtAuthenticationException extends RuntimeException {
    /**
     * 构造异常。
     *
     * @param message 说明
     * @param cause 原因
     */
    public JwtAuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * 构造异常。
     *
     * @param message 说明
     */
    public JwtAuthenticationException(String message) {
        super(message);
    }
}