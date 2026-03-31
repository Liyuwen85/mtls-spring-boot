package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.protocol.ApplicationAckSupport;
import com.lyw.mtls.server.protocol.BusinessReceiptPayload;
import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.AttributeKey;
import io.netty.util.concurrent.ScheduledFuture;
import lombok.extern.slf4j.Slf4j;

import java.net.SocketAddress;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_HEADER_SIZE_WITH_ACK;
import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_VERSION_WITH_ACK;

/**
 * Tracks outbound application-data packets that require protocol ACK and resends them on timeout.
 */
@Slf4j
public class OutboundApplicationAckHandler extends ChannelDuplexHandler {

    private static final AttributeKey<State> STATE_KEY =
            AttributeKey.valueOf("mtls.outboundApplicationAckState");

    private final boolean enableApplicationAck;
    private final boolean assumePeerSupportsApplicationAck;
    private final int applicationAckTimeoutMillis;
    private final int applicationAckMaxRetries;
    private final int applicationAckWindowSize;

    public OutboundApplicationAckHandler(NettyServerConfig config) {
        this.enableApplicationAck = config.isEnableApplicationAck();
        this.assumePeerSupportsApplicationAck = config.isAssumePeerSupportsApplicationAck();
        this.applicationAckTimeoutMillis = config.getApplicationAckTimeoutMillis();
        this.applicationAckMaxRetries = config.getApplicationAckMaxRetries();
        this.applicationAckWindowSize = config.getApplicationAckWindowSize();
    }

    @Override
    public void handlerAdded(ChannelHandlerContext ctx) {
        ApplicationAckSupport.configureOutboundApplicationAck(
                ctx.channel(),
                enableApplicationAck,
                assumePeerSupportsApplicationAck);
        if (enableApplicationAck) {
            State state = new State(ctx, applicationAckTimeoutMillis, applicationAckMaxRetries, applicationAckWindowSize);
            ctx.channel().attr(STATE_KEY).set(state);
            state.start();
        }
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        shutdown(ctx, "handler removed");
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        shutdown(ctx, "channel inactive");
        super.channelInactive(ctx);
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (msg instanceof Packet packet) {
            ApplicationAckSupport.markPeerSupportsApplicationAck(ctx.channel(), packet.getVersion());
            State state = ctx.channel().attr(STATE_KEY).get();
            if (state != null) {
                if (packet.getType() == PacketType.ACK) {
                    state.onApplicationAck(packet.getPacketId(), ctx.channel().remoteAddress());
                } else if (packet.getType() == PacketType.BUSINESS_ACK) {
                    state.onBusinessAck(packet, ctx.channel().remoteAddress());
                }
            }
        }
        super.channelRead(ctx, msg);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
        if (!(msg instanceof Packet packet) ||
                packet.getType() != PacketType.APPLICATION_DATA ||
                !enableApplicationAck ||
                !shouldTrackOutboundPacket(ctx, packet)) {
            super.write(ctx, msg, promise);
            return;
        }

        if (packet.getPacketId() == 0L) {
            packet.setPacketId(ApplicationAckSupport.nextApplicationPacketId());
        }
        if ((packet.getVersion() & 0xff) < (PACKET_VERSION_WITH_ACK & 0xff)) {
            packet.setVersion(PACKET_VERSION_WITH_ACK);
            packet.setHeaderSize((short) PACKET_HEADER_SIZE_WITH_ACK);
        }

        State state = ctx.channel().attr(STATE_KEY).get();
        if (state != null) {
            if (state.enqueueIfWindowFull(packet, promise, ctx.channel().remoteAddress())) {
                return;
            }
            state.writeNow(packet, promise);
            return;
        }
        super.write(ctx, packet, promise);
    }

    private boolean shouldTrackOutboundPacket(ChannelHandlerContext ctx, Packet packet) {
        if (packet.getPacketId() != 0L) {
            return true;
        }
        return ApplicationAckSupport.canWriteAckTrackedApplicationData(ctx.channel());
    }

