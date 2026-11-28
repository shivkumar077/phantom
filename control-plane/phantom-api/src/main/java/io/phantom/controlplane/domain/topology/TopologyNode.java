package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Canonical infrastructure component node within a Digital Twin topology.
 */
@Entity
@Table(name = "topology_nodes")
public class TopologyNode {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false, updatable = false)
    private Project project;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false, updatable = false)
    private ExecutionEnvironment environment;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "topology_id", nullable = false, updatable = false)
    private Topology topology;

    @NotBlank
    @Size(max = 255)
    @Column(name = "external_resource_id", nullable = false, length = 255)
    private String externalResourceId;

    @NotBlank
    @Size(max = 160)
    @Column(name = "display_name", nullable = false, length = 160)
    private String displayName;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "component_type", nullable = false, length = 48)
    private ComponentType componentType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private InfrastructureProvider provider;

    @Size(max = 64)
    @Column(name = "region", length = 64)
    private String region;

    @Size(max = 64)
    @Column(name = "availability_zone", length = 64)
    private String availabilityZone;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_state", nullable = false, length = 32)
    private ComponentLifecycleState lifecycleState;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "criticality", nullable = false, length = 32)
    private CriticalityLevel criticality;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> metadata = new LinkedHashMap<>();

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "labels_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> labels = new LinkedHashMap<>();

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 32)
    private ObservationSource sourceType;

    @Column(name = "last_observed_at")
    private Instant lastObservedAt;

    @Column(name = "last_reconciled_at")
    private Instant lastReconciledAt;

    @Column(name = "stale_since")
    private Instant staleSince;

    @Size(max = 255)
    @Column(name = "stale_reason", length = 255)
    private String staleReason;

    protected TopologyNode() {
        // Required by JPA
    }

    public TopologyNode(
            UUID id,
            Topology topology,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            InfrastructureProvider provider,
            String region,
            String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            Map<String, String> metadata,
            Map<String, String> labels
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.topology = Objects.requireNonNull(topology, "topology must not be null");
        this.tenant = topology.getTenant();
        this.project = topology.getProject();
        this.environment = topology.getEnvironment();
        this.externalResourceId = requireNonBlank(externalResourceId, "externalResourceId");
        this.displayName = requireNonBlank(displayName, "displayName");
        this.componentType = Objects.requireNonNull(componentType, "componentType must not be null");
        this.provider = Objects.requireNonNull(provider, "provider must not be null");
        this.region = trimToNull(region);
        this.availabilityZone = trimToNull(availabilityZone);
        this.lifecycleState = Objects.requireNonNull(lifecycleState, "lifecycleState must not be null");
        this.criticality = Objects.requireNonNull(criticality, "criticality must not be null");
        this.metadata = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(metadata, "metadata"));
        this.labels = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(labels, "labels"));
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

    public void updateComponent(
            String displayName,
            ComponentType componentType,
            InfrastructureProvider provider,
            String region,
            String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            Map<String, String> metadata,
            Map<String, String> labels
    ) {
        if (displayName != null) {
            this.displayName = requireNonBlank(displayName, "displayName");
        }
        if (componentType != null) {
            this.componentType = componentType;
        }
        if (provider != null) {
            this.provider = provider;
        }
        if (region != null) {
            this.region = trimToNull(region);
        }
        if (availabilityZone != null) {
            this.availabilityZone = trimToNull(availabilityZone);
        }
        if (lifecycleState != null) {
            this.lifecycleState = lifecycleState;
        }
        if (criticality != null) {
            this.criticality = criticality;
        }
        if (metadata != null) {
            this.metadata = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(metadata, "metadata"));
        }
        if (labels != null) {
            this.labels = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(labels, "labels"));
        }
    }

    public UUID getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public Project getProject() {
        return project;
    }

    public ExecutionEnvironment getEnvironment() {
        return environment;
    }

    public Topology getTopology() {
        return topology;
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

    public Map<String, String> getMetadata() {
        return Collections.unmodifiableMap(metadata);
    }

    public Map<String, String> getLabels() {
        return Collections.unmodifiableMap(labels);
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

    public ObservationSource getSourceType() {
        return sourceType;
    }

    public Instant getLastObservedAt() {
        return lastObservedAt;
    }

    public Instant getLastReconciledAt() {
        return lastReconciledAt;
    }

    public Instant getStaleSince() {
        return staleSince;
    }

    public String getStaleReason() {
        return staleReason;
    }

    public void recordReconciledObservation(ObservationSource source, Instant observedAt, Instant reconciledAt) {
        this.sourceType = Objects.requireNonNull(source, "source must not be null");
        this.lastObservedAt = observedAt;
        this.lastReconciledAt = reconciledAt;
        this.staleSince = null;
        this.staleReason = null;
    }

    public void markStale(Instant staleSince, String reason) {
        this.lifecycleState = ComponentLifecycleState.STALE;
        this.staleSince = Objects.requireNonNull(staleSince, "staleSince must not be null");
        this.staleReason = reason;
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
