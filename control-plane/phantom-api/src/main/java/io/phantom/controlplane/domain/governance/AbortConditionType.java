package io.phantom.controlplane.domain.governance;

/**
 * Standard abort conditions required on governed chaos experiment execution contracts.
 */
public enum AbortConditionType {
    MAX_DURATION_EXCEEDED,
    PREDICTED_IMPACT_EXCEEDED,
    CRITICAL_APP_HEALTH_DEGRADED,
    CUSTOMER_CANCELLATION,
    ENVIRONMENT_POLICY_CHANGE,
    APPROVAL_REVOKED,
    CONNECTOR_DISCONNECTED,
    SAFETY_MONITOR_FAILURE
}
