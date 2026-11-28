package io.phantom.controlplane.domain.topology;

/**
 * Durable lifecycle states for a topology reconciliation run.
 */
public enum ReconciliationRunStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    PARTIAL,
    FAILED,
    CANCELLED
}
