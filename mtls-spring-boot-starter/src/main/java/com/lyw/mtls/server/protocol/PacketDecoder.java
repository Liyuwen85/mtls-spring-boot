package com.lyw.mtls.server.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import lombok.extern.slf4j.Slf4j;
import net.jpountz.lz4.LZ4Factory;
import net.jpountz.lz4.LZ4FastDecompressor;

import java.util.List;

import static com.lyw.mtls.server.protocol.ProtocolConstants.*;

/**
 * MTPK 协议解码器，从字节流中解析 {@link Packet}。
 *
 * <p>处理粘包/半包，支持 LZ4 解压。对异常包（无效 magic、版本不匹配、
 * 负数 payload size、解压失败等）记录错误日志并关闭连接。
 *
 * @see PacketEncoder
 * @see ProtocolConstants
 */
@Slf4j
public class PacketDecoder extends ByteToMessageDecoder {

    private final LZ4FastDecompressor decompressor = LZ4Factory.fastestInstance().fastDecompressor();
    private final int maxPayloadSize;

    public PacketDecoder() {
        this(DEFAULT_MAX_PACKET_PAYLOAD_SIZE);
    }

    public PacketDecoder(int maxPayloadSize) {
        this.maxPayloadSize = maxPayloadSize;
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        while (in.readableBytes() >= PACKET_HEADER_SIZE) {
            in.markReaderIndex();

            // Validate magic
            for (byte m : PACKET_MAGIC) {
                if (in.readByte() != m) {
                    in.resetReaderIndex();
                    log.error("Invalid packet magic from {}, closing connection", ctx.channel().remoteAddress());
                    ctx.close();
                    return;
                }
            }

            byte version = in.readByte();
            if (version != PACKET_VERSION &&
                    version != PACKET_VERSION_WITH_ACK &&
                    version != PACKET_VERSION_WITH_BUSINESS_RECEIPT) {
                log.error("Unsupported packet version {} from {}", version, ctx.channel().remoteAddress());
                ctx.close();
                return;
            }

            int headerSize = resolveHeaderSize(version);
            if (in.readableBytes() + 5 < headerSize) {
                in.resetReaderIndex();
                return;
            }

            byte rawType = in.readByte();
            PacketType type;
            try {
                type = PacketType.fromByte(rawType, version);
            } catch (IllegalArgumentException e) {
                log.error("Unknown packet type {} from {}", rawType, ctx.channel().remoteAddress());
                ctx.close();
                return;
            }

            short flags = in.readShort();
            long packetId = (version & 0xff) >= (PACKET_VERSION_WITH_ACK & 0xff) ? in.readLong() : 0L;
            int wirePayloadSize = in.readInt();
            int originalPayloadSize = in.readInt();

            if (wirePayloadSize < 0 || originalPayloadSize < 0) {
                log.error("Negative payload size (wire={}, original={}) from {}",
                        wirePayloadSize, originalPayloadSize, ctx.channel().remoteAddress());
                ctx.close();
                return;
            }

            if (wirePayloadSize > maxPayloadSize || originalPayloadSize > maxPayloadSize) {
                log.error("Packet payload exceeds limit (wire={}, original={}, max={}) from {}",
                        wirePayloadSize, originalPayloadSize, maxPayloadSize, ctx.channel().remoteAddress());
                ctx.close();
                return;
            }

            try {
                validateMetadata(version, type, flags, packetId, wirePayloadSize, originalPayloadSize);
            } catch (IllegalArgumentException e) {
                log.error("Invalid packet metadata from {}: {}", ctx.channel().remoteAddress(), e.getMessage());
                ctx.close();
                return;
            }

            if (in.readableBytes() < wirePayloadSize) {
                in.resetReaderIndex();
                return; // Wait for more data
            }

            byte[] wirePayload = new byte[wirePayloadSize];
            in.readBytes(wirePayload);

            byte[] payload;
            if (PacketFlag.hasFlag(flags, PacketFlag.COMPRESSED_LZ4)) {
                try {
                    payload = new byte[originalPayloadSize];
                    decompressor.decompress(wirePayload, 0, payload, 0, originalPayloadSize);
                } catch (Exception e) {
                    log.error("LZ4 decompression failed from {}: {}", ctx.channel().remoteAddress(), e.getMessage());
                    ctx.close();
                    return;
                }
            } else {
                payload = wirePayload;
            }

            out.add(new Packet(version, (short) headerSize, type, flags, packetId, payload));
        }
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
