package com.lyw.mtls.server.handler;

import com.lyw.mtls.server.protocol.Packet;
import com.lyw.mtls.server.protocol.PacketType;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import lombok.extern.slf4j.Slf4j;

/**
 * 心跳处理 Handler，拦截 {@link PacketType#HEARTBEAT} 类型的包并原样回复。
 *
 * <p>非心跳包透传给下游 {@link BusinessHandler}。
 * 同时监听 {@link IdleStateEvent}，读空闲超时（默认 60 秒）时关闭连接。
 */
@Slf4j
public class HeartbeatHandler extends SimpleChannelInboundHandler<Packet> {

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Packet msg) {
        if (msg.getType() == PacketType.HEARTBEAT) {
            log.debug("Received heartbeat from {}", ctx.channel().remoteAddress());
            ctx.writeAndFlush(new Packet(PacketType.HEARTBEAT, msg.getPayload()));
            return;
        }
        // Not a heartbeat, pass to next handler
        ctx.fireChannelRead(msg);
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt instanceof IdleStateEvent idleEvent) {
            if (idleEvent.state() == IdleState.READER_IDLE) {
                log.warn("No heartbeat from client {}, closing connection", ctx.channel().remoteAddress());
                ctx.close();
            }
        } else {
            super.userEventTriggered(ctx, evt);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("Channel exception from {}: {}", ctx.channel().remoteAddress(), cause.getMessage(), cause);
        ctx.close();
    }
}
