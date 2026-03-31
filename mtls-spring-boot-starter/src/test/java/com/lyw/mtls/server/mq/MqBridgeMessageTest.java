package com.lyw.mtls.server.mq;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class MqBridgeMessageTest {

    @Test
    void inboundMessageSerializationRoundtrip() {
        byte[] original = "hello world".getBytes(StandardCharsets.UTF_8);
        String encoded = Base64.getEncoder().encodeToString(original);

        MqBridgeMessage msg = new MqBridgeMessage("req-001", "ch-001", "10.0.0.1:12345",
                encoded, "packet.outbound.node-1");

        assertEquals("req-001", msg.getRequestId());
        assertEquals("ch-001", msg.getChannelId());
        assertEquals("10.0.0.1:12345", msg.getRemoteAddress());
        assertArrayEquals(original, Base64.getDecoder().decode(msg.getPayload()));
        assertEquals("packet.outbound.node-1", msg.getReplyTo());
    }

    @Test
    void responseMessageSerializationRoundtrip() {
        byte[] original = "response data".getBytes(StandardCharsets.UTF_8);
        String encoded = Base64.getEncoder().encodeToString(original);

        MqBridgeResponseMessage resp = new MqBridgeResponseMessage("req-001", "ch-001", encoded);

        assertEquals("req-001", resp.getRequestId());
        assertEquals("ch-001", resp.getChannelId());
        assertArrayEquals(original, Base64.getDecoder().decode(resp.getPayload()));
    }

    @Test
    void largePayloadBase64Encoding() {
        // 12KB payload
        byte[] large = new byte[12 * 1024];
        for (int i = 0; i < large.length; i++) {
            large[i] = (byte) (i % 256);
        }

        String encoded = Base64.getEncoder().encodeToString(large);
        MqBridgeMessage msg = new MqBridgeMessage("req-002", "ch-002", "10.0.0.2:8080",
                encoded, "packet.outbound.node-2");

        byte[] decoded = Base64.getDecoder().decode(msg.getPayload());
        assertArrayEquals(large, decoded);
    }

    @Test
    void noArgsConstructorWorks() {
        MqBridgeMessage msg = new MqBridgeMessage();
        assertNull(msg.getRequestId());
        assertNull(msg.getChannelId());

        msg.setRequestId("req-x");
        msg.setChannelId("test");
        msg.setPayload("dGVzdA==");
        assertEquals("req-x", msg.getRequestId());
        assertEquals("test", msg.getChannelId());
    }
}
