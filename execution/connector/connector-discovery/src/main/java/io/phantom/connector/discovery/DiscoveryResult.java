package io.phantom.connector.discovery;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Normalized outcome of a discovery execution, containing only sanitized diagnostics and observations.
 */
public record DiscoveryResult(
        UUID discoveryId,
        DiscoverySource source,
        Instant startedAt,
        Instant completedAt,
        int observationCount,
        int errorCount,
        DiscoveryStatus status,
        List<NormalizedObservation> observations,
        String sanitizedDiagnosticSummary
) {
    public DiscoveryResult {
        Objects.requireNonNull(discoveryId, "discoveryId must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        Objects.requireNonNull(status, "status must not be null");
        observations = observations == null ? List.of() : List.copyOf(observations);
        sanitizedDiagnosticSummary = ObservationMetadataFilter.sanitizeDiagnostic(sanitizedDiagnosticSummary);
    }
}
