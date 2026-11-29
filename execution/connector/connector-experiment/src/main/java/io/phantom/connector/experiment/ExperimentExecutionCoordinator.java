package io.phantom.connector.experiment;

import io.phantom.connector.protocol.ControlPlaneClient;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentContractPayload;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionProfile;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentExecutionState;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ExperimentLifecycleEvent;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentLifecycleRequest;
import io.phantom.connector.protocol.ExperimentExecutionContracts.ReportExperimentResultRequest;
import io.phantom.connector.protocol.ExperimentExecutionContracts.SanitizedExperimentResult;
import io.phantom.connector.protocol.ExperimentExecutionContracts.SignedExperimentExecutionContract;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates the customer-side controlled experiment execution lifecycle:
 * contract verification -> local policy check -> durable state machine -> adapter execution ->
 * output sanitization -> guaranteed cleanup -> outbound PCP reporting.
 */
public final class ExperimentExecutionCoordinator {

    private final UUID connectorId;
    private final ExperimentContractVerifier contractVerifier;
    private final LocalExperimentPolicyEngine policyEngine;
    private final ExecutionStateStore stateStore;
    private final ExperimentResultSanitizer resultSanitizer;
    private final ExperimentAuditLog auditLog;
    private final ControlPlaneClient controlPlaneClient;
    private final Map<ExperimentExecutionProfile, ExperimentAdapter> adapters;
    private final Clock clock;
    private final Set<UUID> cancellationFlags = ConcurrentHashMap.newKeySet();

    public ExperimentExecutionCoordinator(
            UUID connectorId,
            ExperimentContractVerifier contractVerifier,
            LocalExperimentPolicyEngine policyEngine,
            ExecutionStateStore stateStore,
            ExperimentResultSanitizer resultSanitizer,
            ExperimentAuditLog auditLog,
            ControlPlaneClient controlPlaneClient,
            List<ExperimentAdapter> adapterList,
            Clock clock
    ) {
        this.connectorId = Objects.requireNonNull(connectorId);
        this.contractVerifier = Objects.requireNonNull(contractVerifier);
        this.policyEngine = Objects.requireNonNull(policyEngine);
        this.stateStore = Objects.requireNonNull(stateStore);
        this.resultSanitizer = Objects.requireNonNull(resultSanitizer);
        this.auditLog = Objects.requireNonNull(auditLog);
        this.controlPlaneClient = controlPlaneClient;
        this.clock = Objects.requireNonNull(clock);
        EnumMap<ExperimentExecutionProfile, ExperimentAdapter> map =
                new EnumMap<>(ExperimentExecutionProfile.class);
        for (ExperimentAdapter adapter : adapterList) {
            map.put(adapter.profile(), adapter);
        }
        this.adapters = Map.copyOf(map);
    }

