package edu.campus.repair.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.FanoutExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 声明可靠投递和可丢失实时提示的独立 RabbitMQ 拓扑；默认 DIRECT 不声明队列。 */
@Configuration
@EnableRabbit
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class NoticeAmqpConfiguration {
    /** 持久的业务事件 topic。 */
    public static final String EVENTS = "repair.notice.events.v1";
    /** 实际通知落库队列。 */
    public static final String PERSIST = "repair.notice.persist.v1";
    /** 经 TTL 回到业务队列的重试交换机。 */
    public static final String RETRY_EXCHANGE = "repair.notice.retry.v1";
    /** 长期失败和无法验证的事件交换机及队列。 */
    public static final String DEAD = "repair.notice.dead.v1";
    /** 跨应用节点的临时版本提醒广播。 */
    public static final String SIGNAL = "repair.notice.signal.v1";
    /** 重试结束时重新投递的内部路由。 */
    public static final String RETRY_RETURN = "notice.retry";
    /** 最终失败的内部路由。 */
    public static final String DEAD_ROUTE = "dead";

    /** 每个应用进程独占临时广播队列，不与业务持久队列混用。 */
    @Bean
    public Queue noticeSignalQueue() {
        return QueueBuilder.nonDurable(SIGNAL + "." + UUID.randomUUID())
                .exclusive().autoDelete().build();
    }

    /** 原业务和三档延迟队列使用 quorum 与可靠死信转发，原通知由数据库幂等。 */
    @Bean
    public Declarables noticeDurableTopology(
            @Value("${notification.delivery.retry-short-ms:5000}") int shortDelay,
            @Value("${notification.delivery.retry-mid-ms:30000}") int midDelay,
            @Value("${notification.delivery.retry-long-ms:120000}") int longDelay) {
        if (shortDelay < 1 || midDelay < shortDelay || longDelay < midDelay) {
            throw new IllegalArgumentException("通知消费重试 TTL 必须为有序正整数");
        }
        TopicExchange events = new TopicExchange(EVENTS);
        DirectExchange retries = new DirectExchange(RETRY_EXCHANGE);
        DirectExchange deadLetters = new DirectExchange(DEAD);
        // 应用已限定三档重试。终态写入暂失败时不能由 quorum 默认的投递次数先行丢给死信。
        Queue persist = reliableQueue(PERSIST, DEAD, DEAD_ROUTE).withArgument("x-delivery-limit", -1).build();
        Queue dead = QueueBuilder.durable(DEAD).quorum().build();
        List<org.springframework.amqp.core.Declarable> declared = new ArrayList<>(List.of(
                events, retries, deadLetters, persist, dead,
                BindingBuilder.bind(persist).to(events).with("notice.#"),
                BindingBuilder.bind(dead).to(deadLetters).with(DEAD_ROUTE)));
        int[] delays = {shortDelay, midDelay, longDelay};
        for (int i = 0; i < delays.length; i++) {
            String route = retryRoute(i + 1);
            Queue retry = reliableQueue("repair.notice.retry." + route + ".v1", EVENTS, RETRY_RETURN)
                    .ttl(delays[i]).build();
            declared.add(retry);
            declared.add(BindingBuilder.bind(retry).to(retries).with(route));
        }
        return new Declarables(declared);
    }

    /** 临时广播只发送已提交变更的版本号；离线客户端通过 HTTP 补偿。 */
    @Bean
    public Declarables noticeSignalTopology(Queue noticeSignalQueue) {
        FanoutExchange fanout = new FanoutExchange(SIGNAL, true, false);
        Binding binding = BindingBuilder.bind(noticeSignalQueue).to(fanout);
        return new Declarables(fanout, binding);
    }

    /** 只允许有限且固定的延迟档位。 */
    public static String retryRoute(int attempt) {
        return switch (attempt) {
            case 1 -> "short";
            case 2 -> "mid";
            case 3 -> "long";
            default -> throw new IllegalArgumentException("通知重试档位无效");
        };
    }

    private static QueueBuilder reliableQueue(String name, String deadExchange, String deadRoute) {
        return QueueBuilder.durable(name).quorum().withArgument("x-dead-letter-strategy", "at-least-once")
                .overflow(QueueBuilder.Overflow.rejectPublish).deadLetterExchange(deadExchange).deadLetterRoutingKey(deadRoute);
    }
}
