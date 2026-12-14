package edu.campus.repair.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RedisTokenStore 单元测试：键格式、TTL、用户归属与删除。
 */
@ExtendWith(MockitoExtension.class)
class RedisTokenStoreTest {
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> values;

    private RedisTokenStore tokenStore;

    /**
     * 构造被测存储。
     */
    @BeforeEach
    void setUp() {
        tokenStore = new RedisTokenStore(redis);
    }

    /**
     * 保存时使用 jti 键、userId 值与剩余 TTL。
     */
    @Test
    void savesTokenWithJtiKeyAndTtl() {
        when(redis.opsForValue()).thenReturn(values);

        tokenStore.save("jti-1", 100L, Duration.ofMinutes(30));

        verify(values).set("repair:auth:token:jti-1", "100", Duration.ofMinutes(30));
    }

    /**
     * 只有 jti 存在且 userId 一致时才视为有效。
     */
    @Test
    void activeOnlyWhenUserMatches() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get("repair:auth:token:jti-1")).thenReturn("100");

        assertThat(tokenStore.isActive("jti-1", 100L)).isTrue();
        assertThat(tokenStore.isActive("jti-1", 200L)).isFalse();
        assertThat(tokenStore.isActive("jti-2", 100L)).isFalse();
    }

    /**
     * 删除时按键删除 jti。
     */
    @Test
    void deletesByJti() {
        tokenStore.delete("jti-1");

        verify(redis).delete("repair:auth:token:jti-1");
    }
}