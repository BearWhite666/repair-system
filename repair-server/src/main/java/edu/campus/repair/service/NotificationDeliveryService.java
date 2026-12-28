package edu.campus.repair.service;

import edu.campus.repair.common.dto.NotificationDeliveryModels.Claim;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Envelope;
import edu.campus.repair.mapper.NotificationOutboxMapper;
import edu.campus.repair.mapper.NotificationOutboxMapper.Event;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 直写与 Broker 消费复用同一数据库事实、本人通知版本和幂等提交方式。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationDeliveryService {
    private static final int[] RETRIES_SECONDS = {5, 30, 120};
    private static final int MAXIMUM_ATTEMPTS = RETRIES_SECONDS.length + 1;
    private final NotificationOutboxMapper outbox;
    private final NotificationFeedService feed;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final MeterRegistry metrics;
    @Value("${notification.delivery.lease-seconds:60}")
    private long leaseSeconds;

    /** 将短事务中的 READY/过期行准确申领；网络确认在该事务提交之后发生。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Claim> claim(String workerId, int limit) {
        if (workerId == null || workerId.isBlank() || workerId.length() > 96 || limit < 1 || limit > 50) {
            throw new IllegalArgumentException("无效的通知申领参数");
        }
        Timestamp now = now();
        Timestamp expires = after(now, Math.max(10, leaseSeconds));
        List<Claim> claims = new ArrayList<>();
        for (var event : outbox.due(now, limit, true)) {
            if (event.attempts() >= MAXIMUM_ATTEMPTS) {
                outbox.exhaust(event, now);
                continue;
            }
            String token = UUID.randomUUID().toString();
            if (outbox.claim(event, workerId, token, now, expires, MAXIMUM_ATTEMPTS) == 1) {
                claims.add(new Claim(event.envelope(), token, event.attempts() + 1));
            }
        }
        return List.copyOf(claims);
    }

    /** broker 同时给出 ACK 且未退回不可路由消息时推进；不是已交付。 */
    public void acknowledge(Claim claim) {
        outbox.published(claim.envelope(), claim.token(), now());
    }

    /** 失败状态只认可本轮令牌，超过重试预算保留原因及原始业务键。 */
    public void fail(Claim claim, String failureCode) {
        Timestamp now = now();
        int attempt = claim.attempt();
        boolean exhausted = attempt >= MAXIMUM_ATTEMPTS;
        Timestamp due = exhausted ? now : after(now, RETRIES_SECONDS[Math.max(0, attempt - 1)]);
        outbox.publishFailed(claim.envelope(), claim.token(), safeCode(failureCode), exhausted ? "FAILED" : "READY", due);
    }

    /** 消费行锁范围内检查原信封，与幂等通知和已交付状态一起提交。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean consume(Envelope envelope) {
        if (!supported(envelope)) {
            return false;
        }
        var event = outbox.locked(envelope).orElse(null);
        if (event == null || !event.envelope().equals(envelope)) {
            return false;
        }
        if ("CANCELLED".equals(event.state())) {
            metrics.counter("repair.notification.consumer.cancelled").increment();
            return true;
        }
        if ("DELIVERED".equals(event.state()) || !deliver(event)) {
            metrics.counter("repair.notification.consumer.duplicate").increment();
        }
        return true;
    }

    /** 提交终态意图后才能让代理可靠死信化；无匹配、已取消或已交付时返回 false。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean deadLetter(Envelope envelope, String failureCode) {
        if (!supported(envelope)) {
            return false;
        }
        return outbox.locked(envelope).filter(event -> envelope.equals(event.envelope())
                && !"CANCELLED".equals(event.state()) && !"DELIVERED".equals(event.state()))
                .map(event -> {
                    outbox.dead(envelope, safeCode(failureCode));
                    return true;
                }).orElse(false);
    }

    /** 消费重试耗尽意图已经提交但代理尚未拒绝原消息时，恢复者应可靠死信化，而非再次落库。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean terminalDeadPending(Envelope envelope) {
        if (!supported(envelope)) {
            return false;
        }
        return outbox.locked(envelope).filter(event -> envelope.equals(event.envelope())
                && "FAILED".equals(event.state()) && "CONSUME_EXHAUSTED".equals(event.failureCode())).isPresent();
    }

    /** 仅供受控运维按原始信封重放一个明确的失败事件；不暴露给 HTTP 或批量重放。 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean replayFailed(Envelope envelope) {
        if (!supported(envelope)) {
            return false;
        }
        return outbox.locked(envelope).filter(event -> envelope.equals(event.envelope()) && "FAILED".equals(event.state()))
                .map(event -> outbox.replay(envelope, now()) == 1).orElse(false);
    }

    /** DIRECT 模式复用事务落库，不领取 broker 的 PUBLISHED 或未过期租约。 */
    public void directBatch() {
        Timestamp now = now();
        for (var candidate : outbox.due(now, 50, false)) {
            try {
                transactions.executeWithoutResult(ignored -> outbox.locked(candidate.envelope())
                        .filter(event -> "READY".equals(event.state()) && !event.due().after(now))
                        .ifPresent(this::deliver));
            } catch (RuntimeException ex) {
                log.warn("直写通知失败，等待重试 key={}", candidate.envelope().eventKey(), ex);
                outbox.directFailed(candidate.envelope(), now, after(now, 30), after(now, 120));
            }
        }
    }

    /** 技术汇总可供可观测性指标读取；不包含收件人、工单或任何正文。 */
    public record QueueHealth(long oldestReadyAgeSeconds, long expiredLeases, long stalePublished) { }

    /** 未尝试发布、申领超时和已发布未落库分别量化。 */
    public QueueHealth health() {
        Timestamp now = now();
        long readyAge = outbox.oldestReady(now).map(due -> Duration.between(due.toInstant(),
                now.toInstant()).getSeconds()).orElse(0L);
        return new QueueHealth(readyAge, outbox.expiredLeases(now), outbox.stalePublished(after(now, -180)));
    }

    /** 任何消费者重放最多更新原始状态，不重建通知或将已读改回未读。 */
    private boolean deliver(Event event) {
        Envelope item = event.envelope();
        boolean inserted = feed.persist(item.receiverId(), item.ticketId(), item.eventKey(), item.type(),
                event.created(), item.caseId());
        outbox.delivered(item);
        return inserted;
    }

    /** 未知版本、非法尺寸和空标识不可进入本人通知存储。 */
    private boolean supported(Envelope envelope) {
        return envelope != null && envelope.schemaVersion() == 1 && envelope.receiverId() > 0
                && envelope.ticketId() > 0 && envelope.eventKey() != null && !envelope.eventKey().isBlank()
                && envelope.eventKey().length() <= 96 && envelope.type() != null
                && envelope.type().matches("[A-Z][A-Z0-9_]{1,31}");
    }

    /** 原始错误消息可能含敏感信息，失败分类只允许约定标识。 */
    private String safeCode(String raw) {
        return raw != null && raw.matches("[A-Z][A-Z0-9_]{0,47}") ? raw : "DELIVERY_ERROR";
    }

    /** 始终使用同一可测试应用时钟。 */
    private Timestamp now() {
        return new Timestamp(clock.millis());
    }

    /** 从本次扫描时间推算期限，便于稳定恢复与边界测试。 */
    private Timestamp after(Timestamp now, long seconds) {
        return Timestamp.from(now.toInstant().plusSeconds(seconds));
    }
}
