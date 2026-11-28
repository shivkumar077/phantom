package io.phantom.execution.checkout.transfer;

import java.time.Instant;
import java.util.Objects;

/**
 * Short-lived, single-use authorization token for workspace transfer.
 * Overrides {@link #toString()} to prevent credential leakage.
 */
public record WorkspaceTransferToken(
        String rawToken,
        Instant expiresAt
) {
    public WorkspaceTransferToken {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("rawToken must not be blank");
        }
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    @Override
    public String toString() {
        return "WorkspaceTransferToken[token=[REDACTED], expiresAt=" + expiresAt + "]";
    }
}
