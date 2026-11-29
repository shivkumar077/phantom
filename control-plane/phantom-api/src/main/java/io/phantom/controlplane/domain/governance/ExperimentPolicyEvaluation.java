package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.topology.CriticalityLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "experiment_policy_evaluations")
public class ExperimentPolicyEvaluation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "experiment_id", nullable = false, updatable = false)
    private UUID experimentId;

    @Column(name = "experiment_version", nullable = false, updatable = false)
    private long experimentVersion;

    @Column(name = "policy_id", updatable = false)
    private UUID policyId;

    @Column(name = "policy_version", updatable = false)
    private Long policyVersion;

    @Column(name = "decision", nullable = false, updatable = false, length = 32)
    private String decision;

    @Column(name = "risk_score", nullable = false, updatable = false, precision = 5, scale = 2)
    private BigDecimal riskScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_classification", nullable = false, updatable = false, length = 32)
    private CriticalityLevel riskClassification;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "blocking_reasons_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> blockingReasons;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "warnings_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> warnings;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "risk_factors_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> riskFactors;

    @Column(name = "evaluated_at", nullable = false, updatable = false)
    private Instant evaluatedAt;

    protected ExperimentPolicyEvaluation() {
    }

    public ExperimentPolicyEvaluation(
            UUID id,
            UUID tenantId,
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
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.experimentId = Objects.requireNonNull(experimentId);
        this.experimentVersion = experimentVersion;
        this.policyId = policyId;
        this.policyVersion = policyVersion;
        this.decision = Objects.requireNonNull(decision);
        this.riskScore = Objects.requireNonNull(riskScore);
        this.riskClassification = Objects.requireNonNull(riskClassification);
        this.blockingReasons = blockingReasons == null ? List.of() : List.copyOf(blockingReasons);
        this.warnings = warnings == null ? List.of() : List.copyOf(warnings);
        this.riskFactors = riskFactors == null ? List.of() : List.copyOf(riskFactors);
        this.evaluatedAt = Objects.requireNonNull(evaluatedAt);
    }

    public UUID getId() { return id; }
    public UUID getExperimentId() { return experimentId; }
    public long getExperimentVersion() { return experimentVersion; }
    public UUID getPolicyId() { return policyId; }
    public Long getPolicyVersion() { return policyVersion; }
    public String getDecision() { return decision; }
    public BigDecimal getRiskScore() { return riskScore; }
    public CriticalityLevel getRiskClassification() { return riskClassification; }
    public List<String> getBlockingReasons() { return blockingReasons; }
    public List<String> getWarnings() { return warnings; }
    public List<String> getRiskFactors() { return riskFactors; }
    public Instant getEvaluatedAt() { return evaluatedAt; }
}
