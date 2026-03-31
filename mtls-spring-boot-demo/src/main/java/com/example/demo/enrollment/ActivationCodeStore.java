package com.example.demo.enrollment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

@Component
public class ActivationCodeStore {

    private final Path storeFile;
    private final ObjectMapper objectMapper;
    private final Object lock = new Object();

    public ActivationCodeStore(EnrollmentProperties properties, ObjectMapper objectMapper) {
        this.storeFile = Path.of(properties.getActivationCodeStoreFile());
        this.objectMapper = objectMapper;
    }

    public Optional<ActivationCodeRecord> findFirst(Predicate<ActivationCodeRecord> predicate) {
        synchronized (lock) {
            return loadSnapshot().records().stream().filter(predicate).findFirst();
        }
    }

    public ActivationCodeRecord save(ActivationCodeRecord record) {
        synchronized (lock) {
            Snapshot snapshot = loadSnapshot();
            List<ActivationCodeRecord> records = new ArrayList<>(snapshot.records());
            records.removeIf(existing ->
                    existing.activationCodeHash().equals(record.activationCodeHash()) &&
                    equalsNullable(existing.clientId(), record.clientId()) &&
                    equalsNullable(existing.deviceInstanceId(), record.deviceInstanceId()));
            records.add(record);
            saveSnapshot(new Snapshot(records));
            return record;
        }
    }

    public Optional<ActivationCodeRecord> consumeFirst(Predicate<ActivationCodeRecord> predicate, String consumedAt) {
        synchronized (lock) {
            Snapshot snapshot = loadSnapshot();
            List<ActivationCodeRecord> records = new ArrayList<>(snapshot.records());
            for (int index = 0; index < records.size(); ++index) {
                ActivationCodeRecord record = records.get(index);
                if (!predicate.test(record)) {
                    continue;
                }

                ActivationCodeRecord consumedRecord = new ActivationCodeRecord(
                        record.activationCodeHash(),
                        record.clientId(),
                        record.deviceInstanceId(),
                        record.issuedAt(),
                        record.expiresAt(),
                        consumedAt);
                records.set(index, consumedRecord);
                saveSnapshot(new Snapshot(records));
                return Optional.of(consumedRecord);
            }

            return Optional.empty();
        }
    }

    private Snapshot loadSnapshot() {
        if (!Files.exists(storeFile)) {
            return new Snapshot(List.of());
        }

        try {
            if (Files.size(storeFile) == 0L) {
                return new Snapshot(List.of());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("failed to inspect activation code store: " + storeFile, ex);
        }

        try {
            return objectMapper.readValue(storeFile.toFile(), Snapshot.class);
        } catch (IOException ex) {
            throw new IllegalStateException("failed to read activation code store: " + storeFile, ex);
        }
    }

    private void saveSnapshot(Snapshot snapshot) {
        try {
            Path parent = storeFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(storeFile.toFile(), snapshot);
        } catch (IOException ex) {
            throw new IllegalStateException("failed to write activation code store: " + storeFile, ex);
        }
    }

    private boolean equalsNullable(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }

    private record Snapshot(List<ActivationCodeRecord> records) {
        private Snapshot {
            records = records == null ? List.of() : List.copyOf(records);
        }
    }
}
