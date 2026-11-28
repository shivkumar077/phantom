package io.phantom.connector.telemetry;

import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.ControlPlaneClientException;
import io.phantom.connector.protocol.HeartbeatContracts;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Coordinates periodic outbound heartbeats to the PHANTOM control plane.
 * Never claims authenticated status merely because an HTTP server responded.
 */
public final class HeartbeatScheduler {

    private final ControlPlaneClient controlPlaneClient;
    private final Duration interval;

    public HeartbeatScheduler(ControlPlaneClient controlPlaneClient, Duration interval) {
        this.controlPlaneClient = Objects.requireNonNull(controlPlaneClient);
        this.interval = Objects.requireNonNull(interval);
        if (interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("Heartbeat interval must be positive");
        }
    }

    public Duration getInterval() {
        return interval;
    }

    public Optional<HeartbeatContracts.HeartbeatResponse> sendOnce(
            Supplier<HeartbeatContracts.HeartbeatRequest> requestSupplier
    ) {
        try {
            HeartbeatContracts.HeartbeatResponse response =
                    controlPlaneClient.sendHeartbeat(requestSupplier.get());
            return Optional.ofNullable(response);
        } catch (ControlPlaneClientException ex) {
            return Optional.empty();
        }
    }
}
