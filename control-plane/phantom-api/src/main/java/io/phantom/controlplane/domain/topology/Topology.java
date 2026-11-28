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

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Versioned infrastructure topology scoped to a single tenant, project, and execution environment.
 */
@Entity
@Table(name = "topologies")
public class Topology {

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

    @NotBlank
    @Size(max = 160)
    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", nullable = false, length = 32)
    private TopologyLifecycleStatus lifecycleStatus;

    @Column(name = "current_version", nullable = false)
    private long currentVersion = 1L;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Topology() {
        // Required by JPA
    }

    public Topology(
            UUID id,
            Tenant tenant,
            Project project,
            ExecutionEnvironment environment,
            String name,
            String description,
            TopologyLifecycleStatus lifecycleStatus
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.tenant = Objects.requireNonNull(tenant, "tenant must not be null");
        this.project = Objects.requireNonNull(project, "project must not be null");
        this.environment = Objects.requireNonNull(environment, "environment must not be null");

        if (!Objects.equals(tenant.getId(), project.getTenant().getId())) {
            throw new IllegalArgumentException("Project does not belong to tenant " + tenant.getId());
        }
        if (!Objects.equals(tenant.getId(), environment.getTenant().getId())
                || !Objects.equals(project.getId(), environment.getProject().getId())) {
            throw new IllegalArgumentException(
                    "Environment " + environment.getId() + " does not belong to project " + project.getId()
                            + " and tenant " + tenant.getId());
        }

        this.name = Objects.requireNonNull(name, "name must not be null").trim();
        if (this.name.isEmpty()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        this.description = description;
        this.lifecycleStatus = Objects.requireNonNull(lifecycleStatus, "lifecycleStatus must not be null");
        this.currentVersion = 1L;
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

    public Project getProject() {
        return project;
    }

    public ExecutionEnvironment getEnvironment() {
        return environment;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public TopologyLifecycleStatus getLifecycleStatus() {
        return lifecycleStatus;
    }

    public long getCurrentVersion() {
        return currentVersion;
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

    public long incrementAndGetVersion() {
        this.currentVersion += 1L;
        return this.currentVersion;
    }

    public void updateDetails(String name, String description, TopologyLifecycleStatus lifecycleStatus) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
        this.description = description;
        if (lifecycleStatus != null) {
            this.lifecycleStatus = lifecycleStatus;
        }
    }
}
