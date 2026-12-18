package edu.campus.repair.support;

import edu.campus.repair.common.security.TokenStore;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Local authentication contract tests do not use or flush an external Redis database. */
@TestConfiguration
public class IsolatedTokenStoreConfig {
    /** Create a dedicated in-memory allowlist per test application context. */
    @Bean
    @Primary
    public TokenStore isolatedTokenStore() {
        record Entry(long user, Instant expires) { }
        return new TokenStore() {
            private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

            /** Remember a token for its lifetime. */
            @Override
            public void save(String jti, long userId, Duration ttl) {
                entries.put(jti, new Entry(userId, Instant.now().plus(ttl)));
            }

            /** Verify user binding and expiry. */
            @Override
            public boolean isActive(String jti, long userId) {
                Entry entry = entries.get(jti);
                return entry != null && entry.user() == userId && Instant.now().isBefore(entry.expires());
            }

            /** Revoke one token. */
            @Override
            public void delete(String jti) {
                entries.remove(jti);
            }
        };
    }
}
