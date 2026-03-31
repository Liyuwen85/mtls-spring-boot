package com.example.demo.push;

import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.handler.OutboundApplicationAckHandler;
import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.util.concurrent.GlobalEventExecutor;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

class PushServiceTest {

    @Test
    void listClientsExposesAckFlags() {
        ChannelGroup channels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
        NettyServerConfig config = new NettyServerConfig();
        config.setAssumePeerSupportsApplicationAck(true);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config));
        channels.add(channel);

        PushService service = new PushService(channels, 1024);
        List<PushClientView> clients = service.listClients();

        assertEquals(1, clients.size());
        PushClientView client = clients.getFirst();
        assertTrue(client.active());
        assertTrue(client.outboundApplicationAckEnabled());
        assertTrue(client.peerSupportsApplicationAck());
        assertTrue(client.ackTrackingEnabled());

        channel.finishAndReleaseAll();
    }

    @Test
    void pushTextAssignsPacketIdWhenAckTrackingIsEnabled() {
        ChannelGroup channels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
        NettyServerConfig config = new NettyServerConfig();
        config.setAssumePeerSupportsApplicationAck(true);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config));
        channels.add(channel);

        PushService service = new PushService(channels, 1024);
        PushTextResponse response = service.pushText(new PushTextRequest("hello", null));

        assertTrue(response.broadcast());
        assertEquals(1, response.acceptedChannels());
        assertEquals(1, response.results().size());
        PushDispatchResult result = response.results().getFirst();
        assertTrue(result.ackTrackingEnabled());
        assertTrue(result.accepted());
        assertNotEquals(0L, result.packetId());

        Packet outbound = channel.readOutbound();
        assertNotNull(outbound);
        assertEquals(PacketType.APPLICATION_DATA, outbound.getType());
        assertEquals(result.packetId(), outbound.getPacketId());
        assertArrayEquals("hello".getBytes(StandardCharsets.UTF_8), outbound.getPayload());

        channel.finishAndReleaseAll();
    }

    @Test
    void pushTextCanOperateWithoutAckTracking() {
        ChannelGroup channels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
        NettyServerConfig config = new NettyServerConfig();
        config.setEnableApplicationAck(false);
        EmbeddedChannel channel = new EmbeddedChannel(new OutboundApplicationAckHandler(config));
        channels.add(channel);

        PushService service = new PushService(channels, 1024);
        PushTextResponse response = service.pushText(new PushTextRequest("legacy", null));

        PushDispatchResult result = response.results().getFirst();
        assertFalse(result.outboundApplicationAckEnabled());
        assertFalse(result.ackTrackingEnabled());
        assertEquals(0L, result.packetId());

        Packet outbound = channel.readOutbound();
        assertNotNull(outbound);
        assertEquals(0L, outbound.getPacketId());

        channel.finishAndReleaseAll();
    }

    @Test
    void pushTextFailsWhenTargetChannelDoesNotExist() {
        PushService service = new PushService(new DefaultChannelGroup(GlobalEventExecutor.INSTANCE), 1024);
        assertThrows(NoSuchElementException.class,
                () -> service.pushText(new PushTextRequest("hello", "missing-channel")));
    }
}
