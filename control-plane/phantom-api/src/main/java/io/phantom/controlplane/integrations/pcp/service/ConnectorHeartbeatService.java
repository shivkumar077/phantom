package io.phantom.controlplane.integrations.pcp.service;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Handles connector heartbeats, staleness-based status transitions, and bounded telemetry ingestion.
 */
@Service
public class ConnectorHeartbeatService {

    private final ConnectorRepository connectorRepository;
    private final PcpProperties properties;
    private final Clock clock;

    @Autowired
    public ConnectorHeartbeatService(
            ConnectorRepository connectorRepository,
            PcpProperties properties
    ) {
        this(connectorRepository, properties, Clock.systemUTC());
    }

    ConnectorHeartbeatService(
            ConnectorRepository connectorRepository,
            PcpProperties properties,
            Clock clock
    ) {
        this.connectorRepository = connectorRepository;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public PcpServerContracts.HeartbeatResponse recordHeartbeat(
            ConnectorPrincipal principal,
            PcpServerContracts.HeartbeatRequest request
    ) {
        Instant now = Instant.now(clock);
        Connector connector = connectorRepository.findById(principal.connectorId())
                .orElseThrow(() -> new IllegalArgumentException("Connector not found"));

        String capabilities = String.join(",", request.capabilities());
        connector.recordHeartbeat(
                request.connectorVersion(),
                request.metadata().protocolVersion(),
                capabilities,
                request.healthy(),
                now
        );
        connectorRepository.save(connector);

        return new PcpServerContracts.HeartbeatResponse(
                PcpServerContracts.VERSION,
                true,
                now,
                30
        );
    }

    @Transactional
    public ConnectorStatus evaluateStaleness(Connector connector) {
        if (connector.getStatus() == ConnectorStatus.REVOKED
                || connector.getStatus() == ConnectorStatus.QUARANTINED
                || connector.getStatus() == ConnectorStatus.PENDING_ENROLLMENT) {
            return connector.getStatus();
        }
        Instant last = connector.getLastHeartbeatAt();
        if (last == null) {
            return connector.getStatus();
        }
        Duration elapsed = Duration.between(last, Instant.now(clock));
        if (elapsed.compareTo(properties.heartbeatDisconnectedThreshold()) >= 0) {
            connector.updateStatus(ConnectorStatus.DISCONNECTED);
        } else if (elapsed.compareTo(properties.heartbeatDegradedThreshold()) >= 0) {
            connector.updateStatus(ConnectorStatus.DEGRADED);
        }
        return connector.getStatus();
    }

    public PcpServerContracts.TelemetryBatchResponse ingestTelemetry(
            ConnectorPrincipal principal,
            PcpServerContracts.TelemetryBatchRequest request
    ) {
        if (request.samples().size() > properties.maxTelemetryBatchSize()) {
            throw new IllegalArgumentException(
                    "Telemetry batch exceeds maximum size of " + properties.maxTelemetryBatchSize());
        }
        return new PcpServerContracts.TelemetryBatchResponse(
                PcpServerContracts.VERSION,
                request.samples().size()
        );
    }
}
