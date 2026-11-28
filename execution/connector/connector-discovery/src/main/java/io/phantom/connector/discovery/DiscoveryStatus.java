package io.phantom.connector.discovery;

/**
 * Completion status of a discovery execution.
 */
public enum DiscoveryStatus {
    COMPLETE,
    PARTIAL,
    FAILED,
    CANCELLED,
    TIMED_OUT
}
