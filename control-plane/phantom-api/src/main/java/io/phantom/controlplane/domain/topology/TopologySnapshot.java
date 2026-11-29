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
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Versioned point-in-time snapshot of a Digital Twin topology.
 * Once FINALIZED, a snapshot is strictly immutable.
 */
@Entity
@Table(name = "topology_snapshots")
public class TopologySnapshot {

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

    @Min(1)
    @Column(name = "version_number", nullable = false, updatable = false)
    private long versionNumber;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "snapshot_status", nullable = false, length = 32)
    private SnapshotStatus snapshotStatus;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "provenance", nullable = false, length = 32)
    private RelationshipProvenance provenance;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "summary_metadata_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> summaryMetadata = new LinkedHashMap<>();

    @Min(0)
    @Column(name = "component_count", nullable = false)
    private int componentCount;

    @Min(0)
    @Column(name = "relationship_count", nullable = false)
    private int relationshipCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    protected TopologySnapshot() {
        // Required by JPA
    }

    public TopologySnapshot(
            UUID id,
            Topology topology,
            long versionNumber,
            RelationshipProvenance provenance,
            Map<String, String> summaryMetadata,
            int componentCount,
            int relationshipCount) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.topology = Objects.requireNonNull(topology, "topology must not be null");
        this.tenant = topology.getTenant();
        if (versionNumber < 1L) {
            throw new IllegalArgumentException("versionNumber must be >= 1");
        }
        if (componentCount < 0 || relationshipCount < 0) {
            throw new IllegalArgumentException("Snapshot counts must be non-negative");
        }
        this.versionNumber = versionNumber;
        this.snapshotStatus = SnapshotStatus.PENDING;
        this.provenance = Objects.requireNonNull(provenance, "provenance must not be null");
        this.summaryMetadata = new LinkedHashMap<>(
                TopologyMetadataSanitizer.sanitize(summaryMetadata, "summaryMetadata"));
        this.componentCount = componentCount;
        this.relationshipCount = relationshipCount;
    }

    @Transient
    private SnapshotStatus persistedStatus = SnapshotStatus.PENDING;

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    @PostLoad
    @PostPersist
    @PostUpdate
    void syncPersistedStatus() {
        this.persistedStatus = this.snapshotStatus;
    }

    @PreUpdate
    void guardUpdateAfterFinalization() {
        if (this.persistedStatus == SnapshotStatus.FINALIZED) {
            throw new IllegalStateException(
                    "Snapshot " + id + " is FINALIZED and immutable");
        }
    }

    @PreRemove
    void preventMutationAfterFinalization() {
        if (this.snapshotStatus == SnapshotStatus.FINALIZED && this.finalizedAt != null) {
            throw new IllegalStateException(
                    "Snapshot " + id + " is FINALIZED and immutable");
        }
    }

    /**
     * Marks this snapshot as FINALIZED. Subsequent mutation attempts fail closed.
     */
    public void finalizeSnapshot() {
        if (this.snapshotStatus == SnapshotStatus.FINALIZED) {
            throw new IllegalStateException("Snapshot " + id + " is already FINALIZED");
        }
        this.snapshotStatus = SnapshotStatus.FINALIZED;
        this.finalizedAt = Instant.now();
    }

    /**
     * Rejects any post-finalization modification in domain code.
     */
    public void assertMutable() {
        if (this.snapshotStatus == SnapshotStatus.FINALIZED) {
            throw new IllegalStateException("Snapshot " + id + " is FINALIZED and immutable");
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

    public long getVersionNumber() {
        return versionNumber;
    }

    public SnapshotStatus getSnapshotStatus() {
        return snapshotStatus;
    }

    public RelationshipProvenance getProvenance() {
        return provenance;
    }

    public Map<String, String> getSummaryMetadata() {
        return Collections.unmodifiableMap(summaryMetadata);
    }

    public int getComponentCount() {
        return componentCount;
    }

    public int getRelationshipCount() {
        return relationshipCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getFinalizedAt() {
        return finalizedAt;
    }
}
