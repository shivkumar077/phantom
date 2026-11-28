package io.phantom.controlplane.domain.connector;

/**
 * Registered status of a customer-side PHANTOM connector.
 */
public enum ConnectorStatus {
    PENDING_ENROLLMENT,
    ACTIVE,
    DEGRADED,
    DISCONNECTED,
    REVOKED,
    QUARANTINED
}
