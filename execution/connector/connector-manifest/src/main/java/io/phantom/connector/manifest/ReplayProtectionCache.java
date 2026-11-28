package io.phantom.connector.manifest;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks seen (jobId, nonce) pairs until manifest expiry to prevent replay attacks.
 */
public interface ReplayProtectionCache {

    boolean registerIfNew(UUID jobId, String nonce, Instant expiresAt);
}
