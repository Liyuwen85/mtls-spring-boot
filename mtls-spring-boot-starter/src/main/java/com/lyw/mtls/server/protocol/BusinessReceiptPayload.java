package com.lyw.mtls.server.protocol;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class BusinessReceiptPayload {

    public static final byte PAYLOAD_VERSION = 1;
    public static final int MAX_MESSAGE_BYTES = 1024;

    private BusinessReceiptPayload() {}

    public enum Status {
        SUCCEEDED(0),
        FAILED(1),
        REJECTED(2);

        private final int wireValue;

        Status(int wireValue) {
            this.wireValue = wireValue;
        }

        public int wireValue() {
            return wireValue;
        }

        public static Status fromWireValue(int wireValue) {
            for (Status status : values()) {
                if (status.wireValue == wireValue) {
                    return status;
                }
            }
            throw new IllegalArgumentException("Unsupported business receipt status: " + wireValue);
        }
    }

    public record DecodedReceipt(Status status, int code, String message) {}

    public static byte[] encode(Status status, int code, String message) {
        byte[] messageBytes = truncate(message == null ? new byte[0] : message.getBytes(StandardCharsets.UTF_8));
        ByteBuffer buffer = ByteBuffer.allocate(8 + messageBytes.length);
        buffer.put(PAYLOAD_VERSION);
        buffer.put((byte) status.wireValue());
        buffer.putShort((short) 0);
        buffer.putInt(code);
        buffer.put(messageBytes);
        return buffer.array();
    }

    public static DecodedReceipt decode(byte[] payload) {
        if (payload == null || payload.length < 8) {
            throw new IllegalArgumentException("Business receipt payload is too small");
        }

        ByteBuffer buffer = ByteBuffer.wrap(payload);
        byte version = buffer.get();
        if (version != PAYLOAD_VERSION) {
            throw new IllegalArgumentException("Unsupported business receipt payload version: " + version);
        }

        Status status = Status.fromWireValue(buffer.get() & 0xff);
        short reserved = buffer.getShort();
        if (reserved != 0) {
            throw new IllegalArgumentException("Unsupported business receipt reserved bits: " + reserved);
        }

        int code = buffer.getInt();
        byte[] messageBytes = new byte[buffer.remaining()];
        buffer.get(messageBytes);
        return new DecodedReceipt(status, code, new String(messageBytes, StandardCharsets.UTF_8));
    }

    private static byte[] truncate(byte[] value) {
        if (value.length <= MAX_MESSAGE_BYTES) {
            return value;
        }
        byte[] suffix = "...".getBytes(StandardCharsets.UTF_8);
        int prefixLength = Math.max(0, MAX_MESSAGE_BYTES - suffix.length);
        byte[] truncated = Arrays.copyOf(value, prefixLength + suffix.length);
        System.arraycopy(suffix, 0, truncated, prefixLength, suffix.length);
        return truncated;
    }
}
