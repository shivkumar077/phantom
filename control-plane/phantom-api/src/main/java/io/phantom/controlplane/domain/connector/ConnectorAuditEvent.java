package io.phantom.controlplane.domain.connector;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "connector_audit_events")
public class ConnectorAuditEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "connector_id", updatable = false)
    private UUID connectorId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "details", nullable = false, length = 512)
    private String details;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected ConnectorAuditEvent() {
    }

    public ConnectorAuditEvent(
            UUID id,
            UUID tenantId,
            UUID connectorId,
            String eventType,
            String details,
            Instant occurredAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = Objects.requireNonNull(tenantId);
        this.connectorId = connectorId;
        this.eventType = Objects.requireNonNull(eventType);
        this.details = Objects.requireNonNull(details);
        this.occurredAt = Objects.requireNonNull(occurredAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getConnectorId() {
        return connectorId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getDetails() {
        return details;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }
}
