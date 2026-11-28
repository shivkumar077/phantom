package io.phantom.controlplane.domain.topology;

/**
 * Supported external or manual sources for infrastructure observations.
 * Note: Enumerating a source type does not imply live connector integration is active.
 */
public enum ObservationSource {
    MANUAL,
    GITHUB,
    KUBERNETES,
    AWS,
    AZURE,
    GCP,
    OPEN_TELEMETRY,
    PROMETHEUS,
    OTHER
}
