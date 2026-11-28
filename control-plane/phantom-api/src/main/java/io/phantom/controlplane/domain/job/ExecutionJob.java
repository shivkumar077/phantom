package io.phantom.controlplane.domain.job;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.project.Project;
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

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable execution job queued in PostgreSQL for future dispatch to a customer-side connector.
 */
@Entity
@Table(name = "execution_jobs")
public class ExecutionJob {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "environment_id")
    private ExecutionEnvironment environment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false, updatable = false)
    private GitHubRepository repository;

    @Column(name = "leased_by_connector_id")
    private UUID leasedByConnectorId;

    @Column(name = "lease_expires_at")
    private Instant leaseExpiresAt;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(name = "fencing_token", nullable = false)
    private long fencingToken;

    @Column(name = "github_check_run_id")
    private Long githubCheckRunId;

    @Column(name = "pull_request_number")
    private Integer pullRequestNumber;

    @Column(name = "commit_sha", nullable = false, length = 64)
    private String commitSha;

    @Column(name = "base_sha", length = 64)
    private String baseSha;

    @Column(name = "execution_profile", nullable = false, length = 64)
    private String executionProfile;

    @Column(name = "job_status", nullable = false, length = 32)
    private String jobStatus;

    @Column(name = "is_fork_pr", nullable = false)
    private boolean forkPr;

    @Column(name = "privileged_execution_allowed", nullable = false)
    private boolean privilegedExecutionAllowed;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 255)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExecutionJob() {
    }

    public ExecutionJob(
            UUID id,
            Tenant tenant,
            Project project,
            GitHubRepository repository,
            Integer pullRequestNumber,
            String commitSha,
            String baseSha,
            String executionProfile,
            boolean forkPr,
            String correlationId,
            String idempotencyKey
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.project = project;
        this.repository = Objects.requireNonNull(repository);
        this.pullRequestNumber = pullRequestNumber;
        this.commitSha = Objects.requireNonNull(commitSha);
        this.baseSha = baseSha;
        this.executionProfile = Objects.requireNonNull(executionProfile);
        this.jobStatus = "QUEUED";
        this.forkPr = forkPr;
        // Fork PRs never receive privileged execution permissions
        this.privilegedExecutionAllowed = !forkPr;
        this.correlationId = Objects.requireNonNull(correlationId);
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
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

    public GitHubRepository getRepository() {
        return repository;
    }

    public Integer getPullRequestNumber() {
        return pullRequestNumber;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public String getBaseSha() {
        return baseSha;
    }

    public String getExecutionProfile() {
        return executionProfile;
    }

    public String getJobStatus() {
        return jobStatus;
    }

    public boolean isForkPr() {
        return forkPr;
    }

    public boolean isPrivilegedExecutionAllowed() {
        return privilegedExecutionAllowed;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ExecutionEnvironment getEnvironment() {
        return environment;
    }

    public void assignEnvironment(ExecutionEnvironment environment) {
        this.environment = environment;
    }

    public UUID getLeasedByConnectorId() {
        return leasedByConnectorId;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public long getFencingToken() {
        return fencingToken;
    }

    public Long getGithubCheckRunId() {
        return githubCheckRunId;
    }

    public void assignGithubCheckRunId(Long githubCheckRunId) {
        this.githubCheckRunId = githubCheckRunId;
    }

    public ExecutionJobStatus statusEnum() {
        return ExecutionJobStatus.valueOf(this.jobStatus);
    }

    public void leaseTo(UUID connectorId, Instant leaseExpiresAt) {
        ExecutionJobStatus current = statusEnum();
        if (!current.canTransitionTo(ExecutionJobStatus.DISPATCHED)) {
            throw new IllegalStateException("Cannot lease job in status " + current);
        }
        this.leasedByConnectorId = Objects.requireNonNull(connectorId);
        this.leaseExpiresAt = Objects.requireNonNull(leaseExpiresAt);
        this.attemptNumber += 1;
        this.fencingToken += 1;
        this.jobStatus = ExecutionJobStatus.DISPATCHED.name();
    }

    public void transitionTo(ExecutionJobStatus target) {
        ExecutionJobStatus current = statusEnum();
        if (!current.canTransitionTo(target)) {
            throw new IllegalStateException("Invalid job transition: " + current + " -> " + target);
        }
        this.jobStatus = target.name();
    }
}
