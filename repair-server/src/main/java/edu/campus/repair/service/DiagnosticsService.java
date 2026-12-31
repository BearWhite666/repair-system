package edu.campus.repair.service;

import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.dto.DiagnosticsModels.Lookup;
import edu.campus.repair.common.dto.DiagnosticsModels.Receipt;
import edu.campus.repair.common.dto.DiagnosticsModels.ServerError;
import edu.campus.repair.common.dto.DiagnosticsModels.Status;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.DiagnosticErrorMapper;
import edu.campus.repair.util.TraceIdUtil;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 基础诊断查询和按窗口限制的数据收集。 */
@Service
@RequiredArgsConstructor
public class DiagnosticsService {
    private static final Logger log = LoggerFactory.getLogger(DiagnosticsService.class);
    private static final Logger STRUCTURED = LoggerFactory.getLogger("repair.diagnostics");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration RETENTION = Duration.ofDays(30);
    private static final Set<String> KINDS = Set.of("VUE_ERROR", "WINDOW_ERROR", "UNHANDLED_REJECTION");
    private static final Set<String> ROUTES = Set.of("HOME", "LOGIN", "USER", "WORKER", "ADMIN", "UNKNOWN");
    private static final String NOT_CONFIGURED = "NOT_CONFIGURED";
    private final DiagnosticErrorMapper mapper;
    private final AuditQueryService audit;
    private final Clock clock;
    private final Map<Long, Integer> actorCounts = new HashMap<>();
    private long minute = Long.MIN_VALUE;
    private int anonymousCount;
    private int clientCount;
    private int serverCount;

    /** 保存固定字段；持久化失败时不得返回受理凭证。 */
    public Receipt accept(CurrentUser actor, String kind, String route, String release) {
        if (kind == null || !KINDS.contains(kind) || route == null || !ROUTES.contains(route)
                || release != null && !release.matches("[0-9a-zA-Z._-]{1,32}")) {
            throw new BizException(BizCode.VALIDATION, "TELEMETRY_INVALID", "上报格式不正确");
        }
        Instant now = clock.instant();
        if (!permit(now, actor == null ? null : actor.id(), false)) {
            throw new BizException(BizCode.TOO_MANY_REQUESTS, "TELEMETRY_LIMIT", "上报次数已达上限");
        }
        String trace = audit.normalTrace(TraceIdUtil.current());
        for (int attempt = 0; attempt < 3; attempt++) {
            byte[] entropy = new byte[8];
            RANDOM.nextBytes(entropy);
            String code = "D-" + HexFormat.of().withUpperCase().formatHex(entropy);
            try {
                save(code, trace, "CLIENT", kind, route, now);
                return new Receipt(code, trace);
            } catch (DuplicateKeyException ignored) {
                // 短码碰撞时生成新编号。
            }
        }
        throw new BizException(BizCode.INTERNAL, "TELEMETRY_UNAVAILABLE", "暂时无法保存上报");
    }

    /** 记录服务端固定错误分类，失败不覆盖原响应。 */
    @EventListener
    public void recordServerError(ServerError event) {
        try {
            Instant now = clock.instant();
            if (permit(now, null, true)) {
                save(null, audit.normalTrace(event.traceId()), "SERVER", "SERVER_ERROR", "UNKNOWN", now);
            }
        } catch (RuntimeException ex) {
            log.warn("diagnostics persistence failed exceptionType={}", ex.getClass().getSimpleName());
        }
    }

    /** 管理员精确按短码或者追踪编号查询当前可用的数据。 */
    @Transactional(readOnly = true)
    public Lookup lookup(CurrentUser actor, String code, String traceId) {
        audit.authorize(actor);
        Instant now = clock.instant();
        if ((traceId == null) == (code == null)) {
            throw new BizException(BizCode.VALIDATION, "DIAGNOSTIC_LOOKUP_INVALID", "请选择一种定位编号");
        }
        String trace = traceId == null ? resolveCode(code, now) : audit.normalTrace(traceId);
        return new Lookup(trace, audit.byTrace(actor, trace), mapper.byTrace(trace, "CLIENT", now),
                mapper.byTrace(trace, "SERVER", now), NOT_CONFIGURED, NOT_CONFIGURED);
    }

    /** 外部日志和链路数据源保持未配置。 */
    public Status status(CurrentUser actor) {
        audit.authorize(actor);
        return new Status(audit.available() ? "AVAILABLE" : "UNAVAILABLE", NOT_CONFIGURED, NOT_CONFIGURED);
    }

    /** 有界回收过期的短期诊断，不删除操作审计。 */
    @Scheduled(fixedDelayString = "${app.diagnostics.prune-millis:600000}", initialDelayString = "${app.diagnostics.prune-millis:600000}")
    public void pruneExpired() {
        try {
            mapper.prune(clock.instant());
        } catch (RuntimeException ex) {
            log.warn("diagnostics prune failed exceptionType={}", ex.getClass().getSimpleName());
        }
    }

    /** 写入数据库后记录最小结构化信息。 */
    private void save(String code, String traceId, String source, String kind, String route, Instant now) {
        if (mapper.insert(code, traceId, source, kind, route, now, now.plus(RETENTION)) != 1) {
            throw new IllegalStateException("diagnostic write did not save");
        }
        STRUCTURED.info("{\"time\":\"{}\",\"service\":\"repair-server\",\"traceId\":\"{}\","
                + "\"source\":\"{}\",\"kind\":\"{}\",\"routeCode\":\"{}\"}", now, traceId, source, kind, route);
    }

    /** 使用可信身份或匿名池计量，不采用客户端自报标识。 */
    private synchronized boolean permit(Instant now, Long actorId, boolean server) {
        long current = now.getEpochSecond() / 60;
        if (current != minute) {
            minute = current;
            actorCounts.clear();
            anonymousCount = 0;
            clientCount = 0;
            serverCount = 0;
        }
        if (server) {
            if (serverCount >= 60) {
                return false;
            }
            serverCount++;
            return true;
        }
        if (clientCount >= 120) {
            return false;
        }
        if (actorId == null) {
            if (anonymousCount >= 20) {
                return false;
            }
            anonymousCount++;
        } else {
            int used = actorCounts.getOrDefault(actorId, 0);
            if (used >= 10) {
                return false;
            }
            actorCounts.put(actorId, used + 1);
        }
        clientCount++;
        return true;
    }

    /** 精确查找短码，未知或过期不返回记录。 */
    private String resolveCode(String code, Instant now) {
        if (!code.matches("D-[A-F0-9]{16}")) {
            throw new BizException(BizCode.VALIDATION, "DIAGNOSTIC_LOOKUP_INVALID", "诊断编号格式无效");
        }
        return mapper.traceForCode(code, now)
                .orElseThrow(() -> new BizException(BizCode.NOT_FOUND, "DIAGNOSTIC_NOT_FOUND", "未找到记录，或编号已过期"));
    }
}
