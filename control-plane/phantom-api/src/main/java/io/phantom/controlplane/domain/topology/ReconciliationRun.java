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
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable audit and observability record of a topology reconciliation execution.
 */
@Entity
@Table(name = "reconciliation_runs")
public class ReconciliationRun {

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

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "discovery_id", nullable = false, updatable = false)
    private UUID discoveryId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, updatable = false, length = 32)
    private ObservationSource sourceType;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ReconciliationRunStatus status;

    @Column(name = "complete_full_scan", nullable = false, updatable = false)
    private boolean completeFullScan;

    @Column(name = "observations_examined", nullable = false)
    private int observationsExamined;

    @Column(name = "nodes_created", nullable = false)
    private int nodesCreated;

    @Column(name = "nodes_updated", nullable = false)
    private int nodesUpdated;

    @Column(name = "nodes_unchanged", nullable = false)
    private int nodesUnchanged;

    @Column(name = "nodes_marked_stale", nullable = false)
    private int nodesMarkedStale;

    @Column(name = "edges_created", nullable = false)
    private int edgesCreated;

    @Column(name = "edges_updated", nullable = false)
    private int edgesUpdated;

    @Column(name = "edges_unchanged", nullable = false)
    private int edgesUnchanged;

    @Column(name = "edges_marked_stale", nullable = false)
    private int edgesMarkedStale;

    @Column(name = "unresolved_relationships", nullable = false)
    private int unresolvedRelationships;

    @Column(name = "conflicts_count", nullable = false)
    private int conflictsCount;

    @Column(name = "snapshot_id")
    private UUID snapshotId;

    @Column(name = "failure_summary", columnDefinition = "TEXT")
    private String failureSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "unresolved_diagnostics_json", nullable = false, columnDefinition = "jsonb")
    private List<String> unresolvedDiagnostics = new ArrayList<>();

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ReconciliationRun() {
    }

    public ReconciliationRun(
            UUID id,
            Topology topology,
            UUID batchId,
            UUID discoveryId,
            ObservationSource sourceType,
            String idempotencyKey,
            boolean completeFullScan,
            Instant startedAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.topology = Objects.requireNonNull(topology);
        this.tenant = topology.getTenant();
        this.environment = topology.getEnvironment();
        this.batchId = Objects.requireNonNull(batchId);
        this.discoveryId = Objects.requireNonNull(discoveryId);
        this.sourceType = Objects.requireNonNull(sourceType);
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
        this.completeFullScan = completeFullScan;
        this.status = ReconciliationRunStatus.RUNNING;
        this.startedAt = Objects.requireNonNull(startedAt);
    }

    public void complete(
            ReconciliationRunStatus finalStatus,
            int observationsExamined,
            int nodesCreated,
            int nodesUpdated,
            int nodesUnchanged,
            int nodesMarkedStale,
            int edgesCreated,
            int edgesUpdated,
            int edgesUnchanged,
            int edgesMarkedStale,
            int unresolvedRelationships,
            int conflictsCount,
            UUID snapshotId,
            List<String> unresolvedDiagnostics,
            String failureSummary,
            Instant completedAt
    ) {
        this.status = Objects.requireNonNull(finalStatus);
        this.observationsExamined = observationsExamined;
        this.nodesCreated = nodesCreated;
        this.nodesUpdated = nodesUpdated;
        this.nodesUnchanged = nodesUnchanged;
        this.nodesMarkedStale = nodesMarkedStale;
        this.edgesCreated = edgesCreated;
        this.edgesUpdated = edgesUpdated;
        this.edgesUnchanged = edgesUnchanged;
        this.edgesMarkedStale = edgesMarkedStale;
        this.unresolvedRelationships = unresolvedRelationships;
        this.conflictsCount = conflictsCount;
        this.snapshotId = snapshotId;
        this.unresolvedDiagnostics = unresolvedDiagnostics == null
                ? new ArrayList<>()
                : new ArrayList<>(unresolvedDiagnostics);
        this.failureSummary = failureSummary;
        this.completedAt = Objects.requireNonNull(completedAt);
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

    public UUID getBatchId() {
        return batchId;
    }

    public UUID getDiscoveryId() {
        return discoveryId;
    }

    public ObservationSource getSourceType() {
        return sourceType;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public ReconciliationRunStatus getStatus() {
        return status;
    }

    public boolean isCompleteFullScan() {
        return completeFullScan;
    }

    public int getObservationsExamined() {
        return observationsExamined;
    }

    public int getNodesCreated() {
        return nodesCreated;
    }

    public int getNodesUpdated() {
        return nodesUpdated;
    }

    public int getNodesUnchanged() {
        return nodesUnchanged;
    }

    public int getNodesMarkedStale() {
        return nodesMarkedStale;
    }

    public int getEdgesCreated() {
        return edgesCreated;
    }

    public int getEdgesUpdated() {
        return edgesUpdated;
    }

    public int getEdgesUnchanged() {
        return edgesUnchanged;
    }

    public int getEdgesMarkedStale() {
        return edgesMarkedStale;
    }

    public int getUnresolvedRelationships() {
        return unresolvedRelationships;
    }

    public int getConflictsCount() {
        return conflictsCount;
    }

    public UUID getSnapshotId() {
        return snapshotId;
    }

    public String getFailureSummary() {
        return failureSummary;
    }

    public List<String> getUnresolvedDiagnostics() {
        return Collections.unmodifiableList(unresolvedDiagnostics);
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
