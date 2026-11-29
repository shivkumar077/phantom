package io.phantom.connector.experiment;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionState;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Durable execution record with strict finite-state transitions, lease tracking, and fencing token.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class ExperimentExecutionRecord {

    private static final Map<ExperimentExecutionState, Set<ExperimentExecutionState>> ALLOWED_TRANSITIONS;

    static {
        EnumMap<ExperimentExecutionState, Set<ExperimentExecutionState>> m =
                new EnumMap<>(ExperimentExecutionState.class);
        m.put(ExperimentExecutionState.AUTHORIZED, EnumSet.of(
                ExperimentExecutionState.VALIDATING,
                ExperimentExecutionState.REJECTED,
                ExperimentExecutionState.CANCEL_REQUESTED
        ));
        m.put(ExperimentExecutionState.VALIDATING, EnumSet.of(
                ExperimentExecutionState.POLICY_CHECK,
                ExperimentExecutionState.REJECTED,
                ExperimentExecutionState.FAILED,
                ExperimentExecutionState.CANCEL_REQUESTED
        ));
        m.put(ExperimentExecutionState.POLICY_CHECK, EnumSet.of(
                ExperimentExecutionState.QUEUED,
                ExperimentExecutionState.REJECTED,
                ExperimentExecutionState.CANCEL_REQUESTED
        ));
        m.put(ExperimentExecutionState.QUEUED, EnumSet.of(
                ExperimentExecutionState.PROVISIONING,
                ExperimentExecutionState.CANCEL_REQUESTED,
                ExperimentExecutionState.TIMED_OUT,
                ExperimentExecutionState.FAILED
        ));
        m.put(ExperimentExecutionState.PROVISIONING, EnumSet.of(
                ExperimentExecutionState.READY,
                ExperimentExecutionState.FAILED,
                ExperimentExecutionState.TIMED_OUT,
                ExperimentExecutionState.CANCEL_REQUESTED,
                ExperimentExecutionState.CLEANING_UP
        ));
        m.put(ExperimentExecutionState.READY, EnumSet.of(
                ExperimentExecutionState.EXECUTING,
                ExperimentExecutionState.CANCEL_REQUESTED,
                ExperimentExecutionState.TIMED_OUT,
                ExperimentExecutionState.CLEANING_UP
        ));
        m.put(ExperimentExecutionState.EXECUTING, EnumSet.of(
                ExperimentExecutionState.COLLECTING_RESULTS,
                ExperimentExecutionState.FAILED,
                ExperimentExecutionState.TIMED_OUT,
                ExperimentExecutionState.CANCEL_REQUESTED,
                ExperimentExecutionState.CLEANING_UP
        ));
        m.put(ExperimentExecutionState.COLLECTING_RESULTS, EnumSet.of(
                ExperimentExecutionState.CLEANING_UP,
                ExperimentExecutionState.FAILED,
                ExperimentExecutionState.TIMED_OUT
        ));
        m.put(ExperimentExecutionState.CANCEL_REQUESTED, EnumSet.of(
                ExperimentExecutionState.CLEANING_UP,
                ExperimentExecutionState.CANCELLED,
                ExperimentExecutionState.CLEANUP_FAILED,
                ExperimentExecutionState.QUARANTINED
        ));
        m.put(ExperimentExecutionState.TIMED_OUT, EnumSet.of(
                ExperimentExecutionState.CLEANING_UP,
                ExperimentExecutionState.CLEANUP_FAILED,
                ExperimentExecutionState.QUARANTINED
        ));
        m.put(ExperimentExecutionState.CLEANING_UP, EnumSet.of(
                ExperimentExecutionState.COMPLETED,
                ExperimentExecutionState.CANCELLED,
                ExperimentExecutionState.TIMED_OUT,
                ExperimentExecutionState.FAILED,
                ExperimentExecutionState.CLEANUP_FAILED,
                ExperimentExecutionState.QUARANTINED
        ));
        m.put(ExperimentExecutionState.CLEANUP_FAILED, EnumSet.of(
                ExperimentExecutionState.QUARANTINED
        ));
        m.put(ExperimentExecutionState.COMPLETED, EnumSet.noneOf(ExperimentExecutionState.class));
        m.put(ExperimentExecutionState.REJECTED, EnumSet.noneOf(ExperimentExecutionState.class));
        m.put(ExperimentExecutionState.FAILED, EnumSet.of(ExperimentExecutionState.CLEANING_UP));
        m.put(ExperimentExecutionState.CANCELLED, EnumSet.noneOf(ExperimentExecutionState.class));
        m.put(ExperimentExecutionState.QUARANTINED, EnumSet.noneOf(ExperimentExecutionState.class));
        ALLOWED_TRANSITIONS = Map.copyOf(m);
    }

    private UUID executionId;
    private UUID contractId;
    private UUID tenantId;
    private UUID environmentId;
    private UUID experimentId;
    private long experimentVersion;
    private ExperimentExecutionProfile executionProfile;
    private String scenarioType;
    private long fencingToken;
    private int attemptNumber;
    private ExperimentExecutionState state;
    private String workloadHandle;
    private Instant leaseExpiresAt;
    private Instant deadlineAt;
    private boolean cleanupConfirmed;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;

    public ExperimentExecutionRecord() {
    }

    public ExperimentExecutionRecord(
            UUID executionId,
            UUID contractId,
            UUID tenantId,
            UUID environmentId,
            UUID experimentId,
            long experimentVersion,
            ExperimentExecutionProfile executionProfile,
            String scenarioType,
            long fencingToken,
            int attemptNumber,
            ExperimentExecutionState initialState,
            Instant deadlineAt,
            Instant now
    ) {
        this.executionId = Objects.requireNonNull(executionId);
        this.contractId = Objects.requireNonNull(contractId);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.environmentId = Objects.requireNonNull(environmentId);
        this.experimentId = Objects.requireNonNull(experimentId);
        this.experimentVersion = experimentVersion;
        this.executionProfile = Objects.requireNonNull(executionProfile);
        this.scenarioType = Objects.requireNonNull(scenarioType);
        this.fencingToken = fencingToken;
        this.attemptNumber = attemptNumber;
        this.state = Objects.requireNonNull(initialState);
        this.deadlineAt = deadlineAt;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public synchronized void transitionTo(ExperimentExecutionState nextState, Instant now) {
        Objects.requireNonNull(nextState, "nextState must not be null");
        if (nextState == ExperimentExecutionState.COMPLETED && !cleanupConfirmed) {
            throw new IllegalStateException("Cannot mark execution COMPLETED before cleanup is confirmed");
        }
        Set<ExperimentExecutionState> allowed = ALLOWED_TRANSITIONS.getOrDefault(this.state, Set.of());
        if (!allowed.contains(nextState)) {
            throw new IllegalStateException(
                    "Invalid experiment execution transition: " + this.state + " -> " + nextState);
        }
        this.state = nextState;
        this.updatedAt = now;
    }

    public boolean isTerminal() {
        return state == ExperimentExecutionState.COMPLETED
                || state == ExperimentExecutionState.REJECTED
                || state == ExperimentExecutionState.CANCELLED
                || state == ExperimentExecutionState.QUARANTINED;
    }

    public boolean isActive() {
        return !isTerminal()
                && state != ExperimentExecutionState.FAILED
                && state != ExperimentExecutionState.CLEANUP_FAILED;
    }

    public UUID getExecutionId() { return executionId; }
    public void setExecutionId(UUID executionId) { this.executionId = executionId; }
    public UUID getContractId() { return contractId; }
    public void setContractId(UUID contractId) { this.contractId = contractId; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getEnvironmentId() { return environmentId; }
    public void setEnvironmentId(UUID environmentId) { this.environmentId = environmentId; }
    public UUID getExperimentId() { return experimentId; }
    public void setExperimentId(UUID experimentId) { this.experimentId = experimentId; }
    public long getExperimentVersion() { return experimentVersion; }
    public void setExperimentVersion(long experimentVersion) { this.experimentVersion = experimentVersion; }
    public ExperimentExecutionProfile getExecutionProfile() { return executionProfile; }
    public void setExecutionProfile(ExperimentExecutionProfile executionProfile) { this.executionProfile = executionProfile; }
    public String getScenarioType() { return scenarioType; }
    public void setScenarioType(String scenarioType) { this.scenarioType = scenarioType; }
    public long getFencingToken() { return fencingToken; }
    public void setFencingToken(long fencingToken) { this.fencingToken = fencingToken; }
    public int getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(int attemptNumber) { this.attemptNumber = attemptNumber; }
    public ExperimentExecutionState getState() { return state; }
    public void setState(ExperimentExecutionState state) { this.state = state; }
    public String getWorkloadHandle() { return workloadHandle; }
    public void setWorkloadHandle(String workloadHandle) { this.workloadHandle = workloadHandle; }
    public Instant getLeaseExpiresAt() { return leaseExpiresAt; }
    public void setLeaseExpiresAt(Instant leaseExpiresAt) { this.leaseExpiresAt = leaseExpiresAt; }
    public Instant getDeadlineAt() { return deadlineAt; }
    public void setDeadlineAt(Instant deadlineAt) { this.deadlineAt = deadlineAt; }
    public boolean isCleanupConfirmed() { return cleanupConfirmed; }
    public void setCleanupConfirmed(boolean cleanupConfirmed) { this.cleanupConfirmed = cleanupConfirmed; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
