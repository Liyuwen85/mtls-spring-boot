package com.lyw.mtls.server.protocol;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static com.lyw.mtls.server.protocol.ProtocolConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class PacketCodecTest {

    @Test
    void encodeAndDecodeSmallPacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        byte[] payload = "hello".getBytes(StandardCharsets.UTF_8);
        Packet original = new Packet(PacketType.APPLICATION_DATA, payload);

        assertTrue(channel.writeOutbound(original));
        ByteBuf encoded = channel.readOutbound();

        // Verify header
        assertEquals('M', encoded.readByte());
        assertEquals('T', encoded.readByte());
        assertEquals('P', encoded.readByte());
        assertEquals('K', encoded.readByte());
        assertEquals(PACKET_VERSION, encoded.readByte());
        assertEquals(PacketType.APPLICATION_DATA.value(), encoded.readByte());
        assertEquals(0, encoded.readShort()); // no compression
        assertEquals(payload.length, encoded.readInt()); // wire size
        assertEquals(payload.length, encoded.readInt()); // original size

        // Feed encoded data into decoder
        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));

        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(PacketType.APPLICATION_DATA, decoded.getType());
        assertEquals(PACKET_VERSION, decoded.getVersion());
        assertEquals(0L, decoded.getPacketId());
        assertArrayEquals(payload, decoded.getPayload());

        channel.finish();
    }

    @Test
    void encodeAndDecodeApplicationPacketWithPacketIdUsesVersion3() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        byte[] payload = "hello-ack".getBytes(StandardCharsets.UTF_8);
        Packet original = new Packet(PacketType.APPLICATION_DATA, payload, 42L);

        assertTrue(channel.writeOutbound(original));
        ByteBuf encoded = channel.readOutbound();

        assertEquals('M', encoded.readByte());
        assertEquals('T', encoded.readByte());
        assertEquals('P', encoded.readByte());
        assertEquals('K', encoded.readByte());
        assertEquals(PACKET_VERSION_WITH_ACK, encoded.readByte());
        assertEquals(PacketType.APPLICATION_DATA.value(), encoded.readByte());
        assertEquals(0, encoded.readShort());
        assertEquals(42L, encoded.readLong());
        assertEquals(payload.length, encoded.readInt());
        assertEquals(payload.length, encoded.readInt());

        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));

        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(PACKET_VERSION_WITH_ACK, decoded.getVersion());
        assertEquals(PacketType.APPLICATION_DATA, decoded.getType());
        assertEquals(42L, decoded.getPacketId());
        assertArrayEquals(payload, decoded.getPayload());

        channel.finish();
    }

    @Test
    void encodeAndDecodeAckPacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        Packet original = new Packet(PacketType.ACK, new byte[0], 99L);

        assertTrue(channel.writeOutbound(original));
        ByteBuf encoded = channel.readOutbound();

        assertEquals('M', encoded.readByte());
        assertEquals('T', encoded.readByte());
        assertEquals('P', encoded.readByte());
        assertEquals('K', encoded.readByte());
        assertEquals(PACKET_VERSION_WITH_ACK, encoded.readByte());
        assertEquals(PacketType.ACK.value(), encoded.readByte());
        assertEquals(0, encoded.readShort());
        assertEquals(99L, encoded.readLong());
        assertEquals(0, encoded.readInt());
        assertEquals(0, encoded.readInt());

        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));

        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(PacketType.ACK, decoded.getType());
        assertEquals(99L, decoded.getPacketId());
        assertEquals(0, decoded.getPayload().length);

        channel.finish();
    }

    @Test
    void encodeAndDecodeBusinessAckPacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        Packet original = new Packet(PacketType.BUSINESS_ACK, new byte[0], 123L);

        assertTrue(channel.writeOutbound(original));
        ByteBuf encoded = channel.readOutbound();

        assertEquals('M', encoded.readByte());
        assertEquals('T', encoded.readByte());
        assertEquals('P', encoded.readByte());
        assertEquals('K', encoded.readByte());
        assertEquals(PACKET_VERSION_WITH_ACK, encoded.readByte());
        assertEquals(PacketType.BUSINESS_ACK.value(), encoded.readByte());
        assertEquals(0, encoded.readShort());
        assertEquals(123L, encoded.readLong());
        assertEquals(0, encoded.readInt());
        assertEquals(0, encoded.readInt());

        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));

        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(PacketType.BUSINESS_ACK, decoded.getType());
        assertEquals(123L, decoded.getPacketId());
        assertEquals(0, decoded.getPayload().length);

        channel.finish();
    }

    @Test
    void encodeAndDecodeDetailedBusinessAckPacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        byte[] payload = BusinessReceiptPayload.encode(BusinessReceiptPayload.Status.FAILED, 7, "boom");
        Packet original = new Packet(PacketType.BUSINESS_ACK, payload, 124L);

        assertTrue(channel.writeOutbound(original));
        ByteBuf encoded = channel.readOutbound();

        assertEquals('M', encoded.readByte());
        assertEquals('T', encoded.readByte());
        assertEquals('P', encoded.readByte());
        assertEquals('K', encoded.readByte());
        assertEquals(PACKET_VERSION_WITH_BUSINESS_RECEIPT, encoded.readByte());
        assertEquals(PacketType.BUSINESS_ACK.value(), encoded.readByte());
        assertEquals(0, encoded.readShort());
        assertEquals(124L, encoded.readLong());
        assertEquals(payload.length, encoded.readInt());
        assertEquals(payload.length, encoded.readInt());

        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));

        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertEquals(PacketType.BUSINESS_ACK, decoded.getType());
        assertEquals(124L, decoded.getPacketId());
        assertArrayEquals(payload, decoded.getPayload());

        BusinessReceiptPayload.DecodedReceipt receipt = BusinessReceiptPayload.decode(decoded.getPayload());
        assertEquals(BusinessReceiptPayload.Status.FAILED, receipt.status());
        assertEquals(7, receipt.code());
        assertEquals("boom", receipt.message());

        channel.finish();
    }

    @Test
    void encodeAndDecodeWithLz4Compression() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        // Create payload > 10KB to trigger compression
        byte[] payload = new byte[12 * 1024];
        Arrays.fill(payload, (byte) 'A');

        assertTrue(channel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, payload)));
        ByteBuf encoded = channel.readOutbound();

        // Verify compression flag is set
        encoded.skipBytes(5); // magic + version
        encoded.readByte();   // type
        short flags = encoded.readShort();
        assertTrue(PacketFlag.hasFlag(flags, PacketFlag.COMPRESSED_LZ4));
        int wireSize = encoded.readInt();
        int originalSize = encoded.readInt();
        assertEquals(payload.length, originalSize);
        assertTrue(wireSize < originalSize, "Compressed size should be smaller");

        // Decode and verify roundtrip
        encoded.resetReaderIndex();
        assertTrue(channel.writeInbound(encoded));
        Packet decoded = channel.readInbound();
        assertNotNull(decoded);
        assertArrayEquals(payload, decoded.getPayload());

        channel.finish();
    }

    @Test
    void heartbeatPacketNotCompressed() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder(), new PacketDecoder());

        // Heartbeat payload > threshold should NOT be compressed
        byte[] payload = new byte[12 * 1024];
        assertTrue(channel.writeOutbound(new Packet(PacketType.HEARTBEAT, payload)));
        ByteBuf encoded = channel.readOutbound();

        encoded.skipBytes(6); // magic + version + type
        short flags = encoded.readShort();
        assertFalse(PacketFlag.hasFlag(flags, PacketFlag.COMPRESSED_LZ4));

        channel.finish();
    }

    @Test
    void ackPacketWithPayloadIsRejectedByEncoder() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketEncoder());

        assertThrows(EncoderException.class,
                () -> channel.writeOutbound(new Packet(PacketType.ACK, new byte[]{1}, 7L)));

        channel.finish();
    }

    @Test
    void decoderWaitsForCompletePacket() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketDecoder());

        // Write only partial header (8 bytes of 16)
        ByteBuf partial = Unpooled.buffer();
        partial.writeBytes(PACKET_MAGIC);
        partial.writeByte(PACKET_VERSION);
        partial.writeByte(PacketType.APPLICATION_DATA.value());
        partial.writeShort(0);

        assertFalse(channel.writeInbound(partial));
        assertNull(channel.readInbound()); // nothing decoded yet

        channel.finish();
    }

    @Test
    void decoderRejectsInvalidMagic() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketDecoder());

        ByteBuf bad = Unpooled.buffer(PACKET_HEADER_SIZE);
        bad.writeBytes(new byte[]{'B', 'A', 'D', '!'});
        bad.writeByte(PACKET_VERSION);
        bad.writeByte(PacketType.APPLICATION_DATA.value());
        bad.writeShort(0);
        bad.writeInt(0);
        bad.writeInt(0);

        channel.writeInbound(bad);
        assertFalse(channel.isActive()); // channel should be closed

        channel.finish();
    }

    @Test
    void decoderRejectsNegativePayloadSize() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketDecoder());

        ByteBuf bad = Unpooled.buffer(PACKET_HEADER_SIZE);
        bad.writeBytes(PACKET_MAGIC);
        bad.writeByte(PACKET_VERSION);
        bad.writeByte(PacketType.APPLICATION_DATA.value());
        bad.writeShort(0);
        bad.writeInt(-1); // negative wire size
        bad.writeInt(10);

        channel.writeInbound(bad);
        assertFalse(channel.isActive());

        channel.finish();
    }

    @Test
    void decoderRejectsVersion2PacketWithAckType() {
        EmbeddedChannel channel = new EmbeddedChannel(new PacketDecoder());

        ByteBuf bad = Unpooled.buffer(PACKET_HEADER_SIZE);
        bad.writeBytes(PACKET_MAGIC);
        bad.writeByte(PACKET_VERSION);
        bad.writeByte(PacketType.ACK.value());
        bad.writeShort(0);
        bad.writeInt(0);
        bad.writeInt(0);

        channel.writeInbound(bad);
        assertFalse(channel.isActive());

        channel.finish();
    }

    @Test
    void decoderHandlesMultiplePacketsInOneBuffer() {
        EmbeddedChannel encodeChannel = new EmbeddedChannel(new PacketEncoder());
        EmbeddedChannel decodeChannel = new EmbeddedChannel(new PacketDecoder());

        byte[] payload1 = "first".getBytes(StandardCharsets.UTF_8);
        byte[] payload2 = "second".getBytes(StandardCharsets.UTF_8);

        encodeChannel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, payload1));
        encodeChannel.writeOutbound(new Packet(PacketType.APPLICATION_DATA, payload2));

        ByteBuf combined = Unpooled.buffer();
        combined.writeBytes((ByteBuf) encodeChannel.readOutbound());
        combined.writeBytes((ByteBuf) encodeChannel.readOutbound());

        assertTrue(decodeChannel.writeInbound(combined));

        Packet decoded1 = decodeChannel.readInbound();
        Packet decoded2 = decodeChannel.readInbound();
        assertNotNull(decoded1);
        assertNotNull(decoded2);
        assertArrayEquals(payload1, decoded1.getPayload());
        assertArrayEquals(payload2, decoded2.getPayload());

        encodeChannel.finish();
        decodeChannel.finish();
    }
}
