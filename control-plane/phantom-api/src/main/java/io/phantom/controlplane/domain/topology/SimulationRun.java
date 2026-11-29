package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.tenant.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable, immutable-once-terminal execution record for a non-destructive reliability simulation.
 */
@Entity
@Table(name = "simulation_runs")
public class SimulationRun {

    public static final String ENGINE_VERSION = "sim-engine/v1.0.0";
    public static final String SIMULATION_ONLY_MODE = "SIMULATION_ONLY";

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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scenario_id", nullable = false, updatable = false)
    private ReliabilityScenario scenario;

    @Column(name = "scenario_version", nullable = false, updatable = false)
    private long scenarioVersion;

    @Column(name = "snapshot_id", nullable = false, updatable = false)
    private UUID snapshotId;

    @Column(name = "snapshot_version", nullable = false, updatable = false)
    private long snapshotVersion;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private SimulationRunStatus status;

    @Column(name = "engine_version", nullable = false, updatable = false, length = 32)
    private String engineVersion;

    @Column(name = "parameters_digest", nullable = false, updatable = false, length = 64)
    private String parametersDigest;

    @Column(name = "simulation_mode", nullable = false, updatable = false, length = 32)
    private String simulationMode;

    @Column(name = "max_depth", nullable = false, updatable = false)
    private int maxDepth;

    @Column(name = "max_visited_nodes", nullable = false, updatable = false)
    private int maxVisitedNodes;

    @Column(name = "truncated", nullable = false)
    private boolean truncated;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_summary_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> resultSummary = new LinkedHashMap<>();

    @Column(name = "failure_diagnostics", columnDefinition = "TEXT")
    private String failureDiagnostics;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected SimulationRun() {
    }

    public SimulationRun(
            UUID id,
            Topology topology,
            ReliabilityScenario scenario,
            UUID snapshotId,
            long snapshotVersion,
            String idempotencyKey,
            String parametersDigest,
            int maxDepth,
            int maxVisitedNodes,
            Instant startedAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.topology = Objects.requireNonNull(topology);
        this.tenant = topology.getTenant();
        this.environment = topology.getEnvironment();
        this.scenario = Objects.requireNonNull(scenario);
        this.scenarioVersion = scenario.getScenarioVersion();
        this.snapshotId = Objects.requireNonNull(snapshotId);
        this.snapshotVersion = snapshotVersion;
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
        this.status = SimulationRunStatus.RUNNING;
        this.engineVersion = ENGINE_VERSION;
        this.parametersDigest = Objects.requireNonNull(parametersDigest);
        this.simulationMode = SIMULATION_ONLY_MODE;
        this.maxDepth = maxDepth;
        this.maxVisitedNodes = maxVisitedNodes;
        this.startedAt = Objects.requireNonNull(startedAt);
    }

    public void complete(
            SimulationRunStatus finalStatus,
            boolean truncated,
            Map<String, Object> resultSummary,
            String failureDiagnostics,
            Instant completedAt
    ) {
        if (this.status.isTerminal()) {
            throw new IllegalStateException("SimulationRun " + id + " is already terminal: " + status);
        }
        this.status = Objects.requireNonNull(finalStatus);
        this.truncated = truncated;
        this.resultSummary = resultSummary == null ? new LinkedHashMap<>() : new LinkedHashMap<>(resultSummary);
        this.failureDiagnostics = failureDiagnostics;
        this.completedAt = Objects.requireNonNull(completedAt);
    }

    @PreUpdate
    @PreRemove
    void guardImmutableOnceTerminal() {
        if (this.status != null && this.status.isTerminal() && this.completedAt != null) {
            throw new IllegalStateException("SimulationRun " + id + " is terminal and immutable");
        }
    }

    public UUID getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public ExecutionEnvironment getEnvironment() {
        return environment;
    }

    public Topology getTopology() {
        return topology;
    }

    public ReliabilityScenario getScenario() {
        return scenario;
    }

    public long getScenarioVersion() {
        return scenarioVersion;
    }

    public UUID getSnapshotId() {
        return snapshotId;
    }

    public long getSnapshotVersion() {
        return snapshotVersion;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public SimulationRunStatus getStatus() {
        return status;
    }

    public String getEngineVersion() {
        return engineVersion;
    }

    public String getParametersDigest() {
        return parametersDigest;
    }

    public String getSimulationMode() {
        return simulationMode;
    }

    public int getMaxDepth() {
        return maxDepth;
    }

    public int getMaxVisitedNodes() {
        return maxVisitedNodes;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public Map<String, Object> getResultSummary() {
        return Collections.unmodifiableMap(resultSummary);
    }

    public String getFailureDiagnostics() {
        return failureDiagnostics;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
