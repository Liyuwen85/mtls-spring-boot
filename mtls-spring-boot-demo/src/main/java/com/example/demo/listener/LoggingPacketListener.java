package com.example.demo.listener;

import com.lyw.mtls.server.protocol.PacketContext;
import com.lyw.mtls.server.protocol.PacketListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Async listener example: logs the received data on a business thread.
 * Suitable for time-consuming operations (DB writes, external API calls, etc.)
 */
@Slf4j
@Component
public class LoggingPacketListener implements PacketListener {

    @Override
    public void onPacket(PacketContext ctx) {
        byte[] payload = ctx.payload();
        String preview = payload.length <= 128
                ? new String(payload, StandardCharsets.UTF_8)
                : new String(payload, 0, 128, StandardCharsets.UTF_8) + "...(" + payload.length + " bytes)";
        log.info("Received from {}: {}", ctx.remoteAddress(), preview);
    }

    @Override
    public boolean async() {
        return true;
    }
}
