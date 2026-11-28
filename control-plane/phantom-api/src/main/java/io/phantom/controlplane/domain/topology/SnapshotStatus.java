package io.phantom.controlplane.domain.topology;

/**
 * Lifecycle state of a topology snapshot. Once FINALIZED, snapshots are immutable.
 */
public enum SnapshotStatus {
    PENDING,
    FINALIZED,
    SUPERSEDED
}
