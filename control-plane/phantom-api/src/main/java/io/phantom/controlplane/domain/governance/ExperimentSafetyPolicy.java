package io.phantom.controlplane.domain.governance;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.tenant.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-level or environment-level safety policy governing chaos experiment proposals.
 */
@Entity
@Table(name = "experiment_safety_policies")
public class ExperimentSafetyPolicy {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "environment_id", updatable = false)
    private ExecutionEnvironment environment;

    @Column(name = "policy_version", nullable = false)
    private long policyVersion = 1L;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "prohibit_production", nullable = false)
    private boolean prohibitProduction = true;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "allowed_environment_types_json", nullable = false, columnDefinition = "jsonb")
    private List<String> allowedEnvironmentTypes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "allowed_failure_types_json", nullable = false, columnDefinition = "jsonb")
    private List<String> allowedFailureTypes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "allowed_component_types_json", nullable = false, columnDefinition = "jsonb")
    private List<String> allowedComponentTypes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "restricted_component_types_json", nullable = false, columnDefinition = "jsonb")
    private List<String> restrictedComponentTypes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "excluded_resource_ids_json", nullable = false, columnDefinition = "jsonb")
    private List<String> excludedResourceIds;

    @Column(name = "max_duration_seconds", nullable = false)
    private int maxDurationSeconds;

    @Column(name = "max_affected_resources", nullable = false)
    private int maxAffectedResources;

    @Column(name = "max_blast_radius_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal maxBlastRadiusScore;

    @Column(name = "min_approvers", nullable = false)
    private int minApprovers = 1;

    @Column(name = "allow_self_approval", nullable = false)
    private boolean allowSelfApproval = false;

    @Column(name = "require_recovery_plan", nullable = false)
    private boolean requireRecoveryPlan = true;

    @Column(name = "require_maintenance_window", nullable = false)
    private boolean requireMaintenanceWindow = false;

    @Column(name = "block_stale_topology", nullable = false)
    private boolean blockStaleTopology = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExperimentSafetyPolicy() {
    }

    public ExperimentSafetyPolicy(
            UUID id,
            Tenant tenant,
            ExecutionEnvironment environment,
            boolean enabled,
            boolean prohibitProduction,
            List<String> allowedEnvironmentTypes,
            List<String> allowedFailureTypes,
            List<String> allowedComponentTypes,
            List<String> restrictedComponentTypes,
            List<String> excludedResourceIds,
            int maxDurationSeconds,
            int maxAffectedResources,
            BigDecimal maxBlastRadiusScore,
            int minApprovers,
            boolean allowSelfApproval,
            boolean requireRecoveryPlan,
            boolean requireMaintenanceWindow,
            boolean blockStaleTopology
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.environment = environment;
        this.enabled = enabled;
        this.prohibitProduction = prohibitProduction;
        this.allowedEnvironmentTypes = allowedEnvironmentTypes == null ? List.of() : List.copyOf(allowedEnvironmentTypes);
        this.allowedFailureTypes = allowedFailureTypes == null ? List.of() : List.copyOf(allowedFailureTypes);
        this.allowedComponentTypes = allowedComponentTypes == null ? List.of() : List.copyOf(allowedComponentTypes);
        this.restrictedComponentTypes = restrictedComponentTypes == null ? List.of() : List.copyOf(restrictedComponentTypes);
        this.excludedResourceIds = excludedResourceIds == null ? List.of() : List.copyOf(excludedResourceIds);
        this.maxDurationSeconds = maxDurationSeconds;
        this.maxAffectedResources = maxAffectedResources;
        this.maxBlastRadiusScore = Objects.requireNonNull(maxBlastRadiusScore);
        this.minApprovers = Math.max(1, minApprovers);
        this.allowSelfApproval = allowSelfApproval;
        this.requireRecoveryPlan = requireRecoveryPlan;
        this.requireMaintenanceWindow = requireMaintenanceWindow;
        this.blockStaleTopology = blockStaleTopology;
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

    public void updatePolicy(
            boolean enabled,
            boolean prohibitProduction,
            List<String> allowedEnvironmentTypes,
            List<String> allowedFailureTypes,
            List<String> allowedComponentTypes,
            List<String> restrictedComponentTypes,
            List<String> excludedResourceIds,
            int maxDurationSeconds,
            int maxAffectedResources,
            BigDecimal maxBlastRadiusScore,
            int minApprovers,
            boolean allowSelfApproval,
            boolean requireRecoveryPlan,
            boolean requireMaintenanceWindow,
            boolean blockStaleTopology
    ) {
        this.policyVersion += 1L;
        this.enabled = enabled;
        this.prohibitProduction = prohibitProduction;
        this.allowedEnvironmentTypes = allowedEnvironmentTypes == null ? List.of() : List.copyOf(allowedEnvironmentTypes);
        this.allowedFailureTypes = allowedFailureTypes == null ? List.of() : List.copyOf(allowedFailureTypes);
        this.allowedComponentTypes = allowedComponentTypes == null ? List.of() : List.copyOf(allowedComponentTypes);
        this.restrictedComponentTypes = restrictedComponentTypes == null ? List.of() : List.copyOf(restrictedComponentTypes);
        this.excludedResourceIds = excludedResourceIds == null ? List.of() : List.copyOf(excludedResourceIds);
        this.maxDurationSeconds = maxDurationSeconds;
        this.maxAffectedResources = maxAffectedResources;
        this.maxBlastRadiusScore = Objects.requireNonNull(maxBlastRadiusScore);
        this.minApprovers = Math.max(1, minApprovers);
        this.allowSelfApproval = allowSelfApproval;
        this.requireRecoveryPlan = requireRecoveryPlan;
        this.requireMaintenanceWindow = requireMaintenanceWindow;
        this.blockStaleTopology = blockStaleTopology;
    }

    public UUID getId() { return id; }
    public Tenant getTenant() { return tenant; }
    public ExecutionEnvironment getEnvironment() { return environment; }
    public long getPolicyVersion() { return policyVersion; }
    public boolean isEnabled() { return enabled; }
    public boolean isProhibitProduction() { return prohibitProduction; }
    public List<String> getAllowedEnvironmentTypes() { return allowedEnvironmentTypes; }
    public List<String> getAllowedFailureTypes() { return allowedFailureTypes; }
    public List<String> getAllowedComponentTypes() { return allowedComponentTypes; }
    public List<String> getRestrictedComponentTypes() { return restrictedComponentTypes; }
    public List<String> getExcludedResourceIds() { return excludedResourceIds; }
    public int getMaxDurationSeconds() { return maxDurationSeconds; }
    public int getMaxAffectedResources() { return maxAffectedResources; }
    public BigDecimal getMaxBlastRadiusScore() { return maxBlastRadiusScore; }
    public int getMinApprovers() { return minApprovers; }
    public boolean isAllowSelfApproval() { return allowSelfApproval; }
    public boolean isRequireRecoveryPlan() { return requireRecoveryPlan; }
    public boolean isRequireMaintenanceWindow() { return requireMaintenanceWindow; }
    public boolean isBlockStaleTopology() { return blockStaleTopology; }
}
