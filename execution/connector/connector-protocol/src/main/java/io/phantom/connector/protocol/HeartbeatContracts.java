package io.phantom.connector.protocol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

/**
 * PCP v1 heartbeat contracts (POST /pcp/v1/heartbeat).
 */
public final class HeartbeatContracts {

    private HeartbeatContracts() {
    }

    public record HeartbeatRequest(
            @NotNull @Valid PcpRequestMetadata metadata,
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
}
