package com.example.demo.listener;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lyw.mtls.server.protocol.PacketContext;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "demo.file-transfer", name = "enabled", havingValue = "true", matchIfMissing = true)
public class FileTransferPacketHandler {

    private static final String COMMAND_PREFIX = "__mtls_file__:";
    private static final byte[] COMMAND_PREFIX_BYTES = COMMAND_PREFIX.getBytes(StandardCharsets.UTF_8);
    private static final String PROTOCOL_NAME = "mtls-file-v1";
    private static final int PROTOCOL_VERSION = 1;

    private final ObjectMapper objectMapper;
    private final Path storageDir;
    private final long maxTransferBytes;
    private final Map<String, TransferSession> sessions = new ConcurrentHashMap<>();

    public FileTransferPacketHandler(
            ObjectMapper objectMapper,
            @Value("${demo.file-transfer.storage-dir:${java.io.tmpdir}/mtls-demo-uploads}") String storageDir,
            @Value("${demo.file-transfer.max-bytes:67108864}") long maxTransferBytes) {
        this.objectMapper = objectMapper;
        this.storageDir = Paths.get(storageDir).toAbsolutePath().normalize();
        this.maxTransferBytes = maxTransferBytes;
    }

    @PostConstruct
    void initializeStorage() throws IOException {
        Files.createDirectories(storageDir);
        log.info("File transfer storage directory: {}", storageDir);
    }

    @PreDestroy
    void shutdown() {
        for (TransferSession session : sessions.values()) {
            session.abortQuietly();
        }
        sessions.clear();
    }

    public boolean tryHandle(PacketContext ctx) {
        byte[] payload = ctx.payload();
        if (!startsWithPrefix(payload)) {
            return false;
        }

        String transferId = "unknown";
        try {
            JsonNode root = parsePayload(payload);
            transferId = requireText(root, "transferId");
            String type = requireText(root, "type");

            switch (type) {
                case "start" -> handleStart(ctx, root, transferId);
                case "chunk" -> handleChunk(ctx, root, transferId);
                case "complete" -> handleComplete(ctx, transferId);
                case "cancel" -> handleCancel(ctx, transferId);
                default -> throw new IllegalArgumentException("unsupported file transfer message type: " + type);
            }
        } catch (Exception ex) {
            log.warn("File transfer handling failed for {}: {}", transferId, ex.getMessage());
            replyError(ctx, transferId, "file-transfer-error", ex.getMessage());
        }

        return true;
    }

    private void handleStart(PacketContext ctx, JsonNode root, String transferId) throws IOException {
        String fileName = sanitizeFileName(requireText(root, "fileName"));
        long totalBytes = requirePositiveLong(root, "totalBytes");
        int totalChunks = requirePositiveInt(root, "totalChunks");
        int chunkSizeBytes = requirePositiveInt(root, "chunkSizeBytes");

        if (totalBytes > maxTransferBytes) {
            throw new IllegalArgumentException(
                    "transfer exceeds backend limit: " + totalBytes + " bytes > " + maxTransferBytes + " bytes");
        }

        if (totalChunks == 1 && totalBytes > chunkSizeBytes) {
            throw new IllegalArgumentException("single-chunk transfer declared smaller than total bytes");
        }

        Path finalPath = storageDir.resolve(transferId + "__" + fileName);
        Path partPath = storageDir.resolve(transferId + "__" + fileName + ".part");
        TransferSession session = TransferSession.open(transferId, fileName, totalBytes, totalChunks, partPath, finalPath);

        TransferSession existing = sessions.putIfAbsent(transferId, session);
        if (existing != null) {
            session.abortQuietly();
            throw new IllegalStateException("transfer is already active: " + transferId);
        }

        log.info("Accepted file transfer {} from {} name={} bytes={} chunks={}",
                transferId, ctx.remoteAddress(), fileName, totalBytes, totalChunks);
    }

