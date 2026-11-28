package io.phantom.controlplane.domain.github;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "github_webhook_events")
public class GitHubWebhookEvent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "delivery_id", nullable = false, unique = true, length = 128)
    private String deliveryId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "installation_id")
    private Long installationId;

    @Column(name = "repository_id")
    private Long repositoryId;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "processing_status", nullable = false, length = 32)
    private String processingStatus;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    protected GitHubWebhookEvent() {
    }

    public GitHubWebhookEvent(
            UUID id,
            String deliveryId,
            String eventType,
            Long installationId,
            Long repositoryId,
            Instant receivedAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.deliveryId = Objects.requireNonNull(deliveryId);
        this.eventType = Objects.requireNonNull(eventType);
        this.installationId = installationId;
        this.repositoryId = repositoryId;
        this.receivedAt = Objects.requireNonNull(receivedAt);
        this.processingStatus = "RECEIVED";
        this.attemptCount = 1;
    }

    public UUID getId() {
        return id;
    }

    public String getDeliveryId() {
        return deliveryId;
    }

    public String getEventType() {
        return eventType;
    }

    public Long getInstallationId() {
        return installationId;
    }

    public Long getRepositoryId() {
        return repositoryId;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public String getProcessingStatus() {
        return processingStatus;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public String getFailureCategory() {
        return failureCategory;
    }

    public void markProcessed(Instant now) {
        this.processingStatus = "PROCESSED";
        this.processedAt = now;
    }

    public void markIgnored(Instant now, String category) {
        this.processingStatus = "IGNORED";
        this.failureCategory = category;
        this.processedAt = now;
    }

    public void markFailed(Instant now, String category) {
        this.processingStatus = "FAILED";
        this.failureCategory = category;
        this.processedAt = now;
    }
}
