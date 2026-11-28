package io.phantom.controlplane.integrations.pcp.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Control-plane DTOs for PCP v1, aligned with connector-protocol contracts.
 */
public final class PcpServerContracts {

    public static final String VERSION = "pcp/v1";

    private PcpServerContracts() {
    }

    public record RequestMetadata(
            @NotBlank String protocolVersion,
            @NotNull UUID requestId,
            @NotNull UUID connectorId,
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotNull Instant timestamp,
            @NotBlank String correlationId
    ) {
    }

    public record ErrorResponse(
            String protocolVersion,
            String errorCode,
            String message,
            UUID requestId,
            String correlationId,
            Instant timestamp,
            boolean retryable
    ) {
    }

    public record EnrollRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotBlank String enrollmentToken,
            @NotBlank String keyAlgorithm,
            @NotBlank String publicKeyBase64,
            @NotBlank String connectorVersion
    ) {
    }

    public record EnrollResponse(
            String protocolVersion,
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String certificateChainPem,
            Instant certificateExpiresAt,
            String controlPlaneKeyId,
            String controlPlanePublicKeyBase64
    ) {
    }

    public record HeartbeatRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotBlank String connectorVersion,
            @NotBlank String lifecycleState,
            @NotNull List<String> capabilities,
            boolean healthy,
            String healthSummary,
            int activeJobs
    ) {
    }

    public record HeartbeatResponse(
            String protocolVersion,
            boolean acknowledged,
            Instant serverTimestamp,
            int recommendedPollIntervalSeconds
    ) {
    }

    public record PollJobsRequest(
            @NotNull @Valid RequestMetadata metadata,
            @Min(1) int maxJobs
    ) {
    }

    public record PollJobsResponse(
            String protocolVersion,
            List<String> signedManifestPayloads
    ) {
    }

    public record AckJobRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID jobId,
            boolean accepted,
            String reason,
            Long fencingToken
    ) {
    }

    public record AckJobResponse(
            String protocolVersion,
            UUID jobId,
            boolean acknowledged
    ) {
    }

    public record JobEventDto(
            @NotNull Instant timestamp,
            @NotBlank String eventType,
            @NotBlank String message
    ) {
    }

    public record JobEventsRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID jobId,
            @NotNull List<@Valid JobEventDto> events,
            Long fencingToken
    ) {
    }

    public record JobEventsResponse(
            String protocolVersion,
            UUID jobId,
            int acceptedCount
    ) {
    }

    public record SubmitResultsRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID jobId,
            @NotBlank String outcome,
            @NotNull Map<String, Object> summaryMetrics,
            Integer exitCode,
            Instant startedAt,
            Instant finishedAt,
            String failureCategory,
            Long fencingToken,
            String commitSha
    ) {
    }

    public record SubmitResultsResponse(
            String protocolVersion,
            UUID jobId,
            boolean accepted
    ) {
    }

    public record CompleteJobRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID jobId,
            @NotBlank String finalStatus,
            Instant completedAt,
            Long fencingToken
    ) {
    }

    public record CompleteJobResponse(
            String protocolVersion,
            UUID jobId,
            boolean closed
    ) {
    }

    public record TelemetrySampleDto(
            @NotNull Instant timestamp,
            @NotBlank String metricName,
            double value,
            Map<String, String> tags
    ) {
    }

    public record TelemetryBatchRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull List<@Valid TelemetrySampleDto> samples
    ) {
    }

    public record TelemetryBatchResponse(
            String protocolVersion,
            int acceptedCount
    ) {
    }

    public record RenewCertificateRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotBlank String currentCertificateThumbprint,
            @NotBlank String publicKeyBase64
    ) {
    }

    public record RenewCertificateResponse(
            String protocolVersion,
            String certificateChainPem,
            Instant expiresAt
    ) {
    }

    public record CheckoutTokenRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID jobId,
            Long fencingToken
    ) {
    }

    public record CheckoutTokenResponse(
            String protocolVersion,
            UUID jobId,
            String repositoryUrl,
            String commitSha,
            String token,
            Instant expiresAt
    ) {
        @Override
        public String toString() {
            return "CheckoutTokenResponse[jobId=" + jobId + ", commitSha=" + commitSha
                    + ", token=[REDACTED], expiresAt=" + expiresAt + "]";
        }
    }

    public record ObservationItemDto(
            @NotBlank String resourceIdentifier,
            @NotBlank String resourceType,
            String displayName,
            String provider,
            String region,
            String availabilityZone,
            @NotBlank String observedLifecycleState,
            Map<String, String> labels,
            Map<String, String> metadata,
            @NotNull Instant observedAt,
            String sourceFingerprint,
            String provenance,
            @NotNull java.math.BigDecimal confidence,
            UUID discoveryId
    ) {
    }

    public record IngestObservationsBatchRequest(
            @NotNull @Valid RequestMetadata metadata,
            @NotNull UUID discoveryId,
            @NotBlank String idempotencyKey,
            @NotBlank String sourceType,
            @NotBlank String discoveryMode,
            @NotNull @Valid List<ObservationItemDto> observations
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
