package io.phantom.controlplane.domain.github;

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

@Entity
@Table(name = "github_pull_requests")
public class GitHubPullRequest {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false, updatable = false)
    private GitHubRepository repository;

    @Column(name = "github_pr_number", nullable = false)
    private int githubPrNumber;

    @Column(name = "head_sha", nullable = false, length = 64)
    private String headSha;

    @Column(name = "base_sha", nullable = false, length = 64)
    private String baseSha;

    @Column(name = "source_branch", nullable = false, length = 255)
    private String sourceBranch;

    @Column(name = "target_branch", nullable = false, length = 255)
    private String targetBranch;

    @Column(name = "state", nullable = false, length = 32)
    private String state;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GitHubPullRequest() {
    }

    public GitHubPullRequest(
            UUID id,
            Tenant tenant,
            GitHubRepository repository,
            int githubPrNumber,
            String headSha,
            String baseSha,
            String sourceBranch,
            String targetBranch,
            String state
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.repository = Objects.requireNonNull(repository);
        this.githubPrNumber = githubPrNumber;
        this.headSha = Objects.requireNonNull(headSha);
        this.baseSha = Objects.requireNonNull(baseSha);
        this.sourceBranch = Objects.requireNonNull(sourceBranch);
        this.targetBranch = Objects.requireNonNull(targetBranch);
        this.state = Objects.requireNonNull(state);
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Tenant getTenant() {
        return tenant;
    }

    public GitHubRepository getRepository() {
        return repository;
    }

    public int getGithubPrNumber() {
        return githubPrNumber;
    }

    public String getHeadSha() {
        return headSha;
    }

    public String getBaseSha() {
        return baseSha;
    }

    public String getSourceBranch() {
        return sourceBranch;
    }

    public String getTargetBranch() {
        return targetBranch;
    }

    public String getState() {
        return state;
    }

    public void updateHeadAndState(String headSha, String baseSha, String state) {
        this.headSha = Objects.requireNonNull(headSha);
        this.baseSha = Objects.requireNonNull(baseSha);
        this.state = Objects.requireNonNull(state);
    }
}
