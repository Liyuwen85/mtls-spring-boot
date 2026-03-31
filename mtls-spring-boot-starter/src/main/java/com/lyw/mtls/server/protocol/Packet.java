package com.lyw.mtls.server.protocol;

import lombok.Data;

/**
 * 解码后的协议消息对象，在 Pipeline 中各 Handler 之间传递。
 *
 * @see PacketType
 * @see PacketDecoder
 */
@Data
public class Packet {

    private byte version;
    private short headerSize;
    private PacketType type;
    private short flags;
    private long packetId;
    private byte[] payload;

    public Packet(PacketType type, byte[] payload) {
        this((byte) 0, (short) 0, type, PacketFlag.NONE.value(), 0L, payload);
    }

    public Packet(PacketType type, byte[] payload, long packetId) {
        this((byte) 0, (short) 0, type, PacketFlag.NONE.value(), packetId, payload);
    }

    public Packet(byte version, short headerSize, PacketType type, short flags, long packetId, byte[] payload) {
        this.version = version;
        this.headerSize = headerSize;
        this.type = type;
        this.flags = flags;
        this.packetId = packetId;
        this.payload = payload == null ? new byte[0] : payload;
    }

    public boolean hasFlag(PacketFlag flag) {
        return PacketFlag.hasFlag(flags, flag);
    }
}
