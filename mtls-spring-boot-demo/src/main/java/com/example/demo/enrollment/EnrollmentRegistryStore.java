package com.example.demo.enrollment;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class EnrollmentRegistryStore {

    private final Path registryFile;
    private final ObjectMapper objectMapper;
    private final Object lock = new Object();

    public EnrollmentRegistryStore(EnrollmentProperties properties, ObjectMapper objectMapper) {
        this.registryFile = Path.of(properties.getRegistryFile());
        this.objectMapper = objectMapper;
    }

    public Optional<EnrollmentRecord> findByEnrollmentId(String enrollmentId) {
        synchronized (lock) {
            return loadSnapshot().records().stream()
                    .filter(record -> enrollmentId.equals(record.enrollmentId()))
                    .findFirst();
        }
    }

    public Optional<EnrollmentRecord> findByClientAndDevice(String clientId, String deviceInstanceId) {
        synchronized (lock) {
            return loadSnapshot().records().stream()
                    .filter(record -> clientId.equals(record.clientId()) && deviceInstanceId.equals(record.deviceInstanceId()))
                    .findFirst();
        }
    }

    public EnrollmentRecord save(EnrollmentRecord record) {
        synchronized (lock) {
            Snapshot snapshot = loadSnapshot();
            List<EnrollmentRecord> records = new ArrayList<>(snapshot.records());
            records.removeIf(existing -> existing.enrollmentId().equals(record.enrollmentId()));
            records.add(record);
            saveSnapshot(new Snapshot(records));
            return record;
        }
    }

    private Snapshot loadSnapshot() {
        if (!Files.exists(registryFile)) {
            return new Snapshot(List.of());
        }

        try {
            if (Files.size(registryFile) == 0L) {
                return new Snapshot(List.of());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("failed to inspect enrollment registry: " + registryFile, ex);
        }

        try {
            return objectMapper.readValue(registryFile.toFile(), Snapshot.class);
        } catch (IOException ex) {
            throw new IllegalStateException("failed to read enrollment registry: " + registryFile, ex);
        }
    }

    private void saveSnapshot(Snapshot snapshot) {
        try {
            Path parent = registryFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(registryFile.toFile(), snapshot);
        } catch (IOException ex) {
            throw new IllegalStateException("failed to write enrollment registry: " + registryFile, ex);
        }
    }

    private record Snapshot(List<EnrollmentRecord> records) {
        private Snapshot {
            records = records == null ? List.of() : List.copyOf(records);
        }
    }
}
