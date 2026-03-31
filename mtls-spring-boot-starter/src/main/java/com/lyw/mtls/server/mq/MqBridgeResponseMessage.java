package com.lyw.mtls.server.mq;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RabbitMQ → Netty 出站响应消息体。
 *
 * <p>业务应用处理完成后，将响应发送到入站消息中 {@code replyTo} 指定的队列，
 * Netty 侧通过 {@code channelId} 找到对应 Channel 回写客户端。
 * {@code requestId} 原样回传，用于日志追踪和关联。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MqBridgeResponseMessage {

    /** 原始入站消息中的 requestId，原样回传 */
    private String requestId;

    /** 原始入站消息中的 Channel ID */
    private String channelId;

    /** 响应 payload 的 Base64 编码 */
    private String payload;
}
