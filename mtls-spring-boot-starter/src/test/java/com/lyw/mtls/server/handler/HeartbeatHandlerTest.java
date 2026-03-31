package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.timeout.IdleStateEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeartbeatHandlerTest {

    @Test
    void heartbeatPacketIsEchoed() {
        EmbeddedChannel channel = new EmbeddedChannel(new HeartbeatHandler());

        byte[] payload = new byte[]{1, 2, 3};
        channel.writeInbound(new Packet(PacketType.HEARTBEAT, payload));

        // Heartbeat should be echoed back, not forwarded
        Packet response = channel.readOutbound();
        assertNotNull(response);
        assertEquals(PacketType.HEARTBEAT, response.getType());
        assertArrayEquals(payload, response.getPayload());

        // Nothing should be forwarded to next handler
        assertNull(channel.readInbound());

        channel.finish();
    }

    @Test
    void applicationDataIsForwarded() {
        EmbeddedChannel channel = new EmbeddedChannel(new HeartbeatHandler());

        byte[] payload = "data".getBytes();
        channel.writeInbound(new Packet(PacketType.APPLICATION_DATA, payload));

        // Should not produce outbound response
        assertNull(channel.readOutbound());

        // Should be forwarded to next handler (readable as inbound)
        Packet forwarded = channel.readInbound();
        assertNotNull(forwarded);
        assertEquals(PacketType.APPLICATION_DATA, forwarded.getType());
        assertArrayEquals(payload, forwarded.getPayload());

        channel.finish();
    }

    @Test
    void readerIdleClosesChannel() {
        EmbeddedChannel channel = new EmbeddedChannel(new HeartbeatHandler());

        assertTrue(channel.isActive());
        channel.pipeline().fireUserEventTriggered(IdleStateEvent.READER_IDLE_STATE_EVENT);
        assertFalse(channel.isActive());

        channel.finish();
    }
}
