package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.guard.ConnectionGuard;
import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketContext;
import com.lyw.mtls.server.protocol.PacketDispatcher;
import com.lyw.mtls.server.protocol.PacketListener;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_HEADER_SIZE_WITH_ACK;
import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_VERSION_WITH_ACK;
import static org.junit.jupiter.api.Assertions.*;

class BusinessHandlerTest {

    @Test
    void applicationPacketWithPacketIdTriggersAckAndDispatch() {
        AtomicReference<PacketContext> seen = new AtomicReference<>();
        NettyServerConfig config = new NettyServerConfig();
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(seen::set), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        byte[] payload = "hello".getBytes(StandardCharsets.UTF_8);
        Packet inbound = new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.APPLICATION_DATA,
                (short) 0,
                123L,
                payload);

        channel.writeInbound(inbound);

        Packet ack = channel.readOutbound();
        assertNotNull(ack);
        assertEquals(PacketType.ACK, ack.getType());
        assertEquals(123L, ack.getPacketId());
        assertEquals(0, ack.getPayload().length);

        PacketContext ctx = seen.get();
        assertNotNull(ctx);
        assertEquals(123L, ctx.packet().getPacketId());
        assertArrayEquals(payload, ctx.payload());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void ackPacketIsConsumedWithoutDispatch() {
        AtomicInteger dispatchCount = new AtomicInteger();
        PacketListener listener = ctx -> dispatchCount.incrementAndGet();
        NettyServerConfig config = new NettyServerConfig();
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(listener), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        Packet inbound = new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.ACK,
                (short) 0,
                456L,
                new byte[0]);

        assertFalse(channel.writeInbound(inbound));
        assertNull(channel.readOutbound());
        assertEquals(0, dispatchCount.get());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void replyUsesPacketIdWhenPeerSupportsAck() {
        PacketListener listener = ctx -> ctx.reply("pong".getBytes(StandardCharsets.UTF_8));
        NettyServerConfig config = new NettyServerConfig();
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(listener), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        Packet inbound = new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.APPLICATION_DATA,
                (short) 0,
                9L,
                "ping".getBytes(StandardCharsets.UTF_8));

        channel.writeInbound(inbound);

        Packet ack = channel.readOutbound();
        assertNotNull(ack);
        assertEquals(PacketType.ACK, ack.getType());
        assertEquals(9L, ack.getPacketId());

