package io.phantom.execution.checkout;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * Short-lived, repository-scoped checkout credential.
 * Overrides {@link #toString()} to prevent token leakage and implements {@link AutoCloseable}
 * to wipe secret material immediately after checkout.
 */
public final class ScopedCheckoutCredential implements AutoCloseable {

    private final char[] token;
    private final Instant expiresAt;
    private volatile boolean cleared;

    public ScopedCheckoutCredential(String token, Instant expiresAt) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must not be blank");
        }
        this.token = token.toCharArray();
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    public char[] tokenChars() {
        if (cleared) {
            throw new IllegalStateException("Checkout credential has already been cleared");
        }
        return token;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public boolean isCleared() {
        return cleared;
    }

    @Override
    public void close() {
        Arrays.fill(token, '\0');
        cleared = true;
    }

    @Override
    public String toString() {
        return "ScopedCheckoutCredential[token=[REDACTED], expiresAt=" + expiresAt + ", cleared=" + cleared + "]";
    }

    public interface Provider {
        ScopedCheckoutCredential obtainForJob(UUID jobId, String repositoryHttpsUrl);
    }
}
