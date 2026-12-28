package edu.campus.repair.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.common.security.JwtAuthenticationException;
import edu.campus.repair.common.security.JwtClaims;
import edu.campus.repair.common.security.TokenStore;
import edu.campus.repair.entity.UserAccount;
import edu.campus.repair.mapper.UserAccountMapper;
import edu.campus.repair.util.JwtUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** 在现有登录会话下签发一次性 WebSocket 票据；不在浏览器地址或日志中传递 JWT。 */
@Service
public class NoticeSocketTickets {
    private static final Duration TTL = Duration.ofSeconds(30);
    private static final String PREFIX = "repair:notice:ws-ticket:";
    private static final Pattern FORMAT = Pattern.compile("[0-9a-f]{32}");
    private static final DefaultRedisScript<String> TAKE = new DefaultRedisScript<>(
            "local v=redis.call('GET',KEYS[1]); if v then redis.call('DEL',KEYS[1]); end; return v", String.class);

    private final StringRedisTemplate redis;
    private final JwtUtil jwt;
    private final TokenStore tokens;
    private final UserAccountMapper accounts;
    private final ObjectMapper json;
    private final Clock clock;

    /** 复用现有 Redis、JWT 与账号版本验证。 */
    public NoticeSocketTickets(StringRedisTemplate redis, JwtUtil jwt, TokenStore tokens,
            UserAccountMapper accounts, ObjectMapper json, Clock clock) {
        this.redis = redis;
        this.jwt = jwt;
        this.tokens = tokens;
        this.accounts = accounts;
        this.json = json;
        this.clock = clock;
    }

    /** 对当前登录会话签发 30 秒内有效的单次票据，且期限不得超出原 JWT。 */
    public Ticket issue(CurrentUser user, String authorization) {
        if (user == null || authorization == null || !authorization.startsWith("Bearer ")) {
            throw invalid();
        }
        JwtClaims claims;
        try {
            claims = jwt.parse(authorization.substring(7));
        } catch (JwtAuthenticationException ex) {
            throw invalid();
        }
        Instant issuedAt = clock.instant();
        Identity identity = new Identity(claims.userId(), claims.jti(), claims.tokenVersion(), claims.expiresAt());
        if (claims.userId() != user.id() || !isActive(identity)) {
            throw invalid();
        }
        Duration remaining = Duration.between(issuedAt, claims.expiresAt());
        Duration ttl = remaining.compareTo(TTL) < 0 ? remaining : TTL;
        long seconds = ttl.toSeconds();
        if (seconds < 1) {
            throw invalid();
        }
        String ticket = UUID.randomUUID().toString().replace("-", "");
        try {
            boolean saved = Boolean.TRUE.equals(redis.opsForValue()
                    .setIfAbsent(PREFIX + ticket, json.writeValueAsString(identity), Duration.ofSeconds(seconds)));
            if (!saved) {
                throw unavailable();
            }
        } catch (JsonProcessingException ex) {
            throw unavailable();
        }
        return new Ticket(ticket, seconds);
    }

    /** 原子取得并作废票据；已使用、过期、已退出或已改密均返回 null。 */
    public Identity take(String ticket) {
        if (ticket == null || !FORMAT.matcher(ticket).matches()) {
            return null;
        }
        String raw = redis.execute(TAKE, List.of(PREFIX + ticket));
        if (raw == null) {
            return null;
        }
        try {
            Identity identity = json.readValue(raw, Identity.class);
            return isActive(identity) ? identity : null;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    /** 验证连接对应的原登录会话、账号有效性、首登与令牌版本，不信任浏览器自报身份。 */
    public boolean isActive(Identity identity) {
        if (identity == null || identity.expiresAt() == null || !identity.expiresAt().isAfter(clock.instant())
                || identity.jti() == null || !tokens.isActive(identity.jti(), identity.userId())) {
            return false;
        }
        UserAccount account = accounts.selectById(identity.userId());
        return account != null && account.isActive() && !account.isMustChangePassword()
                && Integer.valueOf(identity.tokenVersion()).equals(account.getTokenVersion());
    }

    private static BizException invalid() {
        return new BizException(BizCode.UNAUTHORIZED, "TOKEN_INVALID", "登录已失效");
    }

    private static BizException unavailable() {
        return new BizException(BizCode.INTERNAL, "WS_TICKET_UNAVAILABLE", "实时通知暂不可用");
    }

    /** 返回给客户端的短票据和有效秒数。 */
    public record Ticket(String ticket, long expiresIn) {
    }

    /** 服务端连接身份；不向客户端或消息队列输出。 */
    public record Identity(long userId, String jti, int tokenVersion, Instant expiresAt) {
    }
}
