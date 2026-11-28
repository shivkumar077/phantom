package io.phantom.controlplane.domain.topology;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable relational projection of a topology relationship captured inside a TopologySnapshot.
 */
@Entity
@Table(name = "topology_snapshot_edges")
public class TopologySnapshotEdge {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false, updatable = false)
    private TopologySnapshot snapshot;

    @Column(name = "edge_id", nullable = false, updatable = false)
    private UUID edgeId;

    @Column(name = "source_node_id", nullable = false, updatable = false)
    private UUID sourceNodeId;

    @Column(name = "target_node_id", nullable = false, updatable = false)
    private UUID targetNodeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "relationship_type", nullable = false, updatable = false, length = 32)
    private RelationshipType relationshipType;

    @Enumerated(EnumType.STRING)
    @Column(name = "criticality", nullable = false, updatable = false, length = 32)
    private CriticalityLevel criticality;

    @Enumerated(EnumType.STRING)
    @Column(name = "provenance", nullable = false, updatable = false, length = 32)
    private RelationshipProvenance provenance;

    @Column(name = "confidence_score", updatable = false, precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    protected TopologySnapshotEdge() {
        // Required by JPA
    }

    public TopologySnapshotEdge(UUID id, TopologySnapshot snapshot, TopologyEdge edge) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot must not be null");
        Objects.requireNonNull(edge, "edge must not be null");
        this.edgeId = edge.getId();
        this.sourceNodeId = edge.getSourceNode().getId();
        this.targetNodeId = edge.getTargetNode().getId();
        this.relationshipType = edge.getRelationshipType();
        this.criticality = edge.getCriticality();
        this.provenance = edge.getProvenance();
        this.confidenceScore = edge.getConfidenceScore();
    }

    @PrePersist
    void guardParentMutableOnInsert() {
        if (snapshot != null && snapshot.getSnapshotStatus() == SnapshotStatus.FINALIZED) {
            throw new IllegalStateException(
                    "Cannot add edges to FINALIZED snapshot " + snapshot.getId());
        }
    }

    @PreUpdate
    @PreRemove
    void guardImmutable() {
        throw new IllegalStateException("Snapshot edge records are immutable");
    }

    public UUID getId() {
        return id;
    }

    public UUID getEdgeId() {
        return edgeId;
    }

    public UUID getSourceNodeId() {
        return sourceNodeId;
    }

    public UUID getTargetNodeId() {
        return targetNodeId;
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
}
