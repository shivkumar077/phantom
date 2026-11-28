package io.phantom.connector.discovery;

/**
 * Completion status of a discovery execution.
 */
public enum DiscoveryStatus {
    SUCCEEDED,
    PARTIAL,
    FAILED,
    CANCELLED,
    TIMED_OUT
}
