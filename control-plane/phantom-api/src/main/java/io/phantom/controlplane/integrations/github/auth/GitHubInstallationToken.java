package io.phantom.controlplane.integrations.github.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Short-lived GitHub App installation access token.
 * Deliberately overrides {@link #toString()} to prevent accidental token logging.
 */
public record GitHubInstallationToken(
        String token,
        Instant expiresAt
) {
    public GitHubInstallationToken {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token must not be blank");
        }
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    public boolean isExpiredOrExpiring(Instant now, Duration skew) {
        return !expiresAt.isAfter(now.plus(skew));
    }

    @Override
    public String toString() {
        return "GitHubInstallationToken[token=[REDACTED], expiresAt=" + expiresAt + "]";
    }
}
