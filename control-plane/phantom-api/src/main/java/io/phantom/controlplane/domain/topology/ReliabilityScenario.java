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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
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
 * Durable, tenant-isolated definition of a hypothetical reliability failure scenario.
 */
@Entity
@Table(name = "reliability_scenarios")
public class ReliabilityScenario {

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

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "topology_id", nullable = false, updatable = false)
    private Topology topology;

    @NotBlank
    @Size(max = 160)
    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", nullable = false, length = 48)
    private ScenarioFailureType failureType;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_node_id", nullable = false)
    private TopologyNode targetNode;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameters_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> parameters = new LinkedHashMap<>();

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 32)
    private CriticalityLevel severity;

    @Column(name = "scenario_version", nullable = false)
    private long scenarioVersion = 1L;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @NotBlank
    @Size(max = 160)
    @Column(name = "created_by", nullable = false, updatable = false, length = 160)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReliabilityScenario() {
    }

    public ReliabilityScenario(
            UUID id,
            Topology topology,
            String name,
            String description,
            ScenarioFailureType failureType,
            TopologyNode targetNode,
            Map<String, String> parameters,
            CriticalityLevel severity,
            boolean enabled,
            String createdBy
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.topology = Objects.requireNonNull(topology, "topology must not be null");
        this.tenant = topology.getTenant();
        this.environment = topology.getEnvironment();
        this.name = Objects.requireNonNull(name, "name must not be null").trim();
        this.description = description;
        this.failureType = Objects.requireNonNull(failureType, "failureType must not be null");
        this.targetNode = Objects.requireNonNull(targetNode, "targetNode must not be null");
        if (!Objects.equals(targetNode.getTopology().getId(), topology.getId())) {
            throw new IllegalArgumentException("Target node does not belong to topology " + topology.getId());
        }
        this.parameters = new LinkedHashMap<>(parameters != null ? parameters : Map.of());
        this.severity = Objects.requireNonNull(severity, "severity must not be null");
        this.enabled = enabled;
        this.createdBy = Objects.requireNonNull(createdBy, "createdBy must not be null");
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

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public ScenarioFailureType getFailureType() {
        return failureType;
    }

    public TopologyNode getTargetNode() {
        return targetNode;
    }

    public Map<String, String> getParameters() {
        return Collections.unmodifiableMap(parameters);
    }

    public CriticalityLevel getSeverity() {
        return severity;
    }

    public long getScenarioVersion() {
        return scenarioVersion;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
