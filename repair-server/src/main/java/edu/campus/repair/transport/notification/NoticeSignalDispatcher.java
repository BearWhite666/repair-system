package edu.campus.repair.transport.notification;

import edu.campus.repair.common.dto.ChatModels.ChatChanged;
import edu.campus.repair.common.dto.NotificationFeedModels.FeedChanged;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 提交事务后最多提示本人有版本变化；该非持久通道永远不替代 HTTP 补偿。 */
@Component
public class NoticeSignalDispatcher {
    private final NoticeSocketGateway gateway;
    private final ObjectProvider<NoticeSignalRelay> relay;
    private final MeterRegistry meter;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), job -> {
                Thread thread = new Thread(job, "notice-feed-hint");
                thread.setDaemon(true);
                return thread;
            });

    /** 使用有限队列将可丢失的提示网络发送从数据库提交线程分离。 */
    public NoticeSignalDispatcher(NoticeSocketGateway gateway, ObjectProvider<NoticeSignalRelay> relay, MeterRegistry meter) {
        this.gateway = gateway;
        this.relay = relay;
        this.meter = meter;
    }

    /** 事务回滚时不发送；服务忙时丢弃提示但不会丢失消息。 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(FeedChanged event) {
        submit(() -> deliver(event));
    }

    /** 仅在消息或个人已读游标事务提交后向本账号多端提示聊天状态变化。 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterChatCommit(ChatChanged event) {
        submit(() -> deliverChat(event));
    }

    private void submit(Runnable job) {
        try {
            executor.execute(job);
        } catch (RejectedExecutionException ex) {
            meter.counter("repair.notification.hint.dropped", "reason", "busy").increment();
        }
    }

    /** 停止后无需重放提示；客户端重连从持久化数据获取。 */
    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    private void deliverChat(ChatChanged event) {
        if (event.receiverId() <= 0) {
            return;
        }
        gateway.signalChat(event.receiverId());
        try {
            NoticeSignalRelay remote = relay.getIfAvailable();
            if (remote != null) {
                remote.sendChat(event);
            }
        } catch (RuntimeException ex) {
            meter.counter("repair.notification.hint.dropped", "reason", "broker").increment();
        }
    }

    private void deliver(FeedChanged event) {
        gateway.signal(event.receiverId(), event.revision());
        try {
            NoticeSignalRelay remote = relay.getIfAvailable();
            if (remote != null) {
                remote.send(event);
            }
        } catch (RuntimeException ex) {
            meter.counter("repair.notification.hint.dropped", "reason", "broker").increment();
        }
    }
}
