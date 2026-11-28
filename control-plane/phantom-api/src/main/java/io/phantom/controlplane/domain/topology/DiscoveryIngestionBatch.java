package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.connector.Connector;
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

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable record of an idempotent infrastructure observation ingestion batch.
 */
@Entity
@Table(name = "discovery_ingestion_batches")
public class DiscoveryIngestionBatch {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "environment_id", nullable = false, updatable = false)
    private ExecutionEnvironment environment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "connector_id", nullable = false, updatable = false)
    private Connector connector;

    @Column(name = "discovery_id", nullable = false, updatable = false)
    private UUID discoveryId;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, updatable = false, length = 32)
    private ObservationSource sourceType;

    @Column(name = "discovery_mode", nullable = false, updatable = false, length = 32)
    private String discoveryMode;

    @Column(name = "received_count", nullable = false, updatable = false)
    private int receivedCount;

    @Column(name = "accepted_count", nullable = false, updatable = false)
    private int acceptedCount;

    @Column(name = "deduplicated_count", nullable = false, updatable = false)
    private int deduplicatedCount;

    @Column(name = "rejected_count", nullable = false, updatable = false)
    private int rejectedCount;

    @Column(name = "status", nullable = false, updatable = false, length = 32)
    private String status;

    @Column(name = "diagnostic_summary", updatable = false, columnDefinition = "TEXT")
    private String diagnosticSummary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DiscoveryIngestionBatch() {
    }

    public DiscoveryIngestionBatch(
            UUID id,
            Tenant tenant,
            ExecutionEnvironment environment,
            Connector connector,
            UUID discoveryId,
            String idempotencyKey,
            ObservationSource sourceType,
            String discoveryMode,
            int receivedCount,
            int acceptedCount,
            int deduplicatedCount,
            int rejectedCount,
            String status,
            String diagnosticSummary
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.environment = Objects.requireNonNull(environment);
        this.connector = Objects.requireNonNull(connector);
        this.discoveryId = Objects.requireNonNull(discoveryId);
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
        this.sourceType = Objects.requireNonNull(sourceType);
        this.discoveryMode = Objects.requireNonNull(discoveryMode);
        this.receivedCount = receivedCount;
        this.acceptedCount = acceptedCount;
        this.deduplicatedCount = deduplicatedCount;
        this.rejectedCount = rejectedCount;
        this.status = Objects.requireNonNull(status);
        this.diagnosticSummary = diagnosticSummary;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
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

    public ObservationSource getSourceType() {
        return sourceType;
    }

    public String getDiscoveryMode() {
        return discoveryMode;
    }

    public String getStatus() {
        return status;
    }

    public UUID getDiscoveryId() {
        return discoveryId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public int getAcceptedCount() {
        return acceptedCount;
    }

    public int getDeduplicatedCount() {
        return deduplicatedCount;
    }

    public int getRejectedCount() {
        return rejectedCount;
    }

    public String getDiagnosticSummary() {
        return diagnosticSummary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
