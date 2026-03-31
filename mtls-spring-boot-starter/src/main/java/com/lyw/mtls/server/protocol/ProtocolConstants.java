package com.lyw.mtls.server.protocol;

/**
 * MTPK 二进制协议常量定义。
 *
 * <p>协议帧格式（16 字节 header + payload）：
 * <pre>
 * +--------+--------+------+-------+----------------+--------------------+
 * | Magic  | Version| Type | Flags | WirePayloadSize| OriginalPayloadSize|
 * | 4 bytes| 1 byte |1 byte|2 bytes| 4 bytes (BE)   | 4 bytes (BE)       |
 * +--------+--------+------+-------+----------------+--------------------+
 * |                        Payload (wirePayloadSize bytes)               |
 * +---------------------------------------------------------------------+
 * </pre>
 *
 * @see PacketEncoder
 * @see PacketDecoder
 */
public final class ProtocolConstants {

    private ProtocolConstants() {}

    public static final byte[] PACKET_MAGIC = {'M', 'T', 'P', 'K'};
    public static final byte PACKET_VERSION = 2;
    public static final byte PACKET_VERSION_WITH_ACK = 3;
    public static final byte PACKET_VERSION_WITH_BUSINESS_RECEIPT = 4;
    public static final int PACKET_HEADER_SIZE = 16;
    public static final int PACKET_HEADER_SIZE_WITH_ACK = 24;
    public static final int COMPRESSION_THRESHOLD_BYTES = 10 * 1024;
    public static final int DEFAULT_MAX_PACKET_PAYLOAD_SIZE = 16 * 1024 * 1024;
}
