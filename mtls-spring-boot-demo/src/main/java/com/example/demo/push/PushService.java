package com.example.demo.push;

import com.lyw.mtls.server.protocol.ApplicationAckSupport;
import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Demo-only helper that exposes simple server-side push operations over HTTP.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "demo.push", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PushService {

    private final ChannelGroup clientChannels;
    private final int maxPayloadBytes;

    public PushService(
            ChannelGroup clientChannels,
            @Value("${demo.push.max-bytes:65536}") int maxPayloadBytes) {
        this.clientChannels = clientChannels;
        this.maxPayloadBytes = maxPayloadBytes;
    }

    public List<PushClientView> listClients() {
        List<PushClientView> clients = new ArrayList<>();
        for (Channel channel : clientChannels) {
            clients.add(toClientView(channel));
        }
        clients.sort(Comparator.comparing(PushClientView::channelId));
        return clients;
    }

    public PushTextResponse pushText(PushTextRequest request) {
        String message = request == null ? null : request.message();
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }

        byte[] payload = message.getBytes(StandardCharsets.UTF_8);
        if (payload.length > maxPayloadBytes) {
            throw new IllegalArgumentException(
                    "message exceeds demo.push.max-bytes limit: " + payload.length + " > " + maxPayloadBytes);
        }

        boolean broadcast = request.channelId() == null || request.channelId().isBlank();
        List<Channel> targets = resolveTargets(request.channelId(), broadcast);
        List<PushDispatchResult> results = new ArrayList<>();
        int acceptedChannels = 0;

        for (Channel channel : targets) {
            boolean active = channel.isActive();
            boolean outboundAckEnabled = ApplicationAckSupport.isOutboundApplicationAckEnabled(channel);
            boolean peerSupportsAck = ApplicationAckSupport.peerSupportsApplicationAck(channel);
            boolean ackTrackingEnabled = ApplicationAckSupport.canWriteAckTrackedApplicationData(channel);

            if (!active) {
                results.add(new PushDispatchResult(
                        channel.id().asLongText(),
                        String.valueOf(channel.remoteAddress()),
                        false,
                        false,
                        0L,
                        outboundAckEnabled,
                        peerSupportsAck,
                        ackTrackingEnabled));
                continue;
            }

            long packetId = ackTrackingEnabled ? ApplicationAckSupport.nextApplicationPacketId() : 0L;
            Packet packet = new Packet(PacketType.APPLICATION_DATA, payload, packetId);
            channel.writeAndFlush(packet).addListener(future -> {
                if (!future.isSuccess()) {
                    log.warn("Push write failed: channelId={}, remote={}, packetId={}",
                            channel.id().asLongText(), channel.remoteAddress(), packet.getPacketId(), future.cause());
                }
            });

            acceptedChannels += 1;
            results.add(new PushDispatchResult(
                    channel.id().asLongText(),
                    String.valueOf(channel.remoteAddress()),
                    true,
                    true,
                    packetId,
                    outboundAckEnabled,
                    peerSupportsAck,
                    ackTrackingEnabled));
        }

        return new PushTextResponse(
                broadcast,
                broadcast ? null : request.channelId(),
                payload.length,
                targets.size(),
                acceptedChannels,
                results);
    }

    private List<Channel> resolveTargets(String channelId, boolean broadcast) {
        List<Channel> targets = new ArrayList<>();
        if (broadcast) {
            for (Channel channel : clientChannels) {
                if (channel.isActive()) {
                    targets.add(channel);
                }
            }
            return targets;
        }

        for (Channel channel : clientChannels) {
            if (channel.id().asLongText().equals(channelId)) {
                targets.add(channel);
                return targets;
            }
        }

        throw new NoSuchElementException("channel not found: " + channelId);
    }

    private PushClientView toClientView(Channel channel) {
        return new PushClientView(
                channel.id().asLongText(),
                String.valueOf(channel.remoteAddress()),
                channel.isActive(),
                ApplicationAckSupport.isOutboundApplicationAckEnabled(channel),
                ApplicationAckSupport.peerSupportsApplicationAck(channel),
                ApplicationAckSupport.canWriteAckTrackedApplicationData(channel));
    }
}
