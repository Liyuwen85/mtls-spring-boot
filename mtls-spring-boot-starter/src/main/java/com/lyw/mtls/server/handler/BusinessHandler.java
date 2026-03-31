package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.protocol.BusinessReceiptPayload;
import com.lyw.mtls.server.guard.ConnectionGuard;
import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketContext;
import com.lyw.mtls.server.protocol.PacketDispatcher;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.ssl.SslHandler;
import lombok.extern.slf4j.Slf4j;

import javax.net.ssl.SSLSession;
import java.net.InetSocketAddress;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pipeline 末端业务 Handler，将应用数据包分发给 {@link PacketDispatcher}。
 *
 * <p>同时负责 TLS 握手结果的日志记录和握手失败时的自动封禁上报。
 *
 * @see PacketDispatcher
 * @see PacketListener
 */
@Slf4j
public class BusinessHandler extends SimpleChannelInboundHandler<Packet> {

    private final PacketDispatcher dispatcher;
    private final ConnectionGuard guard;
    private final boolean enableApplicationAck;
    private final boolean enableApplicationBusinessAck;
    private final boolean enableApplicationBusinessAckDetails;
    private final int applicationDedupCacheSize;
    private final long applicationDedupTtlMillis;
    private final Object inboundDedupLock = new Object();
    private final LinkedHashMap<Long, DedupEntry> inboundApplicationDedup = new LinkedHashMap<>();

    public BusinessHandler(PacketDispatcher dispatcher, ConnectionGuard guard, NettyServerConfig config) {
        this.dispatcher = dispatcher;
        this.guard = guard;
        this.enableApplicationAck = config.isEnableApplicationAck();
        this.enableApplicationBusinessAck = enableApplicationAck && config.isEnableApplicationBusinessAck();
        this.enableApplicationBusinessAckDetails = this.enableApplicationBusinessAck &&
                config.isEnableApplicationBusinessAckDetails();
        this.applicationDedupCacheSize = config.getApplicationDedupCacheSize();
        this.applicationDedupTtlMillis = Math.max(config.getApplicationDedupTtlSeconds(), 0) * 1000L;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        SslHandler sslHandler = ctx.pipeline().get(SslHandler.class);
        if (sslHandler != null) {
            sslHandler.handshakeFuture().addListener(future -> {
                if (future.isSuccess()) {
                    SSLSession session = sslHandler.engine().getSession();
                    log.info("TLS handshake complete: protocol={}, cipher={}",
                            session.getProtocol(), session.getCipherSuite());
                    try {
                        Certificate[] peerCerts = session.getPeerCertificates();
                        if (peerCerts.length > 0 && peerCerts[0] instanceof X509Certificate x509) {
                            log.info("Client certificate: subject={}, issuer={}",
                                    x509.getSubjectX500Principal(),
                                    x509.getIssuerX500Principal());
                        }
                    } catch (Exception e) {
                        log.warn("Could not retrieve peer certificate", e);
                    }
                } else {
                    log.error("TLS handshake failed", future.cause());
                    if (ctx.channel().remoteAddress() instanceof InetSocketAddress addr) {
                        guard.onTlsFailure(addr.getAddress().getHostAddress());
                    }
                    ctx.close();
                }
            });
        }
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Packet msg) {
        if (msg.getType() == PacketType.ACK) {
            log.debug("Received application ACK packetId={} from {}", msg.getPacketId(), ctx.channel().remoteAddress());
            return;
        }

        if (msg.getType() == PacketType.BUSINESS_ACK) {
            if (msg.getPayload() != null && msg.getPayload().length != 0) {
                try {
                    BusinessReceiptPayload.DecodedReceipt receipt = BusinessReceiptPayload.decode(msg.getPayload());
                    log.debug(
                            "Received business ACK packetId={} status={} code={} from {}",
                            msg.getPacketId(),
                            receipt.status(),
                            receipt.code(),
                            ctx.channel().remoteAddress());
                } catch (IllegalArgumentException ex) {
                    log.warn("Failed to decode business ACK packetId={} from {}: {}",
                            msg.getPacketId(), ctx.channel().remoteAddress(), ex.getMessage());
                }
            } else {
                log.debug("Received business ACK packetId={} from {}", msg.getPacketId(), ctx.channel().remoteAddress());
            }
            return;
        }

        DedupState dedupState = DedupState.firstDelivery();
        if (enableApplicationAck &&
                msg.getType() == PacketType.APPLICATION_DATA &&
                msg.getPacketId() != 0L) {
            dedupState = registerInboundApplicationPacket(msg.getPacketId());
            sendControlAck(ctx, PacketType.ACK, msg.getPacketId(), "application");
            if (dedupState.duplicate) {
                log.debug("Dropped duplicate application packetId={} from {}", msg.getPacketId(), ctx.channel().remoteAddress());
                if (enableApplicationBusinessAck && dedupState.businessAckPayload != null) {
                    sendBusinessAck(ctx, msg.getPacketId(), dedupState.businessAckPayload, "business");
                }
                return;
            }
        }

        PacketContext packetContext = new PacketContext(msg, ctx);
        dispatcher.dispatch(packetContext).whenComplete((ignored, throwable) -> {
            if (throwable != null) {
                log.warn("Business dispatch failed for packetId={} from {}",
                        msg.getPacketId(), ctx.channel().remoteAddress(), throwable);
                if (enableApplicationBusinessAckDetails &&
                        msg.getType() == PacketType.APPLICATION_DATA &&
                        msg.getPacketId() != 0L &&
                        ctx.channel().isActive()) {
                    byte[] payload = BusinessReceiptPayload.encode(
                            BusinessReceiptPayload.Status.FAILED,
                            1,
                            throwable.getMessage() == null ? "business dispatch failed" : throwable.getMessage());
                    sendBusinessAck(ctx, msg.getPacketId(), payload, "business");
                    markBusinessAckSent(msg.getPacketId(), payload);
                }
                return;
            }

            if (enableApplicationBusinessAck &&
                    msg.getType() == PacketType.APPLICATION_DATA &&
                    msg.getPacketId() != 0L &&
                    ctx.channel().isActive()) {
                byte[] payload = enableApplicationBusinessAckDetails
                        ? BusinessReceiptPayload.encode(BusinessReceiptPayload.Status.SUCCEEDED, 0, "")
                        : new byte[0];
                sendBusinessAck(ctx, msg.getPacketId(), payload, "business");
                markBusinessAckSent(msg.getPacketId(), payload);
            }
        });
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("Channel exception from {}: {}", ctx.channel().remoteAddress(), cause.getMessage(), cause);
        ctx.close();
    }

