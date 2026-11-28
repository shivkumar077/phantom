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

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable relational projection of a topology node captured inside a TopologySnapshot.
 */
@Entity
@Table(name = "topology_snapshot_nodes")
public class TopologySnapshotNode {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false, updatable = false)
    private TopologySnapshot snapshot;

    @Column(name = "node_id", nullable = false, updatable = false)
    private UUID nodeId;

    @Column(name = "external_resource_id", nullable = false, updatable = false, length = 255)
    private String externalResourceId;

    @Column(name = "display_name", nullable = false, updatable = false, length = 160)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "component_type", nullable = false, updatable = false, length = 48)
    private ComponentType componentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, updatable = false, length = 32)
    private InfrastructureProvider provider;

    @Column(name = "region", updatable = false, length = 64)
    private String region;

    @Column(name = "availability_zone", updatable = false, length = 64)
    private String availabilityZone;

    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, updatable = false, length = 32)
    private ComponentLifecycleState lifecycleState;

    @Enumerated(EnumType.STRING)
    @Column(name = "criticality", nullable = false, updatable = false, length = 32)
    private CriticalityLevel criticality;

    @Column(name = "metadata_digest", nullable = false, updatable = false, length = 64)
    private String metadataDigest;

    protected TopologySnapshotNode() {
        // Required by JPA
    }

    public TopologySnapshotNode(UUID id, TopologySnapshot snapshot, TopologyNode node) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot must not be null");
        Objects.requireNonNull(node, "node must not be null");
        this.nodeId = node.getId();
        this.externalResourceId = node.getExternalResourceId();
        this.displayName = node.getDisplayName();
        this.componentType = node.getComponentType();
        this.provider = node.getProvider();
        this.region = node.getRegion();
        this.availabilityZone = node.getAvailabilityZone();
        this.lifecycleState = node.getLifecycleState();
        this.criticality = node.getCriticality();
        this.metadataDigest = TopologyMetadataSanitizer.digest(node.getMetadata());
    }

    @PrePersist
    void guardParentMutableOnInsert() {
        if (snapshot != null && snapshot.getSnapshotStatus() == SnapshotStatus.FINALIZED) {
            throw new IllegalStateException(
                    "Cannot add nodes to FINALIZED snapshot " + snapshot.getId());
        }
    }

    @PreUpdate
    @PreRemove
    void guardImmutable() {
        throw new IllegalStateException("Snapshot node records are immutable");
    }

    public UUID getId() {
        return id;
    }

    public UUID getNodeId() {
        return nodeId;
    }

    public String getExternalResourceId() {
        return externalResourceId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public ComponentType getComponentType() {
        return componentType;
    }

    public InfrastructureProvider getProvider() {
        return provider;
    }

    public String getRegion() {
        return region;
    }

    public String getAvailabilityZone() {
        return availabilityZone;
    }

    public ComponentLifecycleState getLifecycleState() {
        return lifecycleState;
    }

    public CriticalityLevel getCriticality() {
        return criticality;
    }

    public String getMetadataDigest() {
        return metadataDigest;
    }
}
