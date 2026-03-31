package com.lyw.mtls.server.mq;

import com.lyw.mtls.server.NettyServerConfig;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

/**
 * RabbitMQ 桥接配置，仅在 {@code netty.server.mq.enabled=true} 时激活。
 *
 * <p>每个 Netty 节点拥有独立的 outbound 队列（{@code packet.outbound.{nodeId}}），
 * 确保业务应用的响应路由回持有客户端 Channel 的正确节点。
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "netty.server.mq.enabled", havingValue = "true")
public class MqBridgeConfig {

    private final NettyServerConfig config;

    /** 当前节点的 outbound 队列全名 */
    @Getter
    private String outboundQueueName;

    public MqBridgeConfig(NettyServerConfig config) {
        this.config = config;
    }

    @PostConstruct
    public void init() {
        NettyServerConfig.Mq mq = config.getMq();
        String nodeId = mq.getNodeId();
        if (nodeId == null || nodeId.isBlank()) {
            nodeId = UUID.randomUUID().toString().substring(0, 8);
            mq.setNodeId(nodeId);
        }
        this.outboundQueueName = mq.getOutboundQueuePrefix() + "." + nodeId;
        log.info("MQ bridge node ID: {}, outbound queue: {}", nodeId, outboundQueueName);
    }

    @Bean
    public DirectExchange packetExchange() {
        return new DirectExchange(config.getMq().getExchange(), true, false);
    }

    @Bean
    public Queue inboundQueue() {
        return new Queue(config.getMq().getInboundQueue(), true);
    }

    @Bean
    public Queue outboundQueue() {
        // 每个节点独立的 outbound 队列，节点下线后自动删除，消息带 TTL 防止堆积
        return QueueBuilder.durable(outboundQueueName)
                .autoDelete()
                .ttl(config.getMq().getResponseTtlSeconds() * 1000)
                .build();
    }

    @Bean
    public Binding inboundBinding(Queue inboundQueue, DirectExchange packetExchange) {
        return BindingBuilder.bind(inboundQueue).to(packetExchange).with("inbound");
    }

    @Bean
    public Binding outboundBinding(Queue outboundQueue, DirectExchange packetExchange) {
        // 以 nodeId 作为 routing key，业务应用发送响应时指定此 key
        return BindingBuilder.bind(outboundQueue).to(packetExchange).with(outboundQueueName);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
