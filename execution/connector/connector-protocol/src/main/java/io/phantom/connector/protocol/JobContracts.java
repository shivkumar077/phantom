package io.phantom.connector.protocol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PCP v1 job lifecycle contracts (poll, ack, events, results, complete).
 */
public final class JobContracts {

    private JobContracts() {
    }

    public record PollJobsRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @Min(1) int maxJobs
    ) {
    }

    public record PollJobsResponse(
            String protocolVersion,
            List<String> signedManifestPayloads
    ) {
    }

    public record AckJobRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotNull UUID jobId,
            boolean accepted,
            String reason
    ) {
    }

    public record AckJobResponse(
            String protocolVersion,
            UUID jobId,
            boolean acknowledged
    ) {
    }

    public record JobEvent(
            @NotNull Instant timestamp,
            @NotBlank String eventType,
            @NotBlank String message
    ) {
    }

    public record JobEventsRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotNull UUID jobId,
            @NotNull List<@Valid JobEvent> events
    ) {
    }

    public record JobEventsResponse(
            String protocolVersion,
            UUID jobId,
            int acceptedCount
    ) {
    }

    public record SubmitResultsRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotNull UUID jobId,
            @NotBlank String outcome,
            @NotNull Map<String, Object> summaryMetrics
    ) {
    }

    public record SubmitResultsResponse(
            String protocolVersion,
            UUID jobId,
            boolean accepted
    ) {
    }

    public record CompleteJobRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotNull UUID jobId,
            @NotBlank String finalStatus,
            Instant completedAt
    ) {
    }

    public record CompleteJobResponse(
            String protocolVersion,
            UUID jobId,
            boolean closed
    ) {
    }
}
