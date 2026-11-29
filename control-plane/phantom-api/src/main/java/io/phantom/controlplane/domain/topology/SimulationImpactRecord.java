package io.phantom.controlplane.domain.topology;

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

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Structured, immutable impact record produced by a {@link SimulationRun}.
 */
@Entity
@Table(name = "simulation_impact_records")
public class SimulationImpactRecord {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "simulation_run_id", nullable = false, updatable = false)
    private SimulationRun simulationRun;

    @Column(name = "affected_node_id", nullable = false, updatable = false)
    private UUID affectedNodeId;

    @Column(name = "external_resource_id", nullable = false, updatable = false, length = 255)
    private String externalResourceId;

    @Column(name = "display_name", nullable = false, updatable = false, length = 160)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "component_type", nullable = false, updatable = false, length = 48)
    private ComponentType componentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "criticality", nullable = false, updatable = false, length = 32)
    private CriticalityLevel criticality;

    @Column(name = "impact_tier", nullable = false, updatable = false, length = 32)
    private String impactTier;

    @Column(name = "impact_classification", nullable = false, updatable = false, length = 48)
    private String impactClassification;

    @Column(name = "depth", nullable = false, updatable = false)
    private int depth;

    @Column(name = "uncertain", nullable = false, updatable = false)
    private boolean uncertain;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dependency_path_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<String> dependencyPath;

    protected SimulationImpactRecord() {
    }

    public SimulationImpactRecord(
            UUID id,
            SimulationRun simulationRun,
            UUID affectedNodeId,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            CriticalityLevel criticality,
            String impactTier,
            String impactClassification,
            int depth,
            boolean uncertain,
            List<String> dependencyPath
    ) {
        this.id = Objects.requireNonNull(id);
        this.simulationRun = Objects.requireNonNull(simulationRun);
        this.affectedNodeId = Objects.requireNonNull(affectedNodeId);
        this.externalResourceId = Objects.requireNonNull(externalResourceId);
        this.displayName = Objects.requireNonNull(displayName);
        this.componentType = Objects.requireNonNull(componentType);
        this.criticality = Objects.requireNonNull(criticality);
        this.impactTier = Objects.requireNonNull(impactTier);
        this.impactClassification = Objects.requireNonNull(impactClassification);
        this.depth = depth;
        this.uncertain = uncertain;
        this.dependencyPath = dependencyPath == null ? List.of() : List.copyOf(dependencyPath);
    }

    public UUID getId() {
        return id;
    }

    public UUID getAffectedNodeId() {
        return affectedNodeId;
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

    public CriticalityLevel getCriticality() {
        return criticality;
    }

    public String getImpactTier() {
        return impactTier;
    }

    public String getImpactClassification() {
        return impactClassification;
    }

    public int getDepth() {
        return depth;
    }

    public boolean isUncertain() {
        return uncertain;
    }

    public List<String> getDependencyPath() {
        return dependencyPath;
    }
}
