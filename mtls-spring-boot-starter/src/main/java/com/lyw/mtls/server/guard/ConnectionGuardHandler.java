package com.lyw.mtls.server.guard;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import lombok.extern.slf4j.Slf4j;

import java.net.InetSocketAddress;

/**
 * Netty Pipeline 最前端的连接防护 Handler。
 *
 * <p>在 SSL 握手之前拦截新连接，委托 {@link ConnectionGuard} 执行准入检查。
 * 被拒绝的连接直接关闭，不会进入后续 TLS 握手流程，避免浪费 CPU 资源。
 *
 * <p>标记为 {@link ChannelHandler.Sharable}，所有 Channel 共享同一实例。
 *
 * @see ConnectionGuard
 */
@Slf4j
@ChannelHandler.Sharable
public class ConnectionGuardHandler extends ChannelInboundHandlerAdapter {

    private final ConnectionGuard guard;

    public ConnectionGuardHandler(ConnectionGuard guard) {
        this.guard = guard;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        String ip = extractIp(ctx);
        if (ip == null) {
            log.warn("Connection from unknown address, closing");
            ctx.close();
            return;
        }
        String rejection = guard.checkConnection(ip);
        if (rejection != null) {
            log.warn("Connection rejected from {}: {}", ip, rejection);
            ctx.close();
            return;
        }
        super.channelActive(ctx);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        String ip = extractIp(ctx);
        if (ip != null) {
            guard.onDisconnect(ip);
        }
        super.channelInactive(ctx);
    }

    private String extractIp(ChannelHandlerContext ctx) {
        if (ctx.channel().remoteAddress() instanceof InetSocketAddress addr) {
            return addr.getAddress().getHostAddress();
        }
        return null;
    }
}
