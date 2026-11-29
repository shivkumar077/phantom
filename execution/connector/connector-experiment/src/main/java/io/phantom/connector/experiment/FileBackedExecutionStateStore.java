package io.phantom.connector.experiment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Atomic file-backed durable state store enabling crash/restart recovery without losing
 * in-flight execution records, duplicate contract tracking, or fencing tokens.
 */
public final class FileBackedExecutionStateStore implements ExecutionStateStore {

    public static final class PersistedState {
        public long fencingSequence;
        public List<ExperimentExecutionRecord> records = new ArrayList<>();
    }

    private final Path stateFile;
    private final ObjectMapper objectMapper;
    private final Map<UUID, ExperimentExecutionRecord> byExecutionId = new LinkedHashMap<>();
    private final Map<UUID, UUID> executionByContractId = new LinkedHashMap<>();
    private final AtomicLong fencingSequence = new AtomicLong(0);

    public FileBackedExecutionStateStore(Path stateFile) {
        this.stateFile = stateFile;
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        loadFromDisk();
    }

    @Override
    public synchronized void save(ExperimentExecutionRecord record) {
        byExecutionId.put(record.getExecutionId(), record);
        executionByContractId.put(record.getContractId(), record.getExecutionId());
        flushToDisk();
    }

    @Override
    public synchronized Optional<ExperimentExecutionRecord> findByExecutionId(UUID executionId) {
        return Optional.ofNullable(byExecutionId.get(executionId));
    }

    @Override
    public synchronized Optional<ExperimentExecutionRecord> findByContractId(UUID contractId) {
        UUID execId = executionByContractId.get(contractId);
        return execId == null ? Optional.empty() : Optional.ofNullable(byExecutionId.get(execId));
    }

    @Override
    public synchronized List<ExperimentExecutionRecord> findAll() {
        return List.copyOf(byExecutionId.values());
    }

    @Override
    public synchronized long nextFencingToken() {
        long token = fencingSequence.incrementAndGet();
        flushToDisk();
        return token;
    }

    private void loadFromDisk() {
        if (stateFile == null || !Files.exists(stateFile)) {
            return;
        }
        try {
            PersistedState loaded = objectMapper.readValue(stateFile.toFile(), PersistedState.class);
            this.fencingSequence.set(loaded.fencingSequence);
            for (ExperimentExecutionRecord rec : loaded.records) {
                byExecutionId.put(rec.getExecutionId(), rec);
                executionByContractId.put(rec.getContractId(), rec.getExecutionId());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load durable execution state from " + stateFile, ex);
        }
    }

    private void flushToDisk() {
        if (stateFile == null) {
            return;
        }
        try {
            Path parent = stateFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            PersistedState snapshot = new PersistedState();
            snapshot.fencingSequence = fencingSequence.get();
            snapshot.records = new ArrayList<>(byExecutionId.values());

            Path tmp = stateFile.resolveSibling(stateFile.getFileName() + ".tmp");
            objectMapper.writeValue(tmp.toFile(), snapshot);
            try {
                Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, stateFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist durable execution state to " + stateFile, ex);
        }
    }
}
