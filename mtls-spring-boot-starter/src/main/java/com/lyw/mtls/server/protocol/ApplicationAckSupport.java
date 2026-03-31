package com.lyw.mtls.server.protocol;

import io.netty.channel.Channel;
import io.netty.util.AttributeKey;

import java.util.concurrent.atomic.AtomicLong;

import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_VERSION_WITH_ACK;

/**
 * Shared helpers for application-data ACK capability negotiation and packet id allocation.
 */
public final class ApplicationAckSupport {

    private static final AttributeKey<Boolean> OUTBOUND_APPLICATION_ACK_ENABLED =
            AttributeKey.valueOf("mtls.outboundApplicationAckEnabled");
    private static final AttributeKey<Boolean> PEER_SUPPORTS_APPLICATION_ACK =
            AttributeKey.valueOf("mtls.peerSupportsApplicationAck");
    private static final AtomicLong NEXT_APPLICATION_PACKET_ID = new AtomicLong(1L);

    private ApplicationAckSupport() {}

    public static void configureOutboundApplicationAck(
            Channel channel,
            boolean enabled,
            boolean assumePeerSupportsApplicationAck) {
        channel.attr(OUTBOUND_APPLICATION_ACK_ENABLED).set(enabled);
        channel.attr(PEER_SUPPORTS_APPLICATION_ACK).set(assumePeerSupportsApplicationAck);
    }

    public static boolean isOutboundApplicationAckEnabled(Channel channel) {
        return Boolean.TRUE.equals(channel.attr(OUTBOUND_APPLICATION_ACK_ENABLED).get());
    }

    public static boolean peerSupportsApplicationAck(Channel channel) {
        return Boolean.TRUE.equals(channel.attr(PEER_SUPPORTS_APPLICATION_ACK).get());
    }

    public static boolean canWriteAckTrackedApplicationData(Channel channel) {
        return isOutboundApplicationAckEnabled(channel) && peerSupportsApplicationAck(channel);
    }

    public static void markPeerSupportsApplicationAck(Channel channel, byte version) {
        if ((version & 0xff) >= (PACKET_VERSION_WITH_ACK & 0xff)) {
            channel.attr(PEER_SUPPORTS_APPLICATION_ACK).set(true);
        }
    }

    public static long nextApplicationPacketId() {
        long packetId = NEXT_APPLICATION_PACKET_ID.getAndIncrement();
        return packetId == 0L ? NEXT_APPLICATION_PACKET_ID.getAndIncrement() : packetId;
    }
}
