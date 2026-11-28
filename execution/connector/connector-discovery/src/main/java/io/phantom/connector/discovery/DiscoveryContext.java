package io.phantom.connector.discovery;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Scoped, read-only execution context for a single infrastructure discovery run.
 * Local configuration remains strictly inside the customer perimeter.
 */
public final class DiscoveryContext {

    private final UUID tenantId;
    private final UUID projectId;
    private final UUID environmentId;
    private final UUID discoveryId;
    private final UUID connectorId;
    private final DiscoverySource sourceType;
    private final DiscoveryMode mode;
    private final Instant deadline;
    private final Map<String, String> localConfiguration;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    public DiscoveryContext(
            UUID tenantId,
            UUID projectId,
            UUID environmentId,
            UUID discoveryId,
            UUID connectorId,
            DiscoverySource sourceType,
            DiscoveryMode mode,
            Instant deadline,
            Map<String, String> localConfiguration
    ) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId must not be null");
        this.projectId = Objects.requireNonNull(projectId, "projectId must not be null");
        this.environmentId = Objects.requireNonNull(environmentId, "environmentId must not be null");
        this.discoveryId = Objects.requireNonNull(discoveryId, "discoveryId must not be null");
        this.connectorId = Objects.requireNonNull(connectorId, "connectorId must not be null");
        this.sourceType = Objects.requireNonNull(sourceType, "sourceType must not be null");
        this.mode = Objects.requireNonNull(mode, "mode must not be null");
        this.deadline = Objects.requireNonNull(deadline, "deadline must not be null");
        this.localConfiguration = localConfiguration == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(Map.copyOf(localConfiguration));
    }

    public UUID tenantId() {
        return tenantId;
    }

    public UUID projectId() {
        return projectId;
    }

    public UUID environmentId() {
        return environmentId;
    }

    public UUID discoveryId() {
        return discoveryId;
    }

    public UUID connectorId() {
        return connectorId;
    }

    public DiscoverySource sourceType() {
        return sourceType;
    }

    public DiscoveryMode mode() {
        return mode;
    }

    public Instant deadline() {
        return deadline;
    }

    public Map<String, String> localConfiguration() {
        return localConfiguration;
    }

    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public boolean isExpired(Instant now) {
        return now.isAfter(deadline);
    }

    public void checkActive(Instant now) {
        if (isCancelled()) {
            throw new DiscoveryCancelledException("Discovery " + discoveryId + " was cancelled");
        }
        if (isExpired(now)) {
            throw new DiscoveryTimeoutException("Discovery " + discoveryId + " exceeded deadline " + deadline);
        }
    }

    public static class DiscoveryCancelledException extends RuntimeException {
        public DiscoveryCancelledException(String message) {
            super(message);
        }
    }

    public static class DiscoveryTimeoutException extends RuntimeException {
        public DiscoveryTimeoutException(String message) {
            super(message);
        }
    }
}
