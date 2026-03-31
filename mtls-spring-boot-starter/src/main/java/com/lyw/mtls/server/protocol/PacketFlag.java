package com.lyw.mtls.server.protocol;

public enum PacketFlag {

    NONE((short) 0),
    COMPRESSED_LZ4((short) (1 << 0));

    private final short value;

    PacketFlag(short value) {
        this.value = value;
    }

    public short value() {
        return value;
    }

    public static boolean hasFlag(short flags, PacketFlag flag) {
        return (flags & flag.value) != 0;
    }
}
