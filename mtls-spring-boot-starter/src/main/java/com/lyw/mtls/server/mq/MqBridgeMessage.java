package com.lyw.mtls.server.mq;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Netty → RabbitMQ 入站消息体。
 *
 * <p>业务应用从 inbound queue 消费此消息，处理后将 {@link MqBridgeResponseMessage}
 * 发送到 {@code replyTo} 指定的队列，并原样回传 {@code requestId} 用于关联和幂等。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MqBridgeMessage {

    /** 请求唯一 ID，用于关联请求-响应、日志追踪和业务幂等去重 */
    private String requestId;

    /** Netty Channel ID，业务响应时原样回传用于路由 */
    private String channelId;

    /** 客户端远端地址，供业务日志使用 */
    private String remoteAddress;

    /** 原始 payload 的 Base64 编码 */
    private String payload;

    /** 响应队列名，业务应用必须将响应发送到此队列 */
    private String replyTo;
}
