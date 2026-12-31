package edu.campus.repair.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 复用 RabbitMQ 连接，知识投影使用独立的可靠队列。 */
@Configuration
@ConditionalOnProperty(name = "notification.delivery.mode", havingValue = "AMQP")
public class KnowledgeAmqpConfiguration {
    /** 独立交换机。 */
    public static final String EXCHANGE = "repair.kb.events.v1";
    /** 独立持久消费队列。 */
    public static final String QUEUE = "repair.kb.index.v1";
    /** 固定投影事件路由。 */
    public static final String ROUTE = "kb.index";

    /** 声明和通知事件互不绑定的队列。 */
    @Bean
    public Declarables knowledgeIndexTopology() {
        DirectExchange exchange = new DirectExchange(EXCHANGE);
        Queue queue = QueueBuilder.durable(QUEUE).quorum().build();
        return new Declarables(exchange, queue, BindingBuilder.bind(queue).to(exchange).with(ROUTE));
    }
}
