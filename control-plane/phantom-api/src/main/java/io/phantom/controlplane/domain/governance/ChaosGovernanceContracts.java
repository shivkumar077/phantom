package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request and response DTOs for M9.2 Chaos Experiment Governance & Safety Engine.
 */
public final class ChaosGovernanceContracts {

    private ChaosGovernanceContracts() {
    }

    public record UpsertSafetyPolicyRequest(
            boolean enabled,
            boolean prohibitProduction,
            List<String> allowedEnvironmentTypes,
            List<String> allowedFailureTypes,
            List<String> allowedComponentTypes,
            List<String> restrictedComponentTypes,
            List<String> excludedResourceIds,
            @Min(1) @Max(86400) int maxDurationSeconds,
            @Min(0) @Max(10000) int maxAffectedResources,
            @NotNull @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal maxBlastRadiusScore,
            @Min(1) @Max(10) int minApprovers,
            boolean allowSelfApproval,
            boolean requireRecoveryPlan,
            boolean requireMaintenanceWindow,
            boolean blockStaleTopology
    ) {
    }

    public record SafetyPolicyResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            long policyVersion,
            boolean enabled,
            boolean prohibitProduction,
            int maxDurationSeconds,
            int maxAffectedResources,
            BigDecimal maxBlastRadiusScore,
            int minApprovers,
            boolean allowSelfApproval,
            boolean requireRecoveryPlan,
            boolean requireMaintenanceWindow,
            boolean blockStaleTopology
    ) {
    }

    public record CreateExperimentRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 2000) String description,
            @NotNull UUID snapshotId,
            @NotNull UUID targetNodeId,
            UUID simulationRunId,
            @NotNull ScenarioFailureType failureType,
            Map<String, String> parameters,
            @Min(1) @Max(86400) int requestedDurationSeconds,
            @Min(0) @Max(10000) int requestedBlastRadiusLimit,
            Instant maintenanceWindowStart,
            Instant maintenanceWindowEnd,
            Map<String, String> recoveryPlan,
            List<AbortConditionType> abortConditions
    ) {
    }

    public record ExperimentResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            UUID topologyId,
            UUID snapshotId,
            UUID targetNodeId,
            UUID simulationRunId,
            String name,
            ScenarioFailureType failureType,
            int requestedDurationSeconds,
            int requestedBlastRadiusLimit,
            CriticalityLevel riskClassification,
            BigDecimal riskScore,
            String creatorIdentity,
            long experimentVersion,
            ExperimentLifecycleState lifecycleState,
            List<String> abortConditions,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record PolicyEvaluationResponse(
            UUID id,
            UUID experimentId,
            long experimentVersion,
            UUID policyId,
            Long policyVersion,
            String decision,
            BigDecimal riskScore,
            CriticalityLevel riskClassification,
            List<String> blockingReasons,
            List<String> warnings,
            List<String> riskFactors,
            Instant evaluatedAt
    ) {
    }

    public record ApprovalDecisionRequest(
            @NotBlank @Size(max = 160) String approverIdentity,
            @NotBlank String decision,
            @Size(max = 1000) String comments,
            @Size(max = 64) String approvalScope,
            @NotNull Instant expiresAt
    ) {
    }

    public record RevokeApprovalRequest(
            @NotBlank @Size(max = 160) String revokedBy,
            @NotBlank @Size(max = 255) String reason
    ) {
    }

    public record ApprovalResponse(
            UUID id,
            UUID experimentId,
            long experimentVersion,
            String approverIdentity,
            String decision,
            String comments,
            String approvalScope,
            Instant expiresAt,
            boolean revoked,
            Instant decidedAt
    ) {
    }

    public record ExecutionContractResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            UUID experimentId,
            long experimentVersion,
            UUID targetNodeId,
            ScenarioFailureType failureType,
            int maxDurationSeconds,
            int maxBlastRadius,
            List<UUID> approvalIds,
            UUID policyId,
            long policyVersion,
            UUID snapshotId,
            long snapshotVersion,
            Instant issuedAt,
            Instant expiresAt,
            String nonce,
            String contractDigest,
            String governanceMode
    ) {
    }

    public record AuditEventResponse(
            UUID id,
            long experimentVersion,
            String eventType,
            String actorIdentity,
            String fromState,
            String toState,
            String summary,
            Instant createdAt
    ) {
    }
}
