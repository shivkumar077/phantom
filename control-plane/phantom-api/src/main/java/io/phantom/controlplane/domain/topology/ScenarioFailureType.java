package io.phantom.controlplane.domain.topology;

/**
 * Supported hypothetical failure types for non-destructive reliability scenario simulation.
 */
public enum ScenarioFailureType {
    POD_FAILURE,
    NODE_FAILURE,
    DATABASE_UNAVAILABLE,
    SERVICE_UNAVAILABLE,
    NETWORK_PARTITION,
    INCREASED_LATENCY,
    STORAGE_UNAVAILABLE
}