    private void shutdown(ChannelHandlerContext ctx, String reason) {
        State state = ctx.channel().attr(STATE_KEY).getAndSet(null);
        if (state != null) {
            state.shutdown(reason);
        }
    }

    private static Packet copyPacket(Packet packet) {
        byte[] payload = packet.getPayload() == null ? new byte[0] : packet.getPayload();
        return new Packet(
                packet.getVersion(),
                packet.getHeaderSize(),
                packet.getType(),
                packet.getFlags(),
                packet.getPacketId(),
                Arrays.copyOf(payload, payload.length));
    }

    private static final class State {
        private final ChannelHandlerContext ctx;
        private final int applicationAckTimeoutMillis;
        private final int applicationAckMaxRetries;
        private final int applicationAckWindowSize;
        private final Map<Long, InflightPacket> inflightPackets = new LinkedHashMap<>();
        private final Deque<PendingWrite> pendingWrites = new ArrayDeque<>();

        private State(
                ChannelHandlerContext ctx,
                int applicationAckTimeoutMillis,
                int applicationAckMaxRetries,
                int applicationAckWindowSize) {
            this.ctx = ctx;
            this.applicationAckTimeoutMillis = applicationAckTimeoutMillis;
            this.applicationAckMaxRetries = applicationAckMaxRetries;
            this.applicationAckWindowSize = applicationAckWindowSize;
        }

        private void start() {
            // Intentionally empty. Timeout tracking is armed per inflight packet.
        }

        private void onRegistered(Packet packet) {
            inflightPackets.put(packet.getPacketId(), new InflightPacket(copyPacket(packet)));
        }

        private boolean enqueueIfWindowFull(Packet packet, ChannelPromise promise, SocketAddress remoteAddress) {
            if (!isWindowFull()) {
                return false;
            }
            pendingWrites.addLast(new PendingWrite(copyPacket(packet), promise));
            log.debug("Queued tracked application packetId={} because ACK window is full for {}",
                    packet.getPacketId(), remoteAddress);
            return true;
        }

        private void writeNow(Packet packet, ChannelPromise promise) {
            onRegistered(packet);
            ctx.write(packet, promise);
            promise.addListener((ChannelFutureListener) future -> {
                if (future.isSuccess()) {
                    onWriteSucceeded(packet.getPacketId());
                } else {
                    onWriteFailed(packet.getPacketId(), future.cause(), ctx.channel().remoteAddress());
                }
            });
        }

        private void onWriteSucceeded(long packetId) {
            InflightPacket packet = inflightPackets.get(packetId);
            if (packet != null) {
                packet.resendPending = false;
                scheduleTimeout(packetId, packet);
            }
        }

        private void onWriteFailed(long packetId, Throwable cause, SocketAddress remoteAddress) {
            InflightPacket removed = inflightPackets.remove(packetId);
            if (removed != null) {
                cancelTimeout(removed);
                log.warn("Failed to send tracked application packetId={} to {}, dropping inflight entry",
                        packetId, remoteAddress, cause);
                drainPendingWrites();
            }
        }

        private void onApplicationAck(long packetId, SocketAddress remoteAddress) {
            if (packetId == 0L) {
                return;
            }
            InflightPacket removed = inflightPackets.remove(packetId);
            if (removed != null) {
                cancelTimeout(removed);
                log.debug("Received application ACK packetId={} from {}", packetId, remoteAddress);
                drainPendingWrites();
            }
        }

        private void onBusinessAck(Packet packet, SocketAddress remoteAddress) {
            long packetId = packet.getPacketId();
            if (packetId == 0L) {
                return;
            }
            InflightPacket trackedPacket = inflightPackets.get(packetId);
            if (trackedPacket != null) {
                trackedPacket.businessAckReceived = true;
                if (packet.getPayload() != null && packet.getPayload().length != 0) {
                    try {
                        BusinessReceiptPayload.DecodedReceipt receipt = BusinessReceiptPayload.decode(packet.getPayload());
                        log.debug("Received business ACK packetId={} status={} code={} from {}",
                                packetId, receipt.status(), receipt.code(), remoteAddress);
                    } catch (IllegalArgumentException ex) {
                        log.warn("Failed to decode business ACK packetId={} from {}: {}",
                                packetId, remoteAddress, ex.getMessage());
                    }
                } else {
                    log.debug("Received business ACK packetId={} from {}", packetId, remoteAddress);
                }
            }
        }

