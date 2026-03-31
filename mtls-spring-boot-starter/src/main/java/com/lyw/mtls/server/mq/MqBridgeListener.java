package com.lyw.mtls.server.mq;

import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.protocol.PacketContext;
import com.lyw.mtls.server.protocol.PacketListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.UUID;

/**
 * MQ 桥接监听器，将客户端消息转发到 RabbitMQ inbound queue。
 *
 * <p>每条消息生成唯一 {@code requestId}，业务应用响应时原样回传，
 * 用于日志追踪和业务幂等去重。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "netty.server.mq.enabled", havingValue = "true")
public class MqBridgeListener implements PacketListener {

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final MqBridgeConfig mqBridgeConfig;

    public MqBridgeListener(RabbitTemplate rabbitTemplate, NettyServerConfig config,
                            MqBridgeConfig mqBridgeConfig) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = config.getMq().getExchange();
        this.mqBridgeConfig = mqBridgeConfig;
        log.info("MQ bridge listener activated, exchange={}", exchange);
    }

    @Override
    public void onPacket(PacketContext ctx) {
        String requestId = UUID.randomUUID().toString();
        MqBridgeMessage message = new MqBridgeMessage(
                requestId,
                ctx.channel().id().asLongText(),
                String.valueOf(ctx.remoteAddress()),
                Base64.getEncoder().encodeToString(ctx.payload()),
                mqBridgeConfig.getOutboundQueueName());

        try {
            rabbitTemplate.convertAndSend(exchange, "inbound", message);
            log.debug("Published message to MQ, requestId={}, channel={}, replyTo={}",
                    requestId, message.getChannelId(), message.getReplyTo());
        } catch (Exception e) {
            log.error("Failed to publish message to MQ, requestId={}, channel={}: {}",
                    requestId, message.getChannelId(), e.getMessage(), e);
        }
    }

    @Override
    public boolean async() {
        return true;
    }
}
