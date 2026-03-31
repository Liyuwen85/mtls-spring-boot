package com.lyw.mtls.server.protocol;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;

import java.net.SocketAddress;

import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_HEADER_SIZE_WITH_ACK;
import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_VERSION_WITH_ACK;

/**
 * 消息处理上下文，封装入站 {@link Packet} 和底层 Netty Channel。
 *
 * <p>业务层通过此对象获取消息内容、远端地址，以及可选地回写响应。
 * 在异步监听器中使用时，底层 Channel 的写操作仍然是线程安全的。
 *
 * @see PacketListener
 */
public class PacketContext {

    private final Packet packet;
    private final ChannelHandlerContext channelCtx;

    public PacketContext(Packet packet, ChannelHandlerContext channelCtx) {
        this.packet = packet;
        this.channelCtx = channelCtx;
    }

    public Packet packet() {
        return packet;
    }

    public byte[] payload() {
        return packet.getPayload();
    }

    public Channel channel() {
        return channelCtx.channel();
    }

    public SocketAddress remoteAddress() {
        return channelCtx.channel().remoteAddress();
    }

    /**
     * 向客户端回写应用数据响应。仅在 Channel 仍然活跃时发送。
     *
     * @param payload 响应负载字节数组
     */
    public void reply(byte[] payload) {
        if (channelCtx.channel().isActive()) {
            channelCtx.writeAndFlush(buildReplyPacket(payload));
        }
    }

    public void replyAndClose(byte[] payload) {
        if (channelCtx.channel().isActive()) {
            channelCtx.writeAndFlush(buildReplyPacket(payload))
                    .addListener(ChannelFutureListener.CLOSE);
        }
    }

    public void close() {
        if (channelCtx.channel().isActive()) {
            channelCtx.close();
        }
    }

    private Packet buildReplyPacket(byte[] payload) {
        if (ApplicationAckSupport.canWriteAckTrackedApplicationData(channelCtx.channel())) {
            return new Packet(
                    PACKET_VERSION_WITH_ACK,
                    (short) PACKET_HEADER_SIZE_WITH_ACK,
                    PacketType.APPLICATION_DATA,
                    PacketFlag.NONE.value(),
                    ApplicationAckSupport.nextApplicationPacketId(),
                    payload);
        }
        return new Packet(PacketType.APPLICATION_DATA, payload);
    }
}
