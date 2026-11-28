package io.phantom.execution.runnermanager.lifecycle;

/**
 * Explicit lifecycle states for an isolated execution Job.
 */
public enum RunnerState {
    REQUESTED,
    VALIDATING,
    PROVISIONING,
    PROVISIONED,
    RUNNING,
    COLLECTING_RESULTS,
    COMPLETED,
    FAILED,
    TIMED_OUT,
    CLEANUP_PENDING,
    CLEANED_UP,
    REJECTED
}
