package edu.campus.repair.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.AuditEvent;
import edu.campus.repair.common.dto.AuditFailure;
import edu.campus.repair.common.dto.CurrentUser;
import edu.campus.repair.common.error.BizException;
import edu.campus.repair.common.response.BizCode;
import edu.campus.repair.mapper.AuditLogMapper;
import edu.campus.repair.mapper.AuditLogMapper.Row;
import edu.campus.repair.util.TraceIdUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 同事务关键审计及安全失败写入的实际存储端。 */
@Service
@RequiredArgsConstructor
public class DatabaseAuditService implements CriticalAuditWriter {
    private static final Logger log = LoggerFactory.getLogger(DatabaseAuditService.class);
    private static final Set<String> ROLES = Set.of("ADMIN", "WORKER", "REPORTER");
    private final AuditLogMapper mapper;
    private final ObjectMapper json;
    private final Clock clock;

    /** 按可信请求身份追加审计成功行。 */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void appendInTransaction(AuditEvent event) {
        Actor actor = authenticated();
        if (actor.id() == null) {
            throw new BizException(BizCode.FORBIDDEN, "AUDIT_ACTOR_REQUIRED", "缺少操作身份");
        }
        append(event, actor);
    }

    /** 用已由认证流程验证的账号记录尚未建立会话的成功操作。 */
    @Transactional(propagation = Propagation.MANDATORY)
    void appendVerified(AuditEvent event, Long verifiedActorId, java.util.List<String> verifiedRoles) {
        if (verifiedActorId == null || verifiedActorId < 1) {
            throw new BizException(BizCode.FORBIDDEN, "AUDIT_ACTOR_REQUIRED", "缺少操作身份");
        }
        String roles = verifiedRoles.stream().filter(ROLES::contains).distinct().sorted().collect(Collectors.joining(","));
        append(event, new Actor(verifiedActorId, "USER", roles.isEmpty() ? null : roles));
    }

    /** 独立短事务追加固定失败原因，仅供经过安全边界的报告器。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 3)
    void appendFailure(AuditFailure event) {
        AuditPolicy.validate(event.action(), event.resourceType(), event.resourceId(), event.attemptId(), false);
        AuditPolicy.validateFailure(event.action(), event.result(), event.reasonCode());
        Actor actor = authenticated();
        Row row = row(actor, event.action(), event.resourceType(), event.resourceId(), event.result(), event.reasonCode(),
                null, null, "FAILURE", event.attemptId());
        persist(row);
    }

    /** 成功不可由外部提供，数据库失败必须使业务失败。 */
    private void append(AuditEvent event, Actor actor) {
        AuditPolicy.validate(event.action(), event.resourceType(), event.resourceId(), event.operationId(), true);
        Row row = row(actor, event.action(), event.resourceType(), event.resourceId(), "SUCCESS", null,
                encode(AuditPolicy.projection(event.action(), event.before())),
                encode(AuditPolicy.projection(event.action(), event.after())), "SUCCESS", event.operationId());
        try {
            persist(row);
        } catch (BizException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.error("critical audit write failed traceId={} exceptionType={}", row.traceId(), ex.getClass().getSimpleName());
            throw new BizException(BizCode.INTERNAL, "AUDIT_WRITE_FAILED", "操作未保存，请重试");
        }
    }

    /** 同一业务操作只留一行；不同内容复用编号以冲突回滚。 */
    private void persist(Row row) {
        try {
            if (mapper.insert(row) != 1) {
                throw new IllegalStateException("audit insert did not save a row");
            }
        } catch (DuplicateKeyException ex) {
            Row previous = mapper.lockOperation(row.operationKey()).orElseThrow(() -> ex);
            if (!sameOutcome(previous, row)) {
                throw new BizException(BizCode.CONFLICT, "AUDIT_OPERATION_CONFLICT", "操作记录已更新，请重试");
            }
        }
    }

    /** 比对确定性投影，不用当前追踪编号或时间覆盖旧记录。 */
    private boolean sameOutcome(Row previous, Row current) {
        return Objects.equals(previous.actorId(), current.actorId()) && Objects.equals(previous.actorKind(), current.actorKind())
                && Objects.equals(previous.action(), current.action()) && Objects.equals(previous.resourceType(), current.resourceType())
                && Objects.equals(previous.resourceId(), current.resourceId()) && Objects.equals(previous.result(), current.result())
                && Objects.equals(previous.reason(), current.reason()) && Objects.equals(previous.before(), current.before())
                && Objects.equals(previous.after(), current.after());
    }

    /** 封装 UTC 时间与可信上下文；幂等键仅保存受命名空间约束的摘要。 */
    private Row row(Actor actor, String action, String type, Long resourceId, String result, String reason,
                    String before, String after, String namespace, String operationId) {
        String key = namespace + ":" + action + ":" + type + ":" + resourceId + ":" + operationId;
        return new Row(0, actor.id(), actor.kind(), actor.roles(), action, type, resourceId, result, reason,
                before, after, TraceIdUtil.current(), clock.instant(), digest(key));
    }

    /** 从已认证主体取操作人，不读取原始请求或凭证。 */
    private Actor authenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof CurrentUser user) {
            String roles = user.roles().stream().filter(ROLES::contains).distinct().sorted().collect(Collectors.joining(","));
            return new Actor(user.id(), "USER", roles.isEmpty() ? null : roles);
        }
        return new Actor(null, "ANONYMOUS", null);
    }

    /** 序列化白名单字段，溢出时拒绝而非截断 JSON。 */
    private String encode(Map<String, Object> projection) {
        if (projection.isEmpty()) {
            return null;
        }
        try {
            String serialized = json.writeValueAsString(projection);
            if (serialized.length() > 1024) {
                throw new IllegalArgumentException("audit projection too long");
            }
            return serialized;
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("invalid audit projection");
        }
    }

    /** 摘要仅用于数据库稳定去重，不保存调用者原始操作编号。 */
    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    /** 已认证身份投影。 */
    private record Actor(Long id, String kind, String roles) {
    }
}
