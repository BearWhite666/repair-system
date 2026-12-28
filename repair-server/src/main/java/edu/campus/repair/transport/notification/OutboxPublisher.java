package edu.campus.repair.transport.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.campus.repair.common.dto.NotificationDeliveryModels.Claim;
import edu.campus.repair.service.NotificationDeliveryService;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static edu.campus.repair.config.NoticeAmqpConfiguration.EVENTS;

/** 短事务领取、事务外发布、按本次 token 条件回写；不干预现有派单唤醒。 */
@Component
@Slf4j
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class OutboxPublisher {
    private final NotificationDeliveryService delivery;
    private final ConfirmedNoticePublisher publisher;
    private final ObjectMapper json;
    private final int batchSize;
    private final String workerId = "notice-" + UUID.randomUUID();
    private final AtomicBoolean polling = new AtomicBoolean();
    private final AtomicBoolean sampling = new AtomicBoolean();
    private final ExecutorService background = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "notice-outbox-publisher");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong oldest = new AtomicLong();
    private final AtomicLong expired = new AtomicLong();
    private final AtomicLong stale = new AtomicLong();

    /** 注册低基数投递水位指标并使用小批领取，避免等待回执期间越过租约。 */
    public OutboxPublisher(NotificationDeliveryService delivery, ConfirmedNoticePublisher publisher,
            ObjectMapper json, MeterRegistry meters, @Value("${notification.delivery.batch-size:4}") int batchSize) {
        this.delivery = delivery;
        this.publisher = publisher;
        this.json = json;
        this.batchSize = batchSize;
        meters.gauge("repair.notification.outbox.oldest.ready.seconds", oldest);
        meters.gauge("repair.notification.outbox.expired.leases", expired);
        meters.gauge("repair.notification.outbox.stale.published", stale);
    }

    /** 定期发布新有资格事件，消费与发布回执允许乱序。 */
    @Scheduled(fixedDelayString = "${notification.delivery.poll-ms:1000}")
    public void poll() {
        submit(polling, this::publishBatch);
    }

    /** 定期采样滞留与过期租约，代理中断时不自行切回直接路径。 */
    @Scheduled(fixedDelayString = "${notification.delivery.health-ms:30000}")
    public void sampleHealth() {
        submit(sampling, this::collectHealth);
    }

    /** 关闭后台发布线程；未确认事件由数据库租约恢复。 */
    @PreDestroy
    public void shutdown() {
        background.shutdownNow();
    }

    private void submit(AtomicBoolean active, Runnable job) {
        if (!active.compareAndSet(false, true)) {
            return;
        }
        try {
            background.execute(() -> {
                try {
                    job.run();
                } catch (RuntimeException ex) {
                    log.warn("通知出箱后台任务暂不可用 [{}]", ex.getClass().getSimpleName());
                } finally {
                    active.set(false);
                }
            });
        } catch (RejectedExecutionException ex) {
            active.set(false);
        }
    }

    private void publishBatch() {
        for (Claim claim : delivery.claim(workerId, batchSize)) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            try {
                publish(claim);
            } catch (RuntimeException ex) {
                // 未能回写时保留租约，等下次恢复；日志不打印事件或连接数据。
                log.warn("通知发布未完成回写，等待租约恢复 [{}]", ex.getClass().getSimpleName());
            }
        }
    }

    private void collectHealth() {
        NotificationDeliveryService.QueueHealth status = delivery.health();
        oldest.set(status.oldestReadyAgeSeconds());
        expired.set(status.expiredLeases());
        stale.set(status.stalePublished());
    }

    private void publish(Claim claim) {
        var envelope = claim.envelope();
        if (!NoticeWireFormat.supported(envelope)) {
            delivery.fail(claim, "INVALID_EVENT");
            return;
        }
        var result = publisher.send(EVENTS, NoticeWireFormat.route(envelope),
                NoticeWireFormat.encode(json, envelope, 0, null));
        if (result == ConfirmedNoticePublisher.Result.OK) {
            delivery.acknowledge(claim);
        } else {
            delivery.fail(claim, result.name());
        }
    }
}
