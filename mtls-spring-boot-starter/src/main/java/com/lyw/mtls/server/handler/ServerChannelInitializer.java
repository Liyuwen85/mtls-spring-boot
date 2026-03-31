package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.guard.ConnectionGuard;
import com.lyw.mtls.server.guard.ConnectionGuardHandler;
import com.lyw.mtls.server.NettyServerConfig;
import com.lyw.mtls.server.protocol.PacketDecoder;
import com.lyw.mtls.server.protocol.PacketDispatcher;
import com.lyw.mtls.server.protocol.PacketEncoder;
import com.lyw.mtls.server.ssl.SslContextFactory;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.handler.ssl.SslHandler;
import io.netty.handler.timeout.IdleStateHandler;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.TimeUnit;

/**
 * Netty Channel Pipeline 初始化器，为每个新连接组装完整的处理链。
 *
 * <p>Pipeline 顺序：
 * <pre>
 * ConnectionGuardHandler → SslHandler → PacketDecoder → PacketEncoder
 *   → IdleStateHandler → HeartbeatHandler → BusinessHandler
 * </pre>
 */
@Slf4j
public class ServerChannelInitializer extends ChannelInitializer<SocketChannel> {

    private final SslContextFactory sslContextFactory;
    private final PacketDispatcher packetDispatcher;
    private final ChannelGroup clientChannels;
    private final ConnectionGuard connectionGuard;
    private final NettyServerConfig config;
    private final ConnectionGuardHandler guardHandler;

    public ServerChannelInitializer(SslContextFactory sslContextFactory,
                                    PacketDispatcher packetDispatcher,
                                    ChannelGroup clientChannels,
                                    ConnectionGuard connectionGuard,
                                    NettyServerConfig config) throws Exception {
        this.sslContextFactory = sslContextFactory;
        sslContextFactory.createSslContext(); // initial build
        this.packetDispatcher = packetDispatcher;
        this.clientChannels = clientChannels;
        this.connectionGuard = connectionGuard;
        this.config = config;
        this.guardHandler = new ConnectionGuardHandler(connectionGuard);
        log.info("SSL context initialized successfully");
    }

    @Override
    protected void initChannel(SocketChannel ch) {
        clientChannels.add(ch);
        // Always use the latest SslContext (supports hot reload)
        SslHandler sslHandler = sslContextFactory.current().newHandler(ch.alloc());
        ch.pipeline()
                .addLast("guard", guardHandler)
                .addLast("ssl", sslHandler)
                .addLast("packetDecoder", new PacketDecoder())
                .addLast("packetEncoder", new PacketEncoder())
                .addLast("idleState", new IdleStateHandler(60, 0, 0, TimeUnit.SECONDS))
                .addLast("heartbeat", new HeartbeatHandler())
                .addLast("outboundApplicationAck", new OutboundApplicationAckHandler(config))
                .addLast("business", new BusinessHandler(packetDispatcher, connectionGuard, config));
    }
}
