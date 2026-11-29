package io.phantom.connector.protocol;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * PCP v1 contracts for customer-side controlled experiment execution (M10.2).
 */
public final class ExperimentExecutionContracts {

    private ExperimentExecutionContracts() {
    }

    public enum ExperimentExecutionProfile {
        DRY_RUN,
        SANDBOX_VALIDATION
    }

    public enum ExperimentExecutionState {
        AUTHORIZED,
        VALIDATING,
        POLICY_CHECK,
        QUEUED,
        PROVISIONING,
        READY,
        EXECUTING,
        COLLECTING_RESULTS,
        CLEANING_UP,
        COMPLETED,
        REJECTED,
        FAILED,
        TIMED_OUT,
        CANCEL_REQUESTED,
        CANCELLED,
        CLEANUP_FAILED,
        QUARANTINED
    }

    public record ExperimentResourceLimits(
            int maxDurationSeconds,
            int maxCpuMillicores,
            int maxMemoryMb
    ) {
    }

    public record ExperimentContractPayload(
            String protocolVersion,
            UUID contractId,
            UUID tenantId,
            UUID environmentId,
            String environmentType,
            UUID experimentId,
            long experimentVersion,
            UUID targetNodeId,
            String targetScope,
            String scenarioType,
            ExperimentExecutionProfile executionProfile,
            ExperimentResourceLimits resourceLimits,
            List<UUID> approvalIds,
            UUID policyId,
            long policyVersion,
            UUID snapshotId,
            long snapshotVersion,
            String runnerImageDigest,
            String networkPolicyProfile,
            Map<String, String> parameters,
            List<String> abortConditions,
            Instant issuedAt,
            Instant expiresAt,
            String nonce,
            String contractDigest
    ) {
    }

    public record SignedExperimentExecutionContract(
            String keyId,
            String signatureBase64,
            ExperimentContractPayload payload
    ) {
    }

    public record ExperimentLifecycleEvent(
            UUID eventId,
            UUID executionId,
            UUID contractId,
            UUID tenantId,
            UUID environmentId,
            UUID experimentId,
            long experimentVersion,
            long fencingToken,
            int attemptNumber,
            ExperimentExecutionState fromState,
            ExperimentExecutionState toState,
            String eventType,
            String outcome,
            String summary,
            Instant occurredAt
    ) {
    }

    public record SanitizedExperimentResult(
            UUID executionId,
            UUID contractId,
            UUID tenantId,
            UUID environmentId,
            UUID experimentId,
            long experimentVersion,
            ExperimentExecutionProfile executionProfile,
            String scenarioType,
            ExperimentExecutionState finalState,
            String policyDecision,
            String cleanupOutcome,
            long cpuUsedMillicores,
            long memoryUsedMb,
            long durationMillis,
            List<String> validationChecks,
            List<String> approvedErrorCodes,
            Instant startedAt,
            Instant completedAt
    ) {
    }

    public record ReportExperimentLifecycleRequest(
            UUID connectorId,
            ExperimentLifecycleEvent event
    ) {
    }

    public record ReportExperimentLifecycleResponse(
            boolean accepted,
            UUID eventId
    ) {
    }

    public record ReportExperimentResultRequest(
            UUID connectorId,
            SanitizedExperimentResult result
    ) {
    }

    public record ReportExperimentResultResponse(
            boolean accepted,
            UUID executionId
    ) {
    }
}