    public ExperimentExecutionRecord submitAndExecute(SignedExperimentExecutionContract signedContract) {
        Instant now = Instant.now(clock);
        ExperimentContractPayload rawPayload = signedContract != null ? signedContract.payload() : null;
        UUID contractId = rawPayload != null && rawPayload.contractId() != null
                ? rawPayload.contractId()
                : UUID.randomUUID();
        UUID envId = rawPayload != null ? rawPayload.environmentId() : null;

        // Duplicate contract delivery protection
        var existing = stateStore.findByContractId(contractId);
        if (existing.isPresent()) {
            auditLog.record(existing.get().getExecutionId(), contractId, envId,
                    ExperimentAuditLog.EventType.CONTRACT_REJECTED, "DUPLICATE",
                    "Duplicate contract delivery ignored", now);
            return existing.get();
        }

        UUID executionId = UUID.randomUUID();
        auditLog.record(executionId, contractId, envId,
                ExperimentAuditLog.EventType.CONTRACT_RECEIVED, "RECEIVED",
                "Signed experiment contract received", now);

        // 1. Cryptographic & structural contract verification
        ExperimentContractPayload payload;
        try {
            payload = contractVerifier.verify(signedContract);
        } catch (ExperimentContractVerificationException ex) {
            ExperimentExecutionRecord rejected = new ExperimentExecutionRecord(
                    executionId,
                    contractId,
                    rawPayload != null && rawPayload.tenantId() != null ? rawPayload.tenantId() : new UUID(0, 0),
                    envId != null ? envId : new UUID(0, 0),
                    rawPayload != null && rawPayload.experimentId() != null ? rawPayload.experimentId() : new UUID(0, 0),
                    rawPayload != null ? rawPayload.experimentVersion() : 0L,
                    rawPayload != null && rawPayload.executionProfile() != null
                            ? rawPayload.executionProfile()
                            : ExperimentExecutionProfile.DRY_RUN,
                    rawPayload != null && rawPayload.scenarioType() != null ? rawPayload.scenarioType() : "UNKNOWN",
                    stateStore.nextFencingToken(),
                    1,
                    ExperimentExecutionState.REJECTED,
                    now,
                    now
            );
            rejected.setFailureReason(ex.getMessage());
            stateStore.save(rejected);
            auditLog.record(executionId, contractId, envId,
                    ExperimentAuditLog.EventType.CONTRACT_REJECTED, "DENIED", ex.getMessage(), now);
            return rejected;
        }

        auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                ExperimentAuditLog.EventType.SIGNATURE_VALIDATED, "VALID",
                "Ed25519 signature, digest, and nonce verified", now);
        auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                ExperimentAuditLog.EventType.CONTRACT_ACCEPTED, "ACCEPTED",
                "Contract passed cryptographic and structural checks", now);

        long fencingToken = stateStore.nextFencingToken();
        Instant deadlineAt = now.plusSeconds(payload.resourceLimits().maxDurationSeconds());
        ExperimentExecutionRecord record = new ExperimentExecutionRecord(
                executionId,
                payload.contractId(),
                payload.tenantId(),
                payload.environmentId(),
                payload.experimentId(),
                payload.experimentVersion(),
                payload.executionProfile(),
                payload.scenarioType(),
                fencingToken,
                1,
                ExperimentExecutionState.AUTHORIZED,
                deadlineAt,
                now
        );
        stateStore.save(record);

        transition(record, ExperimentExecutionState.VALIDATING, "VALIDATING", "OK", "Validating execution");
        transition(record, ExperimentExecutionState.POLICY_CHECK, "POLICY_CHECK", "OK", "Checking local policy");

        // 2. Customer-local policy & concurrency check
        int activeCount = (int) stateStore.findAll().stream().filter(ExperimentExecutionRecord::isActive).count() - 1;
        LocalExperimentPolicyEngine.PolicyDecision decision = policyEngine.evaluate(payload, Math.max(0, activeCount));
        auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                ExperimentAuditLog.EventType.POLICY_EVALUATED,
                decision.allowed() ? "ALLOWED" : "DENIED",
                decision.reason(), Instant.now(clock));

        if (!decision.allowed()) {
            record.setFailureReason(decision.reason());
            transition(record, ExperimentExecutionState.REJECTED, "CONTRACT_REJECTED", "DENIED", decision.reason());
            return record;
        }

        ExperimentAdapter adapter = adapters.get(payload.executionProfile());
        if (adapter == null) {
            String msg = "No adapter registered for profile " + payload.executionProfile();
            record.setFailureReason(msg);
            transition(record, ExperimentExecutionState.REJECTED, "CONTRACT_REJECTED", "DENIED", msg);
            return record;
        }

        record.setLeaseExpiresAt(deadlineAt.plusSeconds(30));
        transition(record, ExperimentExecutionState.QUEUED, "EXECUTION_QUEUED", "QUEUED", "Execution queued");
        auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                ExperimentAuditLog.EventType.EXECUTION_QUEUED, "QUEUED", "Queued with fencing token " + fencingToken,
                Instant.now(clock));

        // 3. Provisioning
        String workloadHandle = null;
        ExperimentExecutionState targetTerminal = ExperimentExecutionState.COMPLETED;
        ExperimentAdapter.AdapterExecutionOutput output = null;
        Instant startedAt = Instant.now(clock);

        try {
            transition(record, ExperimentExecutionState.PROVISIONING, "PROVISIONING", "OK", "Provisioning workload");
            workloadHandle = adapter.provision(executionId, fencingToken, payload);
            record.setWorkloadHandle(workloadHandle);
            stateStore.save(record);
            auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                    ExperimentAuditLog.EventType.WORKLOAD_PROVISIONED, "PROVISIONED",
                    "Handle: " + workloadHandle, Instant.now(clock));

            transition(record, ExperimentExecutionState.READY, "READY", "OK", "Workload ready");

            if (cancellationFlags.contains(executionId)) {
                boolean cancelled = adapter.cancel(workloadHandle);
                auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                        ExperimentAuditLog.EventType.CANCELLATION_OBSERVED,
                        cancelled ? "CANCELLED" : "CANCEL_PENDING",
                        "Pre-execution cancellation", Instant.now(clock));
                transition(record, ExperimentExecutionState.CANCEL_REQUESTED, "CANCELLATION_REQUESTED",
                        "CANCEL_REQUESTED", "Cancelled before start");
                targetTerminal = ExperimentExecutionState.CANCELLED;
            } else {
                transition(record, ExperimentExecutionState.EXECUTING, "WORKLOAD_STARTED", "STARTED",
                        "Executing " + payload.executionProfile());
                auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                        ExperimentAuditLog.EventType.WORKLOAD_STARTED, "STARTED",
                        "Adapter execution started", Instant.now(clock));

                output = adapter.execute(workloadHandle, payload);

                if (cancellationFlags.contains(executionId) || output.cancelled()) {
                    transition(record, ExperimentExecutionState.CANCEL_REQUESTED, "CANCELLATION_REQUESTED",
                            "CANCELLED", "Execution cancelled");
                    targetTerminal = ExperimentExecutionState.CANCELLED;
                } else if (output.timedOut() || Instant.now(clock).isAfter(record.getDeadlineAt())) {
                    record.setFailureReason("Execution exceeded deadline");
                    transition(record, ExperimentExecutionState.TIMED_OUT, "TIMED_OUT", "TIMED_OUT",
                            "Execution deadline exceeded");
                    targetTerminal = ExperimentExecutionState.TIMED_OUT;
                } else if (!output.succeeded()) {
                    record.setFailureReason("Adapter execution failed");
                    transition(record, ExperimentExecutionState.FAILED, "EXECUTION_FAILED", "FAILED",
                            "Adapter execution reported failure");
                    auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                            ExperimentAuditLog.EventType.EXECUTION_FAILED, "FAILED",
                            "Workload execution failed", Instant.now(clock));
                    targetTerminal = ExperimentExecutionState.FAILED;
                } else {
                    transition(record, ExperimentExecutionState.COLLECTING_RESULTS, "COLLECTING_RESULTS",
                            "OK", "Collecting and sanitizing results");
                }
            }
        } catch (Exception ex) {
            record.setFailureReason(ex.getMessage());
            if (record.getState() != ExperimentExecutionState.FAILED
                    && record.getState() != ExperimentExecutionState.TIMED_OUT
                    && record.getState() != ExperimentExecutionState.CANCEL_REQUESTED) {
                transition(record, ExperimentExecutionState.FAILED, "EXECUTION_FAILED", "FAILED",
                        ex.getMessage());
            }
            auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                    ExperimentAuditLog.EventType.EXECUTION_FAILED, "FAILED", ex.getMessage(), Instant.now(clock));
            targetTerminal = ExperimentExecutionState.FAILED;
        } finally {
            // 4. Guaranteed cleanup BEFORE marking COMPLETED
            performCleanup(record, adapter, workloadHandle, targetTerminal);
        }

        // 5. Sanitized result reporting
        Instant completedAt = Instant.now(clock);
        List<String> sanitizedChecks = output != null
                ? resultSanitizer.sanitizeChecks(output.rawValidationChecks())
                : List.of();
        List<String> errorCodes = output != null && output.errorCodes() != null
                ? output.errorCodes()
                : List.of();

        if (record.getState() == ExperimentExecutionState.COMPLETED) {
            auditLog.record(executionId, payload.contractId(), payload.environmentId(),
                    ExperimentAuditLog.EventType.EXECUTION_COMPLETED, "COMPLETED",
                    "Completed with confirmed cleanup", completedAt);
        }

        SanitizedExperimentResult sanitizedResult = new SanitizedExperimentResult(
                executionId,
                payload.contractId(),
                payload.tenantId(),
                payload.environmentId(),
                payload.experimentId(),
                payload.experimentVersion(),
                payload.executionProfile(),
                payload.scenarioType(),
                record.getState(),
                decision.reason(),
                record.isCleanupConfirmed() ? "CLEANUP_CONFIRMED" : "CLEANUP_FAILED",
                output != null ? output.cpuUsedMillicores() : 0L,
                output != null ? output.memoryUsedMb() : 0L,
                output != null ? output.durationMillis() : 0L,
                sanitizedChecks,
                errorCodes,
                startedAt,
                completedAt
        );
        reportResultSafely(sanitizedResult);
        return record;
    }

    public boolean requestCancellation(UUID executionId, String reason) {
        cancellationFlags.add(executionId);
        var opt = stateStore.findByExecutionId(executionId);
        if (opt.isEmpty()) {
            return false;
        }
        ExperimentExecutionRecord record = opt.get();
        Instant now = Instant.now(clock);
        auditLog.record(executionId, record.getContractId(), record.getEnvironmentId(),
                ExperimentAuditLog.EventType.CANCELLATION_REQUESTED, "REQUESTED",
                reason == null ? "Operator cancellation" : reason, now);

        if (record.isTerminal()) {
            return false;
        }
        ExperimentAdapter adapter = adapters.get(record.getExecutionProfile());
        if (adapter != null && record.getWorkloadHandle() != null) {
            boolean observed = adapter.cancel(record.getWorkloadHandle());
            auditLog.record(executionId, record.getContractId(), record.getEnvironmentId(),
                    ExperimentAuditLog.EventType.CANCELLATION_OBSERVED,
                    observed ? "OBSERVED" : "NOT_CONFIRMED",
                    "Workload cancel invoked", Instant.now(clock));
        }
        return true;
    }

    public void activateKillSwitch(String reason) {
        policyEngine.activateGlobalKillSwitch(reason, Instant.now(clock));
        for (ExperimentExecutionRecord rec : stateStore.findAll()) {
            if (rec.isActive()) {
                requestCancellation(rec.getExecutionId(), "Kill switch: " + reason);
            }
        }
    }

    /**
     * Recovers in-flight records after a coordinator restart without duplicating execution.
     */
    public int recoverAfterRestart() {
        int recovered = 0;
        for (ExperimentExecutionRecord rec : stateStore.findAll()) {
            if (!rec.isActive()) {
                continue;
            }
            recovered++;
            ExperimentAdapter adapter = adapters.get(rec.getExecutionProfile());
            rec.setFailureReason("Coordinator restarted during execution; cleaning up orphaned workload");
            if (rec.getWorkloadHandle() != null && adapter != null) {
                performCleanup(rec, adapter, rec.getWorkloadHandle(), ExperimentExecutionState.FAILED);
            } else {
                rec.setCleanupConfirmed(true);
                if (rec.getState() != ExperimentExecutionState.FAILED) {
                    rec.setState(ExperimentExecutionState.FAILED);
                    rec.setUpdatedAt(Instant.now(clock));
                    stateStore.save(rec);
                }
            }
        }
        return recovered;
    }

    private void performCleanup(
            ExperimentExecutionRecord record,
            ExperimentAdapter adapter,
            String workloadHandle,
            ExperimentExecutionState desiredTerminal
    ) {
        Instant now = Instant.now(clock);
        if (record.getState() == ExperimentExecutionState.REJECTED
                || record.getState() == ExperimentExecutionState.QUARANTINED) {
            return;
        }
        if (record.getState() != ExperimentExecutionState.CLEANING_UP) {
            transition(record, ExperimentExecutionState.CLEANING_UP, "CLEANING_UP", "STARTED",
                    "Cleaning up disposable workload");
        }
        boolean cleaned = false;
        try {
            cleaned = workloadHandle == null || (adapter != null && adapter.cleanup(workloadHandle));
        } catch (Exception ex) {
            record.setFailureReason("Cleanup exception: " + ex.getMessage());
            cleaned = false;
        }

        if (cleaned) {
            record.setCleanupConfirmed(true);
            stateStore.save(record);
            auditLog.record(record.getExecutionId(), record.getContractId(), record.getEnvironmentId(),
                    ExperimentAuditLog.EventType.CLEANUP_COMPLETED, "CONFIRMED",
                    "Workload resources cleaned up", Instant.now(clock));

            if (desiredTerminal == ExperimentExecutionState.CANCELLED) {
                transition(record, ExperimentExecutionState.CANCELLED, "CANCELLATION_OBSERVED",
                        "CANCELLED", "Execution cancelled and cleaned up");
            } else if (desiredTerminal == ExperimentExecutionState.TIMED_OUT) {
                transition(record, ExperimentExecutionState.TIMED_OUT, "TIMED_OUT",
                        "TIMED_OUT", "Execution timed out and cleaned up");
            } else if (desiredTerminal == ExperimentExecutionState.COMPLETED) {
                transition(record, ExperimentExecutionState.COMPLETED, "EXECUTION_COMPLETED",
                        "COMPLETED", "Execution completed");
            } else {
                transition(record, ExperimentExecutionState.FAILED, "EXECUTION_FAILED",
                        "FAILED", record.getFailureReason() != null ? record.getFailureReason() : "Failed");
            }
        } else {
            record.setCleanupConfirmed(false);
            auditLog.record(record.getExecutionId(), record.getContractId(), record.getEnvironmentId(),
                    ExperimentAuditLog.EventType.CLEANUP_FAILED, "FAILED",
                    "Cleanup could not be confirmed; quarantining execution", Instant.now(clock));
            transition(record, ExperimentExecutionState.CLEANUP_FAILED, "CLEANUP_FAILED",
                    "FAILED", "Cleanup failed");
            transition(record, ExperimentExecutionState.QUARANTINED, "QUARANTINED",
                    "QUARANTINED", "Operator intervention required for orphaned workload");
        }
    }

    private void transition(
            ExperimentExecutionRecord record,
            ExperimentExecutionState nextState,
            String eventType,
            String outcome,
            String summary
    ) {
        ExperimentExecutionState prev = record.getState();
        Instant now = Instant.now(clock);
        record.transitionTo(nextState, now);
        stateStore.save(record);

        if (controlPlaneClient != null) {
            try {
                controlPlaneClient.reportExperimentLifecycle(new ReportExperimentLifecycleRequest(
                        connectorId,
                        new ExperimentLifecycleEvent(
                                UUID.randomUUID(),
                                record.getExecutionId(),
                                record.getContractId(),
                                record.getTenantId(),
                                record.getEnvironmentId(),
                                record.getExperimentId(),
                                record.getExperimentVersion(),
                                record.getFencingToken(),
                                record.getAttemptNumber(),
                                prev,
                                nextState,
                                eventType,
                                outcome,
                                summary,
                                now
                        )
                ));
            } catch (Exception ignored) {
                // Local execution state and audit log remain durable even if control plane upload fails.
            }
        }
    }

    private void reportResultSafely(SanitizedExperimentResult result) {
        if (controlPlaneClient == null) {
            return;
        }
        try {
            controlPlaneClient.reportExperimentResult(
                    new ReportExperimentResultRequest(connectorId, result));
        } catch (Exception ignored) {
            // Upload failure never invalidates local durable state or cleanup confirmation.
        }
    }
}
