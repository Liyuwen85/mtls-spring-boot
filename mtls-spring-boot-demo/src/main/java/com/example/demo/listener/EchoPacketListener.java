package com.example.demo.listener;

import com.lyw.mtls.server.protocol.PacketContext;
import com.lyw.mtls.server.protocol.PacketListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Sync listener example: echoes the received payload back to the client.
 * Runs on the Netty IO thread and delegates test-only control packets when enabled.
 */
@Slf4j
@Component
public class EchoPacketListener implements PacketListener {

    private final Optional<FileTransferPacketHandler> fileTransferPacketHandler;
    private final Optional<TestControlPacketHandler> testControlPacketHandler;

    public EchoPacketListener(
            Optional<FileTransferPacketHandler> fileTransferPacketHandler,
            Optional<TestControlPacketHandler> testControlPacketHandler) {
        this.fileTransferPacketHandler = fileTransferPacketHandler;
        this.testControlPacketHandler = testControlPacketHandler;
    }

    @Override
    public void onPacket(PacketContext ctx) {
        if (fileTransferPacketHandler.isPresent() && fileTransferPacketHandler.get().tryHandle(ctx)) {
            return;
        }

        if (testControlPacketHandler.isPresent() && testControlPacketHandler.get().tryHandle(ctx)) {
            return;
        }

        log.debug("Echo {} bytes to {}", ctx.payload().length, ctx.remoteAddress());
        ctx.reply(ctx.payload());
    }
}
