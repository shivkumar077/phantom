package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.topology.CriticalityLevel;
import io.phantom.controlplane.domain.topology.ScenarioFailureType;
import io.phantom.controlplane.domain.topology.Topology;
import io.phantom.controlplane.domain.topology.TopologyNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Governed chaos experiment proposal. Cannot enter EXECUTING in M9.2.
 */
@Entity
@Table(name = "chaos_experiments")
public class ChaosExperiment {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false, updatable = false)
    private ExecutionEnvironment environment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "topology_id", nullable = false, updatable = false)
    private Topology topology;

    @Column(name = "snapshot_id", nullable = false)
    private UUID snapshotId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_node_id", nullable = false)
    private TopologyNode targetNode;

    @Column(name = "simulation_run_id")
    private UUID simulationRunId;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", nullable = false, length = 48)
    private ScenarioFailureType failureType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> parameters = new LinkedHashMap<>();

    @Column(name = "requested_duration_seconds", nullable = false)
    private int requestedDurationSeconds;

    @Column(name = "requested_blast_radius_limit", nullable = false)
    private int requestedBlastRadiusLimit;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_classification", nullable = false, length = 32)
    private CriticalityLevel riskClassification;

    @Column(name = "risk_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal riskScore = BigDecimal.ZERO;

    @Column(name = "creator_identity", nullable = false, updatable = false, length = 160)
    private String creatorIdentity;

    @Column(name = "experiment_version", nullable = false)
    private long experimentVersion = 1L;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private ExperimentLifecycleState lifecycleState;

    @Column(name = "maintenance_window_start")
    private Instant maintenanceWindowStart;

    @Column(name = "maintenance_window_end")
    private Instant maintenanceWindowEnd;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recovery_plan_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> recoveryPlan = new LinkedHashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "abort_conditions_json", nullable = false, columnDefinition = "jsonb")
    private List<String> abortConditions = List.of();

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ChaosExperiment() {
    }

    public ChaosExperiment(
            UUID id,
            Topology topology,
            UUID snapshotId,
            TopologyNode targetNode,
            UUID simulationRunId,
            String name,
            String description,
            ScenarioFailureType failureType,
            Map<String, String> parameters,
            int requestedDurationSeconds,
            int requestedBlastRadiusLimit,
            String creatorIdentity,
            Instant maintenanceWindowStart,
            Instant maintenanceWindowEnd,
            Map<String, String> recoveryPlan,
            List<String> abortConditions
    ) {
        this.id = Objects.requireNonNull(id);
        this.topology = Objects.requireNonNull(topology);
        this.tenant = topology.getTenant();
        this.environment = topology.getEnvironment();
        this.snapshotId = Objects.requireNonNull(snapshotId);
        this.targetNode = Objects.requireNonNull(targetNode);
        this.simulationRunId = simulationRunId;
        this.name = Objects.requireNonNull(name).trim();
        this.description = description;
        this.failureType = Objects.requireNonNull(failureType);
        this.parameters = new LinkedHashMap<>(parameters != null ? parameters : Map.of());
        this.requestedDurationSeconds = requestedDurationSeconds;
        this.requestedBlastRadiusLimit = requestedBlastRadiusLimit;
        this.riskClassification = CriticalityLevel.UNKNOWN;
        this.creatorIdentity = Objects.requireNonNull(creatorIdentity);
        this.lifecycleState = ExperimentLifecycleState.PROPOSED;
        this.maintenanceWindowStart = maintenanceWindowStart;
        this.maintenanceWindowEnd = maintenanceWindowEnd;
        this.recoveryPlan = new LinkedHashMap<>(recoveryPlan != null ? recoveryPlan : Map.of());
        this.abortConditions = abortConditions == null ? List.of() : List.copyOf(abortConditions);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void transitionTo(ExperimentLifecycleState target) {
        if (!this.lifecycleState.canTransitionTo(target)) {
            throw new IllegalStateException(
                    "Illegal experiment lifecycle transition: " + this.lifecycleState + " -> " + target);
        }
        this.lifecycleState = target;
    }

    public void recordRiskAssessment(BigDecimal riskScore, CriticalityLevel classification) {
        this.riskScore = Objects.requireNonNull(riskScore);
        this.riskClassification = Objects.requireNonNull(classification);
    }

    public void bumpVersionForMaterialChange(
            Map<String, String> parameters,
            int requestedDurationSeconds,
            int requestedBlastRadiusLimit
    ) {
        this.experimentVersion += 1L;
        this.parameters = new LinkedHashMap<>(parameters != null ? parameters : Map.of());
        this.requestedDurationSeconds = requestedDurationSeconds;
        this.requestedBlastRadiusLimit = requestedBlastRadiusLimit;
        this.lifecycleState = ExperimentLifecycleState.DRAFT;
    }

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public ExecutionEnvironment getEnvironment() { return environment; }
    public Topology getTopology() { return topology; }
    public UUID getSnapshotId() { return snapshotId; }
    public TopologyNode getTargetNode() { return targetNode; }
    public UUID getSimulationRunId() { return simulationRunId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public ScenarioFailureType getFailureType() { return failureType; }
    public Map<String, String> getParameters() { return Collections.unmodifiableMap(parameters); }
    public int getRequestedDurationSeconds() { return requestedDurationSeconds; }
    public int getRequestedBlastRadiusLimit() { return requestedBlastRadiusLimit; }
    public CriticalityLevel getRiskClassification() { return riskClassification; }
    public BigDecimal getRiskScore() { return riskScore; }
    public String getCreatorIdentity() { return creatorIdentity; }
    public long getExperimentVersion() { return experimentVersion; }
    public ExperimentLifecycleState getLifecycleState() { return lifecycleState; }
    public Instant getMaintenanceWindowStart() { return maintenanceWindowStart; }
    public Instant getMaintenanceWindowEnd() { return maintenanceWindowEnd; }
    public Map<String, String> getRecoveryPlan() { return Collections.unmodifiableMap(recoveryPlan); }
    public List<String> getAbortConditions() { return abortConditions; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
