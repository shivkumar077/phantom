package io.phantom.connector.telemetry;

import io.phantom.connector.protocol.HeartbeatContracts;
import io.phantom.connector.protocol.PcpRequestMetadata;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Builds PCP v1 heartbeat requests with connector identity, version, lifecycle state, and health.
 */
public final class HeartbeatPayloadBuilder {

    private final String connectorVersion;
    private final List<String> capabilities;

    public HeartbeatPayloadBuilder(String connectorVersion, List<String> capabilities) {
        this.connectorVersion = Objects.requireNonNull(connectorVersion, "connectorVersion must not be null");
        this.capabilities = List.copyOf(Objects.requireNonNull(capabilities, "capabilities must not be null"));
    }

    public HeartbeatContracts.HeartbeatRequest build(
            UUID connectorId,
            UUID tenantId,
            UUID environmentId,
            String lifecycleState,
            boolean healthy,
            String healthSummary,
            int activeJobs,
            String correlationId
    ) {
        PcpRequestMetadata metadata = PcpRequestMetadata.create(
                connectorId, tenantId, environmentId, correlationId);
        return new HeartbeatContracts.HeartbeatRequest(
                metadata,
                connectorVersion,
                lifecycleState,
                capabilities,
                healthy,
                healthSummary,
                activeJobs
        );
    }
}
