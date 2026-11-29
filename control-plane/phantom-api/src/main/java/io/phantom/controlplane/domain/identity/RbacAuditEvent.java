package io.phantom.controlplane.domain.identity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "rbac_audit_events")
public class RbacAuditEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", updatable = false)
    private UUID tenantId;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "action", nullable = false, updatable = false, length = 64)
    private String action;

    @Column(name = "target_resource", nullable = false, updatable = false, length = 255)
    private String targetResource;

    @Column(name = "outcome", nullable = false, updatable = false, length = 32)
    private String outcome;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RbacAuditEvent() {
    }

    public RbacAuditEvent(
            UUID id,
            UUID tenantId,
            UUID actorUserId,
            String action,
            String targetResource,
            String outcome,
            Map<String, String> details,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = tenantId;
        this.actorUserId = actorUserId;
        this.action = Objects.requireNonNull(action);
        this.targetResource = Objects.requireNonNull(targetResource);
        this.outcome = Objects.requireNonNull(outcome);
        this.details = details == null ? Map.of() : Map.copyOf(details);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    @PreUpdate
    @PreRemove
    void guardImmutable() {
        throw new IllegalStateException("RbacAuditEvent " + id + " is immutable");
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getActorUserId() { return actorUserId; }
    public String getAction() { return action; }
    public String getTargetResource() { return targetResource; }
    public String getOutcome() { return outcome; }
    public Map<String, String> getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
