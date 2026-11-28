package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.tenant.Tenant;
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
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Directed relationship between two infrastructure components within the same topology and tenant.
 */
@Entity
@Table(name = "topology_edges")
public class TopologyEdge {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "topology_id", nullable = false, updatable = false)
    private Topology topology;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_node_id", nullable = false, updatable = false)
    private TopologyNode sourceNode;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_node_id", nullable = false, updatable = false)
    private TopologyNode targetNode;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "relationship_type", nullable = false, length = 32)
    private RelationshipType relationshipType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "criticality", nullable = false, length = 32)
    private CriticalityLevel criticality;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "provenance", nullable = false, length = 32)
    private RelationshipProvenance provenance;

    @DecimalMin("0.0000")
    @DecimalMax("1.0000")
    @Column(name = "confidence_score", precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> metadata = new LinkedHashMap<>();

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private String lifecycleState = "ACTIVE";

    @Column(name = "last_observed_at")
    private Instant lastObservedAt;

    @Column(name = "stale_since")
    private Instant staleSince;

    protected TopologyEdge() {
        // Required by JPA
    }

    public TopologyEdge(
            UUID id,
            Topology topology,
            TopologyNode sourceNode,
            TopologyNode targetNode,
            RelationshipType relationshipType,
            CriticalityLevel criticality,
            RelationshipProvenance provenance,
            BigDecimal confidenceScore,
            Map<String, String> metadata
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.topology = Objects.requireNonNull(topology, "topology must not be null");
        this.tenant = topology.getTenant();
        this.sourceNode = Objects.requireNonNull(sourceNode, "sourceNode must not be null");
        this.targetNode = Objects.requireNonNull(targetNode, "targetNode must not be null");

        if (!Objects.equals(sourceNode.getTenant().getId(), topology.getTenant().getId())
                || !Objects.equals(targetNode.getTenant().getId(), topology.getTenant().getId())) {
            throw new IllegalArgumentException("Relationship endpoints cannot cross tenant boundaries");
        }
        if (!Objects.equals(sourceNode.getTopology().getId(), topology.getId())
                || !Objects.equals(targetNode.getTopology().getId(), topology.getId())) {
            throw new IllegalArgumentException("Relationship endpoints must belong to topology " + topology.getId());
        }
        if (Objects.equals(sourceNode.getId(), targetNode.getId())) {
            throw new IllegalArgumentException("Self-referential relationships are not permitted");
        }

        this.relationshipType = Objects.requireNonNull(relationshipType, "relationshipType must not be null");
        this.criticality = Objects.requireNonNull(criticality, "criticality must not be null");
        this.provenance = Objects.requireNonNull(provenance, "provenance must not be null");
        validateConfidence(confidenceScore);
        this.confidenceScore = confidenceScore;
        this.metadata = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(metadata, "metadata"));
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

    private static void validateConfidence(BigDecimal score) {
        if (score != null && (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(BigDecimal.ONE) > 0)) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }
    }

    public UUID getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public Topology getTopology() {
        return topology;
    }

    public TopologyNode getSourceNode() {
        return sourceNode;
    }

    public TopologyNode getTargetNode() {
        return targetNode;
    }

    public RelationshipType getRelationshipType() {
        return relationshipType;
    }

    public CriticalityLevel getCriticality() {
        return criticality;
    }

    public RelationshipProvenance getProvenance() {
        return provenance;
    }

    public BigDecimal getConfidenceScore() {
        return confidenceScore;
    }

    public Map<String, String> getMetadata() {
        return Collections.unmodifiableMap(metadata);
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getLifecycleState() {
        return lifecycleState;
    }

    public Instant getLastObservedAt() {
        return lastObservedAt;
    }

    public Instant getStaleSince() {
        return staleSince;
    }

    public void markActiveObserved(
            RelationshipProvenance provenance,
            BigDecimal confidenceScore,
            Instant observedAt
    ) {
        this.provenance = Objects.requireNonNull(provenance, "provenance must not be null");
        validateConfidence(confidenceScore);
        this.confidenceScore = confidenceScore;
        this.lifecycleState = "ACTIVE";
        this.lastObservedAt = observedAt;
        this.staleSince = null;
    }

    public void markStale(Instant staleSince) {
        this.lifecycleState = "STALE";
        this.staleSince = Objects.requireNonNull(staleSince, "staleSince must not be null");
    }
}
