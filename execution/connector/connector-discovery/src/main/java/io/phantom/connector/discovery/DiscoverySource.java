package io.phantom.connector.discovery;

/**
 * Supported infrastructure discovery source contracts.
 * Defining a source contract does not imply a live adapter is implemented in this milestone.
 */
public enum DiscoverySource {
    KUBERNETES,
    AWS,
    AZURE,
    GCP,
    PROMETHEUS,
    OPEN_TELEMETRY,
    MANUAL
}
