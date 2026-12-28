package edu.campus.repair.service;

import edu.campus.repair.mapper.DispatchQueueMapper;
import edu.campus.repair.common.dto.CurrentUser;
import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Polls committed dispatch work and delivers deduplicated, recipient-scoped notifications. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DispatchDelivery {
    private final NotificationDeliveryService notifications;
    private final NotificationFeedService feed;
    private final DispatchQueueMapper queue;
    private final org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor executor;
    private final AtomicInteger requests = new AtomicInteger();

    /** Published inside a transaction that may make a worker eligible. */
    public record CapacityChanged() { }
    private final DispatchService dispatch;
    @Value("${dispatch.scheduler.enabled:true}")
    private boolean enabled;


    @Value("${notification.delivery.mode:DIRECT}")
    private Mode mode;

    /** 独占的通知投递模式；AMQP 失败时不能自动回退直发。 */
    public enum Mode {
        /** 由隔离的数据库直写流程交付。 */
        DIRECT,
        /** 由 AMQP 发布和消费者交付。 */
        AMQP
    }

    /** Pending orders and notification events keep independent retry state. */
    @Scheduled(fixedDelayString = "${dispatch.scheduler.delay-ms:3000}",
            initialDelayString = "${dispatch.scheduler.initial-delay-ms:3000}")
    public void poll() {
        if (!enabled) {
            return;
        }
        wake();
        deliverEvents();
    }

    /** Only committed changes can wake the consumer. */
    @org.springframework.transaction.event.TransactionalEventListener(CapacityChanged.class)
    public void wake() {
        if (!enabled || requests.getAndIncrement() != 0) {
            return;
        }
        try {
            executor.execute(this::drain);
        } catch (org.springframework.core.task.TaskRejectedException ex) {
            requests.set(0);
            log.warn("Dispatch wake rejected, retry on next poll", ex);
        }
    }

    /** Merge concurrent signals and rescan if another arrived during this pass. */
    private void drain() {
        int pending;
        do {
            pending = requests.get();
            try {
                queue.exclusive(this::scan);
            } catch (RuntimeException ex) {
                log.error("Dispatch scan failed", ex);
            }
        } while (requests.addAndGet(-pending) != 0);
    }

    /** Synchronous pass for isolated verification with scheduling disabled. */
    public void runBatch() {
        queue.exclusive(this::scan);
        deliverEvents();
    }

    /** Each assignment runs through the transactional service proxy. */
    private void scan() {
        Timestamp cutoff = dispatch.now();
        DispatchQueueMapper.Entry cursor = null;
        while (true) {
            var page = queue.page(cutoff, cursor);
            for (var entry : page) {
                cursor = entry;
                try {
                    dispatch.automatic(entry.id());
                } catch (RuntimeException ex) {
                    log.error("Dispatch attempt failed ticketId={}", entry.id(), ex);
                    queue.failed(entry.id(), cutoff, retry(), later());
                }
            }
            if (page.size() < 20) {
                return;
            }
        }
    }

    /** 同一环境只选一种通知路径，维修资格扫描仍由原机制唤醒。 */
    private void deliverEvents() {
        if (mode == Mode.DIRECT) {
            notifications.directBatch();
        }
    }

    /** 旧入口保持本人通知结构，不接受外部指定收件人。 */
    public Map<String, Object> notifications(CurrentUser user) {
        return feed.legacy(user, false);
    }

    /** 独立险情红点统计，不被大量普通派单通知挤出最近列表。 */
    public Map<String, Object> emergencyNotifications(CurrentUser user) {
        return feed.legacy(user, true);
    }

    /** 兼容原单条标读，指定代际时需在本人事务内严格核验。 */
    public void markRead(long id, long receiver, String createdSeq) {
        feed.markRead(id, receiver, createdSeq);
    }

    /** 派单队列失败后的首档退避，不与通知投递共用次数。 */
    private Timestamp retry() {
        return Timestamp.from(dispatch.now().toInstant().plusSeconds(30));
    }

    /** 派单队列失败后的后续退避。 */
    private Timestamp later() {
        return Timestamp.from(dispatch.now().toInstant().plusSeconds(120));
    }
}