        private void onAckTimeout(long packetId) {
            InflightPacket tracked = inflightPackets.get(packetId);
            if (tracked == null) {
                return;
            }
            tracked.timeoutFuture = null;

            if (applicationAckMaxRetries >= 0 && tracked.retryCount >= applicationAckMaxRetries) {
                inflightPackets.remove(packetId);
                log.warn("Application ACK timeout exceeded for packetId={} after {} retries, dropping inflight entry",
                        packetId, applicationAckMaxRetries);
                drainPendingWrites();
                return;
            }

            tracked.retryCount += 1;
            tracked.resendPending = true;
            ResendRequest request = new ResendRequest(packetId, copyPacket(tracked.packet), tracked.retryCount);
            log.warn("Resending application packetId={} after ACK timeout, retry={}",
                    request.packetId(), request.retryCount());
            ctx.writeAndFlush(request.packet()).addListener((ChannelFutureListener) future -> {
                InflightPacket current = inflightPackets.get(request.packetId());
                if (current == null) {
                    return;
                }
                if (!future.isSuccess()) {
                    inflightPackets.remove(request.packetId());
                    cancelTimeout(current);
                    log.warn("Failed to resend application packetId={} to {}, dropping inflight entry",
                            request.packetId(), ctx.channel().remoteAddress(), future.cause());
                    return;
                }

                current.resendPending = false;
                scheduleTimeout(request.packetId(), current);
            });
        }

        private void scheduleTimeout(long packetId, InflightPacket packet) {
            if (applicationAckTimeoutMillis <= 0) {
                return;
            }
            cancelTimeout(packet);
            packet.timeoutFuture = ctx.executor().schedule(
                    () -> onAckTimeout(packetId),
                    applicationAckTimeoutMillis,
                    TimeUnit.MILLISECONDS);
        }

        private void cancelTimeout(InflightPacket packet) {
            if (packet.timeoutFuture != null) {
                packet.timeoutFuture.cancel(false);
                packet.timeoutFuture = null;
            }
        }

        private void shutdown(String reason) {
            if (!inflightPackets.isEmpty()) {
                for (InflightPacket packet : inflightPackets.values()) {
                    cancelTimeout(packet);
                }
                log.debug("Clearing {} inflight application packets because {}",
                        inflightPackets.size(), reason);
                inflightPackets.clear();
            }
            while (!pendingWrites.isEmpty()) {
                PendingWrite pendingWrite = pendingWrites.pollFirst();
                pendingWrite.promise().tryFailure(new IllegalStateException("channel closed before ACK window slot opened"));
            }
        }

        private boolean isWindowFull() {
            return applicationAckWindowSize > 0 && inflightPackets.size() >= applicationAckWindowSize;
        }

        private void drainPendingWrites() {
            while (!pendingWrites.isEmpty() && !isWindowFull() && ctx.channel().isActive()) {
                PendingWrite pendingWrite = pendingWrites.pollFirst();
                if (pendingWrite.promise().isDone()) {
                    continue;
                }
                writeNow(pendingWrite.packet(), pendingWrite.promise());
            }
            ctx.flush();
        }
    }

    private static final class InflightPacket {
        private final Packet packet;
        private int retryCount;
        private boolean resendPending;
        private boolean businessAckReceived;
        private ScheduledFuture<?> timeoutFuture;

        private InflightPacket(Packet packet) {
            this.packet = packet;
        }
    }

    private record PendingWrite(Packet packet, ChannelPromise promise) {}

    private record ResendRequest(long packetId, Packet packet, int retryCount) {}
}
