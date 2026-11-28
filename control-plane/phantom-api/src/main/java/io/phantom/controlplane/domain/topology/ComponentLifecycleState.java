package io.phantom.controlplane.domain.topology;

/**
 * Operational lifecycle state of an infrastructure component or observed resource.
 */
public enum ComponentLifecycleState {
    ACTIVE,
    DEGRADED,
    INACTIVE,
    DECOMMISSIONED,
    STALE,
    MISSING,
    UNKNOWN
}