    private void handleChunk(PacketContext ctx, JsonNode root, String transferId) throws IOException {
        TransferSession session = requireSession(transferId);
        int chunkIndex = requireNonNegativeInt(root, "chunkIndex");
        int totalChunks = requirePositiveInt(root, "totalChunks");
        int chunkBytes = requirePositiveInt(root, "chunkBytes");
        String payloadBase64 = requireText(root, "payloadBase64");

        try {
            session.appendChunk(chunkIndex, totalChunks, chunkBytes, payloadBase64);
        } catch (Exception ex) {
            abortTransfer(transferId);
            throw ex;
        }

        log.debug("Accepted file transfer chunk {} {}/{} from {}",
                transferId, chunkIndex + 1, session.totalChunks(), ctx.remoteAddress());
    }

    private void handleComplete(PacketContext ctx, String transferId) throws IOException {
        TransferSession session = requireSession(transferId);
        try {
            CompletedTransfer completed = session.complete();
            sessions.remove(transferId, session);
            replyAck(ctx, transferId, completed);
            log.info("Completed file transfer {} from {} savedPath={} bytes={}",
                    transferId, ctx.remoteAddress(), completed.savedPath(), completed.receivedBytes());
        } catch (Exception ex) {
            abortTransfer(transferId);
            throw ex;
        }
    }

    private void handleCancel(PacketContext ctx, String transferId) {
        abortTransfer(transferId);
        replyCancelled(ctx, transferId);
        log.info("Cancelled file transfer {} from {}", transferId, ctx.remoteAddress());
    }

    private JsonNode parsePayload(byte[] payload) throws IOException {
        String json = new String(
                payload,
                COMMAND_PREFIX_BYTES.length,
                payload.length - COMMAND_PREFIX_BYTES.length,
                StandardCharsets.UTF_8);
        return objectMapper.readTree(json);
    }

    private boolean startsWithPrefix(byte[] payload) {
        if (payload.length < COMMAND_PREFIX_BYTES.length) {
            return false;
        }

        for (int index = 0; index < COMMAND_PREFIX_BYTES.length; index++) {
            if (payload[index] != COMMAND_PREFIX_BYTES[index]) {
                return false;
            }
        }
        return true;
    }

    private TransferSession requireSession(String transferId) {
        TransferSession session = sessions.get(transferId);
        if (session == null) {
            throw new IllegalStateException("transfer was not started or has already been closed: " + transferId);
        }
        return session;
    }

    private void abortTransfer(String transferId) {
        TransferSession removed = sessions.remove(transferId);
        if (removed != null) {
            removed.abortQuietly();
        }
    }

