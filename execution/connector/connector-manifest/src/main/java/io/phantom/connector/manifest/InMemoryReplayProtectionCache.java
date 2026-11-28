package io.phantom.connector.manifest;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory replay protection cache keyed by (jobId, nonce).
 */
public final class InMemoryReplayProtectionCache implements ReplayProtectionCache {

    private final Map<String, Instant> seen = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryReplayProtectionCache() {
        this(Clock.systemUTC());
    }

    public InMemoryReplayProtectionCache(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public boolean registerIfNew(UUID jobId, String nonce, Instant expiresAt) {
        Instant now = Instant.now(clock);
        seen.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
        String key = jobId + ":" + nonce;
        return seen.putIfAbsent(key, expiresAt) == null;
    }
}
