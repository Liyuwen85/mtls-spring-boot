package com.lyw.mtls.server.protocol;

import static com.lyw.mtls.server.protocol.ProtocolConstants.PACKET_VERSION_WITH_ACK;

public enum PacketType {

    APPLICATION_DATA((byte) 1),
    HEARTBEAT((byte) 2),
    ACK((byte) 3),
    BUSINESS_ACK((byte) 4);

    private final byte value;

    PacketType(byte value) {
        this.value = value;
    }

    public byte value() {
        return value;
    }

    public static PacketType fromByte(byte b) {
        return fromByte(b, PACKET_VERSION_WITH_ACK);
    }

    public static PacketType fromByte(byte b, byte version) {
        for (PacketType type : values()) {
            if (type.value == b) {
                if ((type == ACK || type == BUSINESS_ACK) &&
                        (version & 0xff) < (PACKET_VERSION_WITH_ACK & 0xff)) {
                    break;
                }
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown packet type: " + b + " for version " + version);
    }
}