    private void sendControlAck(ChannelHandlerContext ctx, PacketType packetType, long packetId, String label) {
        Packet ack = new Packet(packetType, new byte[0], packetId);
        ctx.writeAndFlush(ack).addListener(future -> {
            if (!future.isSuccess()) {
                log.warn("Failed to send {} ACK packetId={} to {}",
                        label, packetId, ctx.channel().remoteAddress(), future.cause());
            }
        });
    }

    private void sendBusinessAck(ChannelHandlerContext ctx, long packetId, byte[] payload, String label) {
        Packet ack = new Packet(PacketType.BUSINESS_ACK, payload, packetId);
        ctx.writeAndFlush(ack).addListener(future -> {
            if (!future.isSuccess()) {
                log.warn("Failed to send {} ACK packetId={} to {}",
                        label, packetId, ctx.channel().remoteAddress(), future.cause());
            }
        });
    }

    private DedupState registerInboundApplicationPacket(long packetId) {
        long now = System.currentTimeMillis();
        synchronized (inboundDedupLock) {
            pruneInboundApplicationDedup(now);
            DedupEntry entry = inboundApplicationDedup.get(packetId);
            if (entry != null) {
                entry.observedAtMillis = now;
                return new DedupState(true, entry.businessAckPayload == null ? null : entry.businessAckPayload.clone());
            }

            inboundApplicationDedup.put(packetId, new DedupEntry(now, null));
            return DedupState.firstDelivery();
        }
    }

    private void markBusinessAckSent(long packetId, byte[] payload) {
        synchronized (inboundDedupLock) {
            DedupEntry entry = inboundApplicationDedup.get(packetId);
            if (entry != null) {
                entry.businessAckPayload = payload == null ? new byte[0] : payload.clone();
                entry.observedAtMillis = System.currentTimeMillis();
            }
        }
    }

    private void pruneInboundApplicationDedup(long now) {
        Iterator<Map.Entry<Long, DedupEntry>> iterator = inboundApplicationDedup.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, DedupEntry> entry = iterator.next();
            boolean ttlExpired = applicationDedupTtlMillis > 0 &&
                    now - entry.getValue().observedAtMillis > applicationDedupTtlMillis;
            boolean overCapacity = applicationDedupCacheSize > 0 &&
                    inboundApplicationDedup.size() >= applicationDedupCacheSize;
            if (!ttlExpired && !overCapacity) {
                break;
            }
            iterator.remove();
        }
    }

    private record DedupState(boolean duplicate, byte[] businessAckPayload) {
        private static DedupState firstDelivery() {
            return new DedupState(false, null);
        }
    }

    private static final class DedupEntry {
        private long observedAtMillis;
        private byte[] businessAckPayload;

        private DedupEntry(long observedAtMillis, byte[] businessAckPayload) {
            this.observedAtMillis = observedAtMillis;
            this.businessAckPayload = businessAckPayload;
        }
    }
}
