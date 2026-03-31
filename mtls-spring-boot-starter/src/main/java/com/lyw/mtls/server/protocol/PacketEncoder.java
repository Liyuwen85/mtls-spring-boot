package com.lyw.mtls.server.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import net.jpountz.lz4.LZ4Compressor;
import net.jpountz.lz4.LZ4Factory;

import static com.lyw.mtls.server.protocol.ProtocolConstants.*;

/**
 * MTPK 协议编码器，将 {@link Packet} 序列化为二进制帧。
 *
 * <p>当消息类型为 {@link PacketType#APPLICATION_DATA} 且负载超过压缩阈值（默认 10KB）时，
 * 自动使用 LZ4 算法压缩负载并设置 {@link PacketFlag#COMPRESSED_LZ4} 标志位。
 *
 * @see PacketDecoder
 * @see ProtocolConstants
 */
public class PacketEncoder extends MessageToByteEncoder<Packet> {

    private final LZ4Compressor compressor = LZ4Factory.fastestInstance().fastCompressor();
    private final int compressionThreshold;

    public PacketEncoder() {
        this(COMPRESSION_THRESHOLD_BYTES);
    }

    public PacketEncoder(int compressionThreshold) {
        this.compressionThreshold = compressionThreshold;
    }

    @Override
    protected void encode(ChannelHandlerContext ctx, Packet msg, ByteBuf out) {
        byte[] payload = msg.getPayload() == null ? new byte[0] : msg.getPayload();
        byte version = resolveVersion(msg);
        int headerSize = resolveHeaderSize(version);
        short flags = PacketFlag.NONE.value();
        int wirePayloadSize = payload.length;

        if (msg.getType() == PacketType.ACK && payload.length != 0) {
            throw new IllegalArgumentException("control ack packets must not carry a payload");
        }

        byte[] compressedBuf = null;
        if (msg.getType() == PacketType.APPLICATION_DATA && payload.length > compressionThreshold) {
            int maxCompressedLength = compressor.maxCompressedLength(payload.length);
            compressedBuf = new byte[maxCompressedLength];
            wirePayloadSize = compressor.compress(payload, 0, payload.length, compressedBuf, 0, maxCompressedLength);
            flags |= PacketFlag.COMPRESSED_LZ4.value();
        }

        validateMetadata(version, msg.getType(), flags, msg.getPacketId(), wirePayloadSize, payload.length);

        out.writeBytes(PACKET_MAGIC);
        out.writeByte(version);
        out.writeByte(msg.getType().value());
        out.writeShort(flags);
        if ((version & 0xff) >= (PACKET_VERSION_WITH_ACK & 0xff)) {
            out.writeLong(msg.getPacketId());
        }
        out.writeInt(wirePayloadSize);
        out.writeInt(payload.length);

        if (compressedBuf != null) {
            out.writeBytes(compressedBuf, 0, wirePayloadSize);
        } else {
            out.writeBytes(payload);
        }

        msg.setVersion(version);
        msg.setHeaderSize((short) headerSize);
        msg.setFlags(flags);
    }

    private byte resolveVersion(Packet msg) {
        if (msg.getVersion() != 0) {
            return msg.getVersion();
        }
        if (msg.getType() == PacketType.BUSINESS_ACK && msg.getPayload() != null && msg.getPayload().length != 0) {
            return PACKET_VERSION_WITH_BUSINESS_RECEIPT;
        }
        return (msg.getType() == PacketType.ACK || msg.getType() == PacketType.BUSINESS_ACK || msg.getPacketId() != 0L)
                ? PACKET_VERSION_WITH_ACK
                : PACKET_VERSION;
    }

    private int resolveHeaderSize(byte version) {
        return (version & 0xff) >= (PACKET_VERSION_WITH_ACK & 0xff)
                ? PACKET_HEADER_SIZE_WITH_ACK
                : PACKET_HEADER_SIZE;
    }

    private void validateMetadata(
            byte version,
            PacketType type,
            short flags,
            long packetId,
            int wirePayloadSize,
            int originalPayloadSize) {
        validateFlags(type, flags);

        if (type == PacketType.ACK) {
            if ((version & 0xff) < (PACKET_VERSION_WITH_ACK & 0xff)) {
                throw new IllegalArgumentException("control ack packets require protocol version 3 or newer");
            }
            if (packetId == 0L) {
                throw new IllegalArgumentException("control ack packets require a non-zero packet id");
            }
            if (wirePayloadSize != 0 || originalPayloadSize != 0) {
                throw new IllegalArgumentException("control ack packets must not carry a payload");
            }
            return;
        }

        if (type == PacketType.BUSINESS_ACK) {
            if ((version & 0xff) < (PACKET_VERSION_WITH_ACK & 0xff)) {
                throw new IllegalArgumentException("business ack packets require protocol version 3 or newer");
            }
            if (packetId == 0L) {
                throw new IllegalArgumentException("business ack packets require a non-zero packet id");
            }
            if ((version & 0xff) == (PACKET_VERSION_WITH_ACK & 0xff) &&
                    (wirePayloadSize != 0 || originalPayloadSize != 0)) {
                throw new IllegalArgumentException("protocol version 3 business ack packets must not carry a payload");
            }
            return;
        }

        if ((version & 0xff) == (PACKET_VERSION & 0xff) && packetId != 0L) {
            throw new IllegalArgumentException("packet ids are not supported in protocol version 2");
        }

        if (!PacketFlag.hasFlag(flags, PacketFlag.COMPRESSED_LZ4) && wirePayloadSize != originalPayloadSize) {
            throw new IllegalArgumentException("uncompressed packet size metadata is inconsistent");
        }
    }

    private void validateFlags(PacketType type, short flags) {
        int knownFlags = PacketFlag.COMPRESSED_LZ4.value() & 0xffff;
        if ((((int) flags) & ~knownFlags) != 0) {
            throw new IllegalArgumentException("unsupported packet flags");
        }
        if (type != PacketType.APPLICATION_DATA && PacketFlag.hasFlag(flags, PacketFlag.COMPRESSED_LZ4)) {
            throw new IllegalArgumentException("packet compression is only supported for application-data packets");
        }
    }
}