        Packet reply = channel.readOutbound();
        assertNotNull(reply);
        assertEquals(PacketType.APPLICATION_DATA, reply.getType());
        assertEquals(PACKET_VERSION_WITH_ACK, reply.getVersion());
        assertNotEquals(0L, reply.getPacketId());
        assertArrayEquals("pong".getBytes(StandardCharsets.UTF_8), reply.getPayload());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void businessAckPacketIsConsumedWithoutDispatch() {
        AtomicInteger dispatchCount = new AtomicInteger();
        NettyServerConfig config = new NettyServerConfig();
        PacketDispatcher dispatcher = new PacketDispatcher(
                List.of(ctx -> dispatchCount.incrementAndGet()),
                config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        Packet inbound = new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.BUSINESS_ACK,
                (short) 0,
                777L,
                new byte[0]);

        assertFalse(channel.writeInbound(inbound));
        assertNull(channel.readOutbound());
        assertEquals(0, dispatchCount.get());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void duplicateApplicationPacketIsDroppedAndResendsAck() {
        AtomicInteger dispatchCount = new AtomicInteger();
        NettyServerConfig config = new NettyServerConfig();
        config.setEnableApplicationBusinessAck(true);
        PacketDispatcher dispatcher = new PacketDispatcher(
                List.of(ctx -> dispatchCount.incrementAndGet()),
                config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        Packet inbound = new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.APPLICATION_DATA,
                (short) 0,
                500L,
                "dup".getBytes(StandardCharsets.UTF_8));

        assertFalse(channel.writeInbound(inbound));
        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.APPLICATION_DATA,
                (short) 0,
                500L,
                "dup".getBytes(StandardCharsets.UTF_8))));

        Packet ack1 = channel.readOutbound();
        Packet businessAck1 = channel.readOutbound();
        Packet ack2 = channel.readOutbound();
        Packet businessAck2 = channel.readOutbound();

        assertNotNull(ack1);
        assertEquals(PacketType.ACK, ack1.getType());
        assertEquals(500L, ack1.getPacketId());
        assertNotNull(businessAck1);
        assertEquals(PacketType.BUSINESS_ACK, businessAck1.getType());
        assertEquals(500L, businessAck1.getPacketId());
        assertNotNull(ack2);
        assertEquals(PacketType.ACK, ack2.getType());
        assertEquals(500L, ack2.getPacketId());
        assertNotNull(businessAck2);
        assertEquals(PacketType.BUSINESS_ACK, businessAck2.getType());
        assertEquals(500L, businessAck2.getPacketId());
        assertEquals(1, dispatchCount.get());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void outboundApplicationPacketIsResentAfterAckTimeoutUntilProtocolAckArrives() {
        NettyServerConfig config = new NettyServerConfig();
        config.setApplicationAckTimeoutMillis(25);
        config.setApplicationAckMaxRetries(2);
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.BUSINESS_ACK,
                (short) 0,
                999L,
                new byte[0])));
        assertNull(channel.readOutbound());

        assertTrue(channel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, "server-push".getBytes(StandardCharsets.UTF_8))));
        Packet first = channel.readOutbound();
        assertNotNull(first);
        assertNotEquals(0L, first.getPacketId());
        assertEquals(PACKET_VERSION_WITH_ACK, first.getVersion());

        channel.advanceTimeBy(60, TimeUnit.MILLISECONDS);
        channel.runScheduledPendingTasks();
        Packet resend = channel.readOutbound();
        assertNotNull(resend);
        assertEquals(first.getPacketId(), resend.getPacketId());
        assertArrayEquals(first.getPayload(), resend.getPayload());

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.ACK,
                (short) 0,
                first.getPacketId(),
                new byte[0])));

        channel.advanceTimeBy(60, TimeUnit.MILLISECONDS);
        channel.runScheduledPendingTasks();
        assertNull(channel.readOutbound());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void businessAckDoesNotClearOutboundInflightUntilProtocolAckArrives() {
        NettyServerConfig config = new NettyServerConfig();
        config.setEnableApplicationBusinessAck(true);
        config.setApplicationAckTimeoutMillis(25);
        config.setApplicationAckMaxRetries(2);
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.BUSINESS_ACK,
                (short) 0,
                999L,
                new byte[0])));

        assertTrue(channel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, "server-push".getBytes(StandardCharsets.UTF_8))));
        Packet first = channel.readOutbound();
        assertNotNull(first);

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.BUSINESS_ACK,
                (short) 0,
                first.getPacketId(),
                new byte[0])));

        channel.advanceTimeBy(60, TimeUnit.MILLISECONDS);
        channel.runScheduledPendingTasks();
        Packet resend = channel.readOutbound();
        assertNotNull(resend);
        assertEquals(first.getPacketId(), resend.getPacketId());

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.ACK,
                (short) 0,
                first.getPacketId(),
                new byte[0])));

        channel.advanceTimeBy(60, TimeUnit.MILLISECONDS);
        channel.runScheduledPendingTasks();
        assertNull(channel.readOutbound());

        dispatcher.shutdown();
        channel.finish();
    }

    @Test
    void outboundApplicationAckCanBeDisabled() {
        NettyServerConfig config = new NettyServerConfig();
        config.setEnableApplicationAck(false);
        PacketDispatcher dispatcher = new PacketDispatcher(List.of(), config);
        BusinessHandler handler = new BusinessHandler(dispatcher, new ConnectionGuard(config), config);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config), handler);

        assertFalse(channel.writeInbound(new Packet(
                PACKET_VERSION_WITH_ACK,
                (short) PACKET_HEADER_SIZE_WITH_ACK,
                PacketType.BUSINESS_ACK,
                (short) 0,
                999L,
                new byte[0])));

        assertTrue(channel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, "server-push".getBytes(StandardCharsets.UTF_8))));
        Packet outbound = channel.readOutbound();
        assertNotNull(outbound);
        assertEquals(0L, outbound.getPacketId());

        channel.advanceTimeBy(50, TimeUnit.MILLISECONDS);
        channel.runScheduledPendingTasks();
        assertNull(channel.readOutbound());

        dispatcher.shutdown();
        channel.finish();
    }
}
