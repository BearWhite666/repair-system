package edu.campus.repair.util;

import edu.campus.repair.common.security.JwtAuthenticationException;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.Token;
import edu.campus.repair.entity.UserAccount;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * JWT 工具：签发、解析、过期与签名校验。
 */
@Component
public class JwtUtil {
    private final SecretKey key;
    private final Duration ttl;
    private final String issuer;
    private final Clock clock;

    /**
     * 构造 JWT 工具。
     *
     * @param secret HS256 密钥，至少 32 字节
     * @param ttlSeconds 有效期秒数
     * @param issuer 签发者
     * @param clock 时钟
     */
    public JwtUtil(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.ttl-seconds:7200}") long ttlSeconds,
            @Value("${app.jwt.issuer:campus-repair}") String issuer,
            Clock clock
    ) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = Duration.ofSeconds(ttlSeconds);
        this.issuer = issuer;
        this.clock = clock;
    }

    /**
     * 签发 JWT。
     *
     * @param user 用户
     * @param roles 角色码
     * @param permissions 权限码
     * @return token 与过期时间
     */
    public Token generate(UserAccount user, List<String> roles, List<String> permissions) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        String jti = UUID.randomUUID().toString();
        String value = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .issuer(issuer)
                .claim("roles", roles)
                .claim("perms", permissions)
                .claim("tv", user.getTokenVersion())
                .claim("mcp", user.isMustChangePassword())
                .id(jti)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new Token(value, jti, expiresAt);
    }

    /**
     * 解析并校验 JWT；过期判断以注入的时钟为准，与签发使用同一时钟。
     *
     * @param token JWT 字符串
     * @return 声明
     * @throws JwtAuthenticationException 签名、格式或过期错误
     */
    @SuppressWarnings("unchecked")
    public JwtClaims parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .requireIssuer(issuer)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new JwtClaims(
                    Long.parseLong(claims.getSubject()),
                    (List<String>) claims.get("roles", List.class),
                    (List<String>) claims.get("perms", List.class),
                    claims.get("tv", Integer.class),
                    Boolean.TRUE.equals(claims.get("mcp", Boolean.class)),
                    claims.getId(),
                    claims.getExpiration().toInstant()
            );
        } catch (JwtException | IllegalArgumentException ex) {
            throw new JwtAuthenticationException("invalid token", ex);
        }
    }

    /**
     * 返回 token 有效期秒数。
     *
     * @return 秒数
     */
    public long ttlSeconds() {
        return ttl.toSeconds();
    }
}