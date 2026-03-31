package com.lyw.mtls.server.mq;

import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Base64;

/**
 * MQ 桥接响应消费者，监听当前节点独立的 outbound queue。
 *
 * <p>每个 Netty 节点有自己的 outbound 队列（{@code packet.outbound.{nodeId}}），
 * 业务应用根据入站消息中的 {@code replyTo} 字段将响应发送到正确的队列，
 * 确保响应路由回持有客户端 Channel 的 Netty 节点。
 *
 * <p>仅在 {@code netty.server.mq.enabled=true} 时激活。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "netty.server.mq.enabled", havingValue = "true")
public class MqBridgeResponseConsumer {

    private final ChannelGroup clientChannels;

    public MqBridgeResponseConsumer(ChannelGroup clientChannels) {
        this.clientChannels = clientChannels;
        log.info("MQ bridge response consumer activated");
    }

    @RabbitListener(queues = "#{mqBridgeConfig.outboundQueueName}")
    public void onResponse(MqBridgeResponseMessage response) {
        String channelId = response.getChannelId();
        String requestId = response.getRequestId();
        Channel target = findChannel(channelId);

        if (target == null || !target.isActive()) {
            log.warn("Channel {} not found or inactive, dropping response requestId={}", channelId, requestId);
            return;
        }

        try {
            byte[] payload = Base64.getDecoder().decode(response.getPayload());
            target.writeAndFlush(new Packet(PacketType.APPLICATION_DATA, payload));
            log.debug("Wrote MQ response to channel {}, requestId={}", channelId, requestId);
        } catch (Exception e) {
            log.error("Failed to write MQ response to channel {}, requestId={}: {}",
                    channelId, requestId, e.getMessage(), e);
        }
    }

    private Channel findChannel(String channelId) {
        for (Channel ch : clientChannels) {
            if (ch.id().asLongText().equals(channelId)) {
                return ch;
            }
        }
        return null;
    }
}
