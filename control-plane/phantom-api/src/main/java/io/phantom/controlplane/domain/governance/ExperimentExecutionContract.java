package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable execution authorization contract (GOVERNANCE_ONLY in M9.2).
 * Designed for future cryptographic signing without issuing live chaos tokens in M9.2.
 */
@Entity
@Table(name = "experiment_execution_contracts")
public class ExperimentExecutionContract {

    public static final String GOVERNANCE_ONLY_MODE = "GOVERNANCE_ONLY";

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "environment_id", nullable = false, updatable = false)
    private UUID environmentId;

    @Column(name = "experiment_id", nullable = false, updatable = false)
    private UUID experimentId;

    @Column(name = "experiment_version", nullable = false, updatable = false)
    private long experimentVersion;

    @Column(name = "target_node_id", nullable = false, updatable = false)
    private UUID targetNodeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", nullable = false, updatable = false, length = 48)
    private ScenarioFailureType failureType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> parameters;

    @Column(name = "max_duration_seconds", nullable = false, updatable = false)
    private int maxDurationSeconds;

    @Column(name = "max_blast_radius", nullable = false, updatable = false)
    private int maxBlastRadius;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "approval_ids_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<UUID> approvalIds;

    @Column(name = "policy_id", nullable = false, updatable = false)
    private UUID policyId;

    @Column(name = "policy_version", nullable = false, updatable = false)
    private long policyVersion;

    @Column(name = "snapshot_id", nullable = false, updatable = false)
    private UUID snapshotId;

    @Column(name = "snapshot_version", nullable = false, updatable = false)
    private long snapshotVersion;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "nonce", nullable = false, updatable = false, length = 64)
    private String nonce;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "abort_conditions_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> abortConditions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recovery_plan_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> recoveryPlan;

    @Column(name = "contract_digest", nullable = false, updatable = false, length = 64)
    private String contractDigest;

    @Column(name = "governance_mode", nullable = false, updatable = false, length = 32)
    private String governanceMode = GOVERNANCE_ONLY_MODE;

    protected ExperimentExecutionContract() {
    }

    public ExperimentExecutionContract(
            UUID id,
            ChaosExperiment experiment,
            List<UUID> approvalIds,
            UUID policyId,
            long policyVersion,
            long snapshotVersion,
            Instant issuedAt,
            Instant expiresAt,
            String nonce,
            String contractDigest
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = experiment.getTenant().getId();
        this.environmentId = experiment.getEnvironment().getId();
        this.experimentId = experiment.getId();
        this.experimentVersion = experiment.getExperimentVersion();
        this.targetNodeId = experiment.getTargetNode().getId();
        this.failureType = experiment.getFailureType();
        this.parameters = Map.copyOf(experiment.getParameters());
        this.maxDurationSeconds = experiment.getRequestedDurationSeconds();
        this.maxBlastRadius = experiment.getRequestedBlastRadiusLimit();
        this.approvalIds = List.copyOf(approvalIds);
        this.policyId = Objects.requireNonNull(policyId);
        this.policyVersion = policyVersion;
        this.snapshotId = experiment.getSnapshotId();
        this.snapshotVersion = snapshotVersion;
        this.issuedAt = Objects.requireNonNull(issuedAt);
        this.expiresAt = Objects.requireNonNull(expiresAt);
        this.nonce = Objects.requireNonNull(nonce);
        this.abortConditions = List.copyOf(experiment.getAbortConditions());
        this.recoveryPlan = Map.copyOf(experiment.getRecoveryPlan());
        this.contractDigest = Objects.requireNonNull(contractDigest);
        this.governanceMode = GOVERNANCE_ONLY_MODE;
    }

    @PreUpdate
    @PreRemove
    void guardImmutable() {
        throw new IllegalStateException("ExperimentExecutionContract " + id + " is immutable");
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getEnvironmentId() { return environmentId; }
    public UUID getExperimentId() { return experimentId; }
    public long getExperimentVersion() { return experimentVersion; }
    public UUID getTargetNodeId() { return targetNodeId; }
    public ScenarioFailureType getFailureType() { return failureType; }
    public int getMaxDurationSeconds() { return maxDurationSeconds; }
    public int getMaxBlastRadius() { return maxBlastRadius; }
    public List<UUID> getApprovalIds() { return approvalIds; }
    public UUID getPolicyId() { return policyId; }
    public long getPolicyVersion() { return policyVersion; }
    public UUID getSnapshotId() { return snapshotId; }
    public long getSnapshotVersion() { return snapshotVersion; }
    public Instant getIssuedAt() { return issuedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getNonce() { return nonce; }
    public String getContractDigest() { return contractDigest; }
    public String getGovernanceMode() { return governanceMode; }
}
