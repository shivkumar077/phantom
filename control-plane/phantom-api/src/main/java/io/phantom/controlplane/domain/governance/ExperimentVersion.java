package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "experiment_versions")
public class ExperimentVersion {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "experiment_id", nullable = false, updatable = false)
    private UUID experimentId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private long versionNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", nullable = false, updatable = false, length = 48)
    private ScenarioFailureType failureType;

    @Column(name = "target_node_id", nullable = false, updatable = false)
    private UUID targetNodeId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> parameters;

    @Column(name = "requested_duration_seconds", nullable = false, updatable = false)
    private int requestedDurationSeconds;

    @Column(name = "requested_blast_radius_limit", nullable = false, updatable = false)
    private int requestedBlastRadiusLimit;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recovery_plan_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> recoveryPlan;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExperimentVersion() {
    }

    public ExperimentVersion(UUID id, ChaosExperiment exp, Instant createdAt) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = exp.getTenant().getId();
        this.experimentId = exp.getId();
        this.versionNumber = exp.getExperimentVersion();
        this.failureType = exp.getFailureType();
        this.targetNodeId = exp.getTargetNode().getId();
        this.parameters = Map.copyOf(exp.getParameters());
        this.requestedDurationSeconds = exp.getRequestedDurationSeconds();
        this.requestedBlastRadiusLimit = exp.getRequestedBlastRadiusLimit();
        this.recoveryPlan = Map.copyOf(exp.getRecoveryPlan());
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public UUID getId() { return id; }
    public long getVersionNumber() { return versionNumber; }
}
