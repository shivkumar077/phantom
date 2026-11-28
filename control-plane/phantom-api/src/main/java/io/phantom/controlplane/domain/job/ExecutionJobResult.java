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
@Table(name = "execution_job_results")
public class ExecutionJobResult {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false, updatable = false)
    private ExecutionJob job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Column(name = "outcome", nullable = false, length = 64)
    private String outcome;

    @Column(name = "exit_code")
    private Integer exitCode;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    @Column(name = "summary_metrics", nullable = false)
    private String summaryMetrics;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExecutionJobResult() {
    }

    public ExecutionJobResult(
            UUID id,
            ExecutionJob job,
            Tenant tenant,
            int attemptNumber,
            String outcome,
            Integer exitCode,
            Instant startedAt,
            Instant finishedAt,
            String failureCategory,
            String summaryMetrics,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id);
        this.job = Objects.requireNonNull(job);
        this.tenant = Objects.requireNonNull(tenant);
        this.attemptNumber = attemptNumber;
        this.outcome = Objects.requireNonNull(outcome);
        this.exitCode = exitCode;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.failureCategory = failureCategory;
        this.summaryMetrics = Objects.requireNonNull(summaryMetrics);
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public UUID getId() {
        return id;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public String getOutcome() {
        return outcome;
    }

    public Integer getExitCode() {
        return exitCode;
    }

    public String getFailureCategory() {
        return failureCategory;
    }

    public String getSummaryMetrics() {
        return summaryMetrics;
    }
}
