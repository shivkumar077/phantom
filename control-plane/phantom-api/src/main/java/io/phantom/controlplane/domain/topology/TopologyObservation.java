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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
 * Append-only observed infrastructure fact, stored separately from canonical topology state.
 * Observations never silently overwrite canonical topology nodes or edges.
 */
@Entity
@Table(name = "topology_observations")
public class TopologyObservation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false, updatable = false)
    private ExecutionEnvironment environment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topology_id", updatable = false)
    private Topology topology;

    @NotBlank
    @Size(max = 255)
    @Column(name = "resource_identifier", nullable = false, updatable = false, length = 255)
    private String resourceIdentifier;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "observed_component_type", nullable = false, updatable = false, length = 48)
    private ComponentType observedComponentType;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "observation_source", nullable = false, updatable = false, length = 32)
    private ObservationSource observationSource;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "observed_state", nullable = false, updatable = false, length = 32)
    private ComponentLifecycleState observedState;

    @NotNull
    @DecimalMin("0.0000")
    @DecimalMax("1.0000")
    @Column(name = "confidence", nullable = false, updatable = false, precision = 5, scale = 4)
    private BigDecimal confidence;

    @NotNull
    @Column(name = "observed_at", nullable = false, updatable = false)
    private Instant observedAt;

    @NotNull
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Size(max = 128)
    @Column(name = "source_fingerprint", updatable = false, length = 128)
    private String sourceFingerprint;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> metadata = new LinkedHashMap<>();

    @Column(name = "discovery_id", updatable = false)
    private UUID discoveryId;

    @Column(name = "batch_id", updatable = false)
    private UUID batchId;

    @Size(max = 128)
    @Column(name = "observation_fingerprint", updatable = false, length = 128)
    private String observationFingerprint;

    @Column(name = "provenance", nullable = false, updatable = false, length = 48)
    private String provenance = "DIRECTLY_OBSERVED";

    @Size(max = 160)
    @Column(name = "display_name", updatable = false, length = 160)
    private String displayName;

    @Size(max = 32)
    @Column(name = "provider", updatable = false, length = 32)
    private String provider;

    @Size(max = 64)
    @Column(name = "region", updatable = false, length = 64)
    private String region;

    @Size(max = 64)
    @Column(name = "availability_zone", updatable = false, length = 64)
    private String availabilityZone;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "labels_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> labels = new LinkedHashMap<>();

    protected TopologyObservation() {
        // Required by JPA
    }

    public TopologyObservation(
            UUID id,
            Tenant tenant,
            ExecutionEnvironment environment,
            Topology topology,
            String resourceIdentifier,
            ComponentType observedComponentType,
            ObservationSource observationSource,
            ComponentLifecycleState observedState,
            BigDecimal confidence,
            Instant observedAt,
            String sourceFingerprint,
            Map<String, String> metadata
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.tenant = Objects.requireNonNull(tenant, "tenant must not be null");
        this.environment = Objects.requireNonNull(environment, "environment must not be null");
        if (!Objects.equals(tenant.getId(), environment.getTenant().getId())) {
            throw new IllegalArgumentException(
                    "Environment " + environment.getId() + " does not belong to tenant " + tenant.getId());
        }
        this.topology = topology;
        if (topology != null && (!Objects.equals(topology.getTenant().getId(), tenant.getId())
                || !Objects.equals(topology.getEnvironment().getId(), environment.getId()))) {
            throw new IllegalArgumentException(
                    "Topology " + topology.getId() + " does not belong to environment " + environment.getId()
                            + " and tenant " + tenant.getId());
        }
        if (resourceIdentifier == null || resourceIdentifier.isBlank()) {
            throw new IllegalArgumentException("resourceIdentifier must not be blank");
        }
        this.resourceIdentifier = resourceIdentifier.trim();
        this.observedComponentType = Objects.requireNonNull(observedComponentType, "observedComponentType must not be null");
        this.observationSource = Objects.requireNonNull(observationSource, "observationSource must not be null");
        this.observedState = Objects.requireNonNull(observedState, "observedState must not be null");
        Objects.requireNonNull(confidence, "confidence must not be null");
        if (confidence.compareTo(BigDecimal.ZERO) < 0 || confidence.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("confidence must be between 0.0 and 1.0");
        }
        this.confidence = confidence;
        this.observedAt = Objects.requireNonNull(observedAt, "observedAt must not be null");
        this.receivedAt = Instant.now();
        this.sourceFingerprint = (sourceFingerprint == null || sourceFingerprint.isBlank())
                ? null : sourceFingerprint.trim();
        this.metadata = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(metadata, "metadata"));
    }

    public TopologyObservation(
            UUID id,
            Tenant tenant,
            ExecutionEnvironment environment,
            UUID discoveryId,
            UUID batchId,
            String resourceIdentifier,
            ComponentType observedComponentType,
            ObservationSource observationSource,
            ComponentLifecycleState observedState,
            BigDecimal confidence,
            Instant observedAt,
            String sourceFingerprint,
            String observationFingerprint,
            String provenance,
            String displayName,
            String provider,
            String region,
            String availabilityZone,
            Map<String, String> labels,
            Map<String, String> metadata
    ) {
        this(id, tenant, environment, null, resourceIdentifier, observedComponentType,
                observationSource, observedState, confidence, observedAt, sourceFingerprint, metadata);
        this.discoveryId = discoveryId;
        this.batchId = batchId;
        this.observationFingerprint = observationFingerprint;
        this.provenance = (provenance == null || provenance.isBlank()) ? "DIRECTLY_OBSERVED" : provenance.trim();
        this.displayName = displayName;
        this.provider = provider;
        this.region = region;
        this.availabilityZone = availabilityZone;
        this.labels = new LinkedHashMap<>(TopologyMetadataSanitizer.sanitize(labels, "labels"));
    }

    @PrePersist
    void onCreate() {
        if (this.receivedAt == null) {
            this.receivedAt = Instant.now();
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

    public String getResourceIdentifier() {
        return resourceIdentifier;
    }

    public ComponentType getObservedComponentType() {
        return observedComponentType;
    }

    public ObservationSource getObservationSource() {
        return observationSource;
    }

    public ComponentLifecycleState getObservedState() {
        return observedState;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public Instant getObservedAt() {
        return observedAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public String getSourceFingerprint() {
        return sourceFingerprint;
    }

    public Map<String, String> getMetadata() {
        return Collections.unmodifiableMap(metadata);
    }

    public String getProvenance() {
        return provenance;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getProvider() {
        return provider;
    }

    public String getRegion() {
        return region;
    }

    public String getAvailabilityZone() {
        return availabilityZone;
    }

    public Map<String, String> getLabels() {
        return Collections.unmodifiableMap(labels);
    }
}
