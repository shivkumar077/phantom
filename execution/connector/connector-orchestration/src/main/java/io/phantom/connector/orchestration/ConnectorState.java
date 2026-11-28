package io.phantom.connector.orchestration;

/**
 * Explicit lifecycle states for the PHANTOM customer-side Java connector.
 */
public enum ConnectorState {
    UNREGISTERED,
    REGISTRATION_PENDING,
    AUTHENTICATED,
    CONNECTED,
    IDLE,
    JOB_RECEIVED,
    MANIFEST_VALIDATION,
    RUNNER_PROVISIONING,
    EXECUTING,
    RESULT_FILTERING,
    RESULT_UPLOADING,
    CLEANUP,
    DEGRADED,
    DISCONNECTED,
    REVOKED,
    QUARANTINED
}
