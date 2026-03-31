package com.example.demo.push;

public record PushClientView(
        String channelId,
        String remoteAddress,
        boolean active,
        boolean outboundApplicationAckEnabled,
        boolean peerSupportsApplicationAck,
        boolean ackTrackingEnabled) {
}
