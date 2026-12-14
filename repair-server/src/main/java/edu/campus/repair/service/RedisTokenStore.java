package edu.campus.repair.service;

import edu.campus.repair.common.security.TokenStore;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Redis 令牌存储：键为 jti，值为 userId，TTL 与 JWT 剩余有效期一致。
 */
@Service
@RequiredArgsConstructor
public class RedisTokenStore implements TokenStore {
    private static final String KEY_PREFIX = "repair:auth:token:";

    private final StringRedisTemplate redis;

    /**
     * 保存 token 到 Redis。
     *
     * @param jti token 唯一 ID
     * @param userId 用户 ID
     * @param ttl 剩余有效期
     */
    @Override
    public void save(String jti, long userId, Duration ttl) {
        redis.opsForValue().set(key(jti), String.valueOf(userId), ttl);
    }

    /**
     * 判断 token 是否存在且归属一致。
     *
     * @param jti token 唯一 ID
     * @param userId 用户 ID
     * @return 存在且归属一致时为 true
     */
    @Override
    public boolean isActive(String jti, long userId) {
        String value = redis.opsForValue().get(key(jti));
        return value != null && value.equals(String.valueOf(userId));
    }

    /**
     * 删除 token。
     *
     * @param jti token 唯一 ID
     */
    @Override
    public void delete(String jti) {
        redis.delete(key(jti));
    }

    /**
     * 拼接 Redis 键。
     *
     * @param jti token 唯一 ID
     * @return Redis 键
     */
    private String key(String jti) {
        return KEY_PREFIX + jti;
    }
}