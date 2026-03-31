package com.example.demo.push;

public record PushDispatchResult(
        String channelId,
        String remoteAddress,
        boolean active,
        boolean accepted,
        long packetId,
        boolean outboundApplicationAckEnabled,
        boolean peerSupportsApplicationAck,
        boolean ackTrackingEnabled) {
}
