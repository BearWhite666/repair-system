package edu.campus.repair.common.security;

import java.time.Duration;

/**
 * 访问令牌存储：以 jti 为键维护服务端 allowlist。
 */
public interface TokenStore {

    /**
     * 保存已签发的 token。
     *
     * @param jti token 唯一 ID
     * @param userId 用户 ID
     * @param ttl 剩余有效期
     */
    void save(String jti, long userId, Duration ttl);

    /**
     * 判断 token 是否仍在 allowlist 中。
     *
     * @param jti token 唯一 ID
     * @param userId 用户 ID
     * @return 存在且归属一致时为 true
     */
    boolean isActive(String jti, long userId);

    /**
     * 删除 token。
     *
     * @param jti token 唯一 ID
     */
    void delete(String jti);
}