package io.phantom.connector.manifest;

/**
 * Allowlisted execution profile categories permitted by the PHANTOM connector.
 */
public enum ExecutionProfile {
    JAVA_UNIT_TEST,
    JAVA_INTEGRATION_TEST,
    JAVA_PERFORMANCE_TEST,
    JAVA_COMPATIBILITY_TEST,
    JAVA_RESILIENCE_TEST,
    INFRASTRUCTURE_SIMULATION,
    INCIDENT_REPLAY
}
