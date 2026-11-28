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
@Table(name = "github_installations")
public class GitHubInstallation {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false, updatable = false)
    private Tenant tenant;

    @Column(name = "github_installation_id", nullable = false, unique = true)
    private long githubInstallationId;

    @Column(name = "account_login", nullable = false, length = 160)
    private String accountLogin;

    @Column(name = "account_type", nullable = false, length = 32)
    private String accountType;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GitHubInstallation() {
    }

    public GitHubInstallation(
            UUID id,
            Tenant tenant,
            long githubInstallationId,
            String accountLogin,
            String accountType,
            String status
    ) {
        this.id = Objects.requireNonNull(id);
        this.tenant = Objects.requireNonNull(tenant);
        this.githubInstallationId = githubInstallationId;
        this.accountLogin = Objects.requireNonNull(accountLogin);
        this.accountType = Objects.requireNonNull(accountType);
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

    public long getGithubInstallationId() {
        return githubInstallationId;
    }

    public String getAccountLogin() {
        return accountLogin;
    }

    public String getAccountType() {
        return accountType;
    }

    public String getStatus() {
        return status;
    }

    public void updateStatus(String status) {
        this.status = Objects.requireNonNull(status);
    }
}
