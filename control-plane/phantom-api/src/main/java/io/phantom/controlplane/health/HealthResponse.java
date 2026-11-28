package io.phantom.controlplane.health;

import java.time.Instant;

/**
 * Response payload for the control-plane health endpoint.
 *
 * @param application application name
 * @param status      aggregated health status (e.g. UP, DOWN)
 * @param timestamp   UTC timestamp when the health check was evaluated
 */
public record HealthResponse(
        String application,
        String status,
        Instant timestamp
) {
}
