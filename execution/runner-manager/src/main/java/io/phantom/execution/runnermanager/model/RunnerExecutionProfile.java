package io.phantom.execution.runnermanager.model;

/**
 * Allowlisted execution profiles permitted by the runner manager.
 */
public enum RunnerExecutionProfile {
    JAVA_UNIT_TEST,
    JAVA_INTEGRATION_TEST,
    JAVA_PERFORMANCE_TEST,
    JAVA_COMPATIBILITY_TEST,
    JAVA_RESILIENCE_TEST,
    INFRASTRUCTURE_SIMULATION,
    INCIDENT_REPLAY
}
