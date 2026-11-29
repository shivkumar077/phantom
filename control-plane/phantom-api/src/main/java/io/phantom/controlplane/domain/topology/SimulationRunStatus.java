package io.phantom.controlplane.domain.topology;

/**
 * Durable lifecycle states for a reliability simulation run.
 */
public enum SimulationRunStatus {
    QUEUED,
    VALIDATING,
    RUNNING,
    COMPLETED,
    PARTIAL,
    FAILED,
    CANCELLED;

    public boolean isTerminal() {
        return this == COMPLETED || this == PARTIAL || this == FAILED || this == CANCELLED;
    }
}
