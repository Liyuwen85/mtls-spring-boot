package com.lyw.mtls.server;

import com.lyw.mtls.server.handler.ServerChannelInitializer;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.WriteBufferWaterMark;
import io.netty.channel.epoll.Epoll;
import io.netty.channel.epoll.EpollEventLoopGroup;
import io.netty.channel.epoll.EpollServerSocketChannel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;

import java.util.concurrent.TimeUnit;

/**
 * Netty TCP 服务器，实现 {@link SmartLifecycle} 随 Spring 容器启停。
 *
 * <p>支持 Linux epoll 自动检测、优雅关闭（先停止接受新连接，等待存量连接排空后再关闭 EventLoop）。
 *
 * @see ServerChannelInitializer
 * @see NettyServerConfig
 */
@Slf4j
@RequiredArgsConstructor
public class NettyTcpServer implements SmartLifecycle {

    private final NettyServerConfig config;
    private final ServerChannelInitializer initializer;
    private final ChannelGroup clientChannels;

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;
    private volatile boolean running;

    public int getPort() {
        return config.getPort();
    }

    public int getActiveConnections() {
        return clientChannels.size();
    }

    @Override
    public void start() {
        boolean useEpoll = Epoll.isAvailable();
        log.info("Transport: {}", useEpoll ? "epoll" : "NIO");

        bossGroup = useEpoll ? new EpollEventLoopGroup(1) : new NioEventLoopGroup(1);
        workerGroup = useEpoll ? new EpollEventLoopGroup() : new NioEventLoopGroup();

        try {
            ServerBootstrap bootstrap = new ServerBootstrap()
                    .group(bossGroup, workerGroup)
                    .channel(useEpoll ? EpollServerSocketChannel.class : NioServerSocketChannel.class)
                    .childHandler(initializer)
                    .option(ChannelOption.SO_BACKLOG, 4096)
                    .childOption(ChannelOption.SO_KEEPALIVE, true)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childOption(ChannelOption.WRITE_BUFFER_WATER_MARK,
                            new WriteBufferWaterMark(32 * 1024, 64 * 1024));

            serverChannel = bootstrap.bind(config.getPort()).sync().channel();
            running = true;
            log.info("Netty mTLS TCP server started on port {}", config.getPort());
        } catch (InterruptedException e) {
            shutdownEventLoops();
            Thread.currentThread().interrupt();
            throw new RuntimeException("Failed to start Netty server", e);
        } catch (Exception e) {
            shutdownEventLoops();
            throw new RuntimeException("Failed to start Netty server", e);
        }
    }

    private void shutdownEventLoops() {
        if (workerGroup != null) {
            workerGroup.shutdownGracefully(0, 3, TimeUnit.SECONDS);
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully(0, 3, TimeUnit.SECONDS);
        }
    }

    @Override
    public void stop() {
        log.info("Graceful shutdown started...");
        running = false;

        // Step 1: stop accepting new connections
        if (serverChannel != null) {
            serverChannel.close().syncUninterruptibly();
            log.info("Stopped accepting new connections");
        }

        // Step 2: wait for existing connections to drain
        int shutdownTimeoutSeconds = config.getShutdownTimeoutSeconds();
        if (!clientChannels.isEmpty()) {
            log.info("Waiting up to {}s for {} active connections to close...",
                    shutdownTimeoutSeconds, clientChannels.size());
            long deadline = System.currentTimeMillis() + shutdownTimeoutSeconds * 1000L;
            while (!clientChannels.isEmpty() && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (!clientChannels.isEmpty()) {
                log.warn("Force closing {} remaining connections", clientChannels.size());
                clientChannels.close().syncUninterruptibly();
            }
        }

        // Step 3: shutdown event loops
        if (workerGroup != null) {
            workerGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
        log.info("Netty server stopped");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
