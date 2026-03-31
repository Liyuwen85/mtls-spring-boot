package com.example.demo.listener;

import com.lyw.mtls.server.protocol.PacketContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "demo.testing", name = "enabled", havingValue = "true")
public class TestControlPacketHandler {

    private static final String COMMAND_PREFIX = "__mtls_test__:";
    private static final String ECHO_AND_CLOSE_PREFIX = "echo-and-close:";
    private static final String BURST_PREFIX = "burst:";

    public boolean tryHandle(PacketContext ctx) {
        String payload = new String(ctx.payload(), StandardCharsets.UTF_8);
        if (!payload.startsWith(COMMAND_PREFIX)) {
            return false;
        }

        String command = payload.substring(COMMAND_PREFIX.length());
        if (command.startsWith(ECHO_AND_CLOSE_PREFIX)) {
            String response = command.substring(ECHO_AND_CLOSE_PREFIX.length());
            log.info("Test control echo-and-close for {}", ctx.remoteAddress());
            ctx.replyAndClose(response.getBytes(StandardCharsets.UTF_8));
            return true;
        }

        if (command.startsWith(BURST_PREFIX)) {
            List<String> messages = parseBurstMessages(command.substring(BURST_PREFIX.length()));
            log.info("Test control burst={} for {}", messages.size(), ctx.remoteAddress());
            for (String message : messages) {
                ctx.reply(message.getBytes(StandardCharsets.UTF_8));
            }
            return true;
        }

        log.warn("Unknown test control command from {}: {}", ctx.remoteAddress(), command);
        return true;
    }

    private List<String> parseBurstMessages(String encodedMessages) {
        List<String> messages = new ArrayList<>();
        if (encodedMessages.isEmpty()) {
            return messages;
        }

        for (String segment : encodedMessages.split("\\|", -1)) {
            messages.add(segment.replace("\\p", "|").replace("\\b", "\\"));
        }
        return messages;
    }
}
