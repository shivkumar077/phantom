package io.phantom.connector.experiment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.phantom.connector.manifest.ReplayProtectionCache;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable file-backed {@link ReplayProtectionCache} ensuring contract/manifest nonces
 * remain rejected across coordinator process restarts until expiry.
 */
public final class FileBackedReplayProtectionCache implements ReplayProtectionCache {

    public static final class PersistedNonces {
        public Map<String, Instant> seen = new LinkedHashMap<>();
    }

    private final Path cacheFile;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final Map<String, Instant> seenNonces = new LinkedHashMap<>();

    public FileBackedReplayProtectionCache(Path cacheFile, Clock clock) {
        this.cacheFile = Objects.requireNonNull(cacheFile, "cacheFile must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        loadFromDisk();
    }

    @Override
    public synchronized boolean registerIfNew(UUID id, String nonce, Instant expiresAt) {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(nonce, "nonce must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");

        Instant now = Instant.now(clock);
        seenNonces.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));

        String key = id + ":" + nonce;
        if (seenNonces.containsKey(key)) {
            return false;
        }
        seenNonces.put(key, expiresAt);
        flushToDisk();
        return true;
    }

    private void loadFromDisk() {
        if (!Files.exists(cacheFile)) {
            return;
        }
        try {
            PersistedNonces loaded = objectMapper.readValue(cacheFile.toFile(), PersistedNonces.class);
            if (loaded.seen != null) {
                Instant now = Instant.now(clock);
                loaded.seen.forEach((k, exp) -> {
                    if (exp != null && exp.isAfter(now)) {
                        seenNonces.put(k, exp);
                    }
                });
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load replay protection cache from " + cacheFile, ex);
        }
    }

    private void flushToDisk() {
        try {
            Path parent = cacheFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            PersistedNonces snapshot = new PersistedNonces();
            snapshot.seen = new LinkedHashMap<>(seenNonces);
            Path tmp = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
            objectMapper.writeValue(tmp.toFile(), snapshot);
            try {
                Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist replay protection cache to " + cacheFile, ex);
        }
    }
}
