package io.phantom.controlplane.domain.governance;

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

/**
 * Append-only immutable audit event for chaos experiment governance decisions.
 */
@Entity
@Table(name = "experiment_audit_events")
public class ExperimentAuditEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "experiment_id", nullable = false, updatable = false)
    private UUID experimentId;

    @Column(name = "experiment_version", nullable = false, updatable = false)
    private long experimentVersion;

    @Column(name = "event_type", nullable = false, updatable = false, length = 64)
    private String eventType;

    @Column(name = "actor_identity", nullable = false, updatable = false, length = 160)
    private String actorIdentity;

    @Column(name = "from_state", updatable = false, length = 32)
    private String fromState;

    @Column(name = "to_state", updatable = false, length = 32)
    private String toState;

    @Column(name = "summary", nullable = false, updatable = false, length = 512)
    private String summary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExperimentAuditEvent() {
    }

    public ExperimentAuditEvent(
            UUID id,
            UUID tenantId,
            UUID experimentId,
            long experimentVersion,
            String eventType,
            String actorIdentity,
            String fromState,
            String toState,
            String summary,
            Map<String, String> details,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.experimentId = Objects.requireNonNull(experimentId);
        this.experimentVersion = experimentVersion;
        this.eventType = Objects.requireNonNull(eventType);
        this.actorIdentity = Objects.requireNonNull(actorIdentity);
        this.fromState = fromState;
        this.toState = toState;
        this.summary = Objects.requireNonNull(summary);
        this.details = details == null ? Map.of() : Map.copyOf(details);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    @PreUpdate
    @PreRemove
    void guardImmutable() {
        throw new IllegalStateException("ExperimentAuditEvent " + id + " is immutable");
    }

    public UUID getId() { return id; }
    public long getExperimentVersion() { return experimentVersion; }
    public String getEventType() { return eventType; }
    public String getActorIdentity() { return actorIdentity; }
    public String getFromState() { return fromState; }
    public String getToState() { return toState; }
    public String getSummary() { return summary; }
    public Map<String, String> getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