    private void replyAck(PacketContext ctx, String transferId, CompletedTransfer completed) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("type", "ack");
        payload.put("version", PROTOCOL_VERSION);
        payload.put("protocol", PROTOCOL_NAME);
        payload.put("transferId", transferId);
        payload.put("status", "completed");
        payload.put("fileName", completed.fileName());
        payload.put("savedPath", completed.savedPath().toString());
        payload.put("receivedBytes", completed.receivedBytes());
        payload.put("totalChunks", completed.totalChunks());
        payload.put("message", "Server saved the uploaded file.");
        reply(ctx, payload);
    }

    private void replyCancelled(PacketContext ctx, String transferId) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("type", "ack");
        payload.put("version", PROTOCOL_VERSION);
        payload.put("protocol", PROTOCOL_NAME);
        payload.put("transferId", transferId);
        payload.put("status", "cancelled");
        payload.put("message", "Server cancelled the file transfer.");
        reply(ctx, payload);
    }

    private void replyError(PacketContext ctx, String transferId, String code, String message) {
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("type", "error");
        payload.put("version", PROTOCOL_VERSION);
        payload.put("protocol", PROTOCOL_NAME);
        payload.put("transferId", transferId);
        payload.put("code", code);
        payload.put("message", message);
        reply(ctx, payload);
    }

    private void reply(PacketContext ctx, ObjectNode payload) {
        try {
            String json = COMMAND_PREFIX + objectMapper.writeValueAsString(payload);
            ctx.reply(json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            log.error("Failed to serialize file transfer reply: {}", ex.getMessage(), ex);
        }
    }

    private String requireText(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("missing or empty field: " + fieldName);
        }
        return value.asText();
    }

    private long requirePositiveLong(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.canConvertToLong()) {
            throw new IllegalArgumentException("missing numeric field: " + fieldName);
        }
        long result = value.asLong();
        if (result <= 0) {
            throw new IllegalArgumentException("field must be > 0: " + fieldName);
        }
        return result;
    }

    private int requirePositiveInt(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.canConvertToInt()) {
            throw new IllegalArgumentException("missing numeric field: " + fieldName);
        }
        int result = value.asInt();
        if (result <= 0) {
            throw new IllegalArgumentException("field must be > 0: " + fieldName);
        }
        return result;
    }

    private int requireNonNegativeInt(JsonNode root, String fieldName) {
        JsonNode value = root.get(fieldName);
        if (value == null || !value.canConvertToInt()) {
            throw new IllegalArgumentException("missing numeric field: " + fieldName);
        }
        int result = value.asInt();
        if (result < 0) {
            throw new IllegalArgumentException("field must be >= 0: " + fieldName);
        }
        return result;
    }

    private String sanitizeFileName(String fileName) {
        String baseName = Paths.get(fileName).getFileName().toString();
        String sanitized = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return sanitized.isBlank() ? "upload.bin" : sanitized;
    }

    private record CompletedTransfer(String fileName, Path savedPath, long receivedBytes, int totalChunks) {
    }

    private static final class TransferSession {
        private final String transferId;
        private final String fileName;
        private final long totalBytes;
        private final int totalChunks;
        private final Path partPath;
        private final Path finalPath;
        private final OutputStream outputStream;
        private long receivedBytes;
        private int nextChunkIndex;

        private TransferSession(
                String transferId,
                String fileName,
                long totalBytes,
                int totalChunks,
                Path partPath,
                Path finalPath,
                OutputStream outputStream) {
            this.transferId = transferId;
            this.fileName = fileName;
            this.totalBytes = totalBytes;
            this.totalChunks = totalChunks;
            this.partPath = partPath;
            this.finalPath = finalPath;
            this.outputStream = outputStream;
        }

        static TransferSession open(
                String transferId,
                String fileName,
                long totalBytes,
                int totalChunks,
                Path partPath,
                Path finalPath) throws IOException {
            Files.deleteIfExists(partPath);
            OutputStream outputStream = new BufferedOutputStream(Files.newOutputStream(
                    partPath,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE));
            return new TransferSession(transferId, fileName, totalBytes, totalChunks, partPath, finalPath, outputStream);
        }

        synchronized void appendChunk(int chunkIndex, int declaredTotalChunks, int chunkBytes, String payloadBase64) throws IOException {
            if (declaredTotalChunks != totalChunks) {
                throw new IllegalArgumentException("chunk total does not match session metadata");
            }
            if (chunkIndex != nextChunkIndex) {
                throw new IllegalArgumentException(
                        "chunk index mismatch for " + transferId + ": expected " + nextChunkIndex + ", got " + chunkIndex);
            }

            byte[] decodedBytes = Base64.getDecoder().decode(payloadBase64);
            if (decodedBytes.length != chunkBytes) {
                throw new IllegalArgumentException(
                        "decoded chunk size mismatch: declared " + chunkBytes + ", actual " + decodedBytes.length);
            }

            long nextReceivedBytes = receivedBytes + decodedBytes.length;
            if (nextReceivedBytes > totalBytes) {
                throw new IllegalArgumentException("received bytes exceed declared total bytes");
            }

            outputStream.write(decodedBytes);
            receivedBytes = nextReceivedBytes;
            nextChunkIndex += 1;
        }

        synchronized CompletedTransfer complete() throws IOException {
            if (nextChunkIndex != totalChunks) {
                throw new IllegalStateException(
                        "file transfer completed before all chunks arrived: " + nextChunkIndex + "/" + totalChunks);
            }
            if (receivedBytes != totalBytes) {
                throw new IllegalStateException(
                        "received byte count does not match declared size: " + receivedBytes + "/" + totalBytes);
            }

            outputStream.flush();
            outputStream.close();
            Files.move(partPath, finalPath, StandardCopyOption.REPLACE_EXISTING);
            return new CompletedTransfer(fileName, finalPath, receivedBytes, totalChunks);
        }

        synchronized void abortQuietly() {
            try {
                outputStream.close();
            } catch (IOException ignored) {
                // Ignore shutdown cleanup errors.
            }
            try {
                Files.deleteIfExists(partPath);
            } catch (IOException ignored) {
                // Ignore shutdown cleanup errors.
            }
        }

        int totalChunks() {
            return totalChunks;
        }
    }
}
