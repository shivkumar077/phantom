package io.phantom.connector.protocol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * PCP v1 telemetry batch contracts (POST /pcp/v1/telemetry/batch).
 */
public final class TelemetryContracts {

    private TelemetryContracts() {
    }

    public record TelemetrySample(
            @NotNull Instant timestamp,
            @NotBlank String metricName,
            double value,
            Map<String, String> tags
    ) {
    }

    public record TelemetryBatchRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
            @NotNull List<@Valid TelemetrySample> samples
    ) {
    }

    public record TelemetryBatchResponse(
            String protocolVersion,
            int acceptedCount
    ) {
    }
}
