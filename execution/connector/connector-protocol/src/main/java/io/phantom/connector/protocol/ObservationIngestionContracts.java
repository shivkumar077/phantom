package io.phantom.connector.protocol;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PCP v1 contracts for bounded, idempotent infrastructure observation batch ingestion.
 */
public final class ObservationIngestionContracts {

    private ObservationIngestionContracts() {
    }

    public record ObservationItem(
            String resourceIdentifier,
            String resourceType,
            String displayName,
            String provider,
            String region,
            String availabilityZone,
            String observedLifecycleState,
            Map<String, String> labels,
            Map<String, String> metadata,
            Instant observedAt,
            String sourceFingerprint,
            String provenance,
            BigDecimal confidence,
            UUID discoveryId
    ) {
    }

    public record IngestObservationsBatchRequest(
            PcpRequestMetadata metadata,
            UUID discoveryId,
            String idempotencyKey,
            String sourceType,
            String discoveryMode,
            List<ObservationItem> observations
    ) {
    }

    public record IngestObservationsBatchResponse(
            String protocolVersion,
            UUID batchId,
            UUID discoveryId,
            String idempotencyKey,
            boolean idempotentReplay,
            int acceptedCount,
            int deduplicatedCount,
            int rejectedCount,
            String diagnosticSummary,
            Instant processedAt
    ) {
    }
}
