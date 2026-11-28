package io.phantom.controlplane.domain.job;

import io.phantom.controlplane.domain.tenant.Tenant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "execution_job_events")
public class ExecutionJobEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false, updatable = false)
    private ExecutionJob job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "sequence_number", nullable = false, updatable = false)
    private long sequenceNumber;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "message", nullable = false, length = 512)
    private String message;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    protected ExecutionJobEvent() {
    }

    public ExecutionJobEvent(
            UUID id,
            ExecutionJob job,
            Tenant tenant,
            long sequenceNumber,
            int attemptNumber,
            String eventType,
            String message,
            Instant occurredAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.job = Objects.requireNonNull(job);
        this.tenant = Objects.requireNonNull(tenant);
        this.sequenceNumber = sequenceNumber;
        this.attemptNumber = attemptNumber;
        this.eventType = Objects.requireNonNull(eventType);
        this.message = Objects.requireNonNull(message);
        this.occurredAt = Objects.requireNonNull(occurredAt);
    }

    public UUID getId() {
        return id;
    }

    public long getSequenceNumber() {
        return sequenceNumber;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public String getEventType() {
        return eventType;
    }

    public String getMessage() {
        return message;
    }
}
