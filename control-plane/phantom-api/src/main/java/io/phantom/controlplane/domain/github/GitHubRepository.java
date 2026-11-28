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
@Table(name = "github_repositories")
public class GitHubRepository {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "installation_id", nullable = false, updatable = false)
    private GitHubInstallation installation;

    @Column(name = "github_repository_id", nullable = false, unique = true)
    private long githubRepositoryId;

    @Column(name = "owner_login", nullable = false, length = 160)
    private String ownerLogin;

    @Column(name = "repository_name", nullable = false, length = 160)
    private String repositoryName;

    @Column(name = "default_branch", nullable = false, length = 160)
    private String defaultBranch;

    @Column(name = "visibility", nullable = false, length = 32)
    private String visibility;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GitHubRepository() {
    }

    public GitHubRepository(
            UUID id,
            Tenant tenant,
            GitHubInstallation installation,
            long githubRepositoryId,
            String ownerLogin,
            String repositoryName,
            String defaultBranch,
            String visibility,
            String status
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.installation = Objects.requireNonNull(installation);
        this.githubRepositoryId = githubRepositoryId;
        this.ownerLogin = Objects.requireNonNull(ownerLogin);
        this.repositoryName = Objects.requireNonNull(repositoryName);
        this.defaultBranch = Objects.requireNonNull(defaultBranch);
        this.visibility = Objects.requireNonNull(visibility);
        this.status = Objects.requireNonNull(status);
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

    public GitHubInstallation getInstallation() {
        return installation;
    }

    public long getGithubRepositoryId() {
        return githubRepositoryId;
    }

    public String getOwnerLogin() {
        return ownerLogin;
    }

    public String getRepositoryName() {
        return repositoryName;
    }

    public String getDefaultBranch() {
        return defaultBranch;
    }

    public String getVisibility() {
        return visibility;
    }

    public String getStatus() {
        return status;
    }

    public void updateStatus(String status) {
        this.status = Objects.requireNonNull(status);
    }
}
