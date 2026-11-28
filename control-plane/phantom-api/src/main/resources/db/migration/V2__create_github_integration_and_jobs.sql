-- PHANTOM GitHub App Integration & Durable Execution Jobs (Milestone 5)

CREATE TABLE github_installations (
    id                      UUID         NOT NULL,
    tenant_id               UUID         NOT NULL,
    github_installation_id  BIGINT       NOT NULL,
    account_login           VARCHAR(160) NOT NULL,
    account_type            VARCHAR(32)  NOT NULL,
    status                  VARCHAR(32)  NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_github_installations PRIMARY KEY (id),
    CONSTRAINT fk_github_installations_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT uq_github_installations_gh_id UNIQUE (github_installation_id),
    CONSTRAINT uq_github_installations_id_tenant UNIQUE (id, tenant_id),
    CONSTRAINT chk_github_installations_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED'))
);

CREATE INDEX idx_github_installations_tenant_id ON github_installations (tenant_id);

CREATE TABLE github_repositories (
    id                    UUID         NOT NULL,
    tenant_id             UUID         NOT NULL,
    installation_id       UUID         NOT NULL,
    github_repository_id  BIGINT       NOT NULL,
    owner_login           VARCHAR(160) NOT NULL,
    repository_name       VARCHAR(160) NOT NULL,
    default_branch        VARCHAR(160) NOT NULL,
    visibility            VARCHAR(32)  NOT NULL,
    status                VARCHAR(32)  NOT NULL,
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_github_repositories PRIMARY KEY (id),
    CONSTRAINT fk_github_repositories_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_github_repositories_installation_tenant
        FOREIGN KEY (installation_id, tenant_id) REFERENCES github_installations (id, tenant_id),
    CONSTRAINT uq_github_repositories_gh_id UNIQUE (github_repository_id),
    CONSTRAINT uq_github_repositories_id_tenant UNIQUE (id, tenant_id),
    CONSTRAINT chk_github_repositories_status CHECK (status IN ('ACTIVE', 'REMOVED'))
);

CREATE INDEX idx_github_repositories_tenant_id ON github_repositories (tenant_id);
CREATE INDEX idx_github_repositories_installation_id ON github_repositories (installation_id);

CREATE TABLE github_pull_requests (
    id                UUID         NOT NULL,
    tenant_id         UUID         NOT NULL,
    repository_id     UUID         NOT NULL,
    github_pr_number  INTEGER      NOT NULL,
    head_sha          VARCHAR(64)  NOT NULL,
    base_sha          VARCHAR(64)  NOT NULL,
    source_branch     VARCHAR(255) NOT NULL,
    target_branch     VARCHAR(255) NOT NULL,
    state             VARCHAR(32)  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_github_pull_requests PRIMARY KEY (id),
    CONSTRAINT fk_github_prs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_github_prs_repo_tenant
        FOREIGN KEY (repository_id, tenant_id) REFERENCES github_repositories (id, tenant_id),
    CONSTRAINT uq_github_prs_repo_number UNIQUE (repository_id, github_pr_number)
);

CREATE INDEX idx_github_prs_tenant_id ON github_pull_requests (tenant_id);

CREATE TABLE github_webhook_events (
    id                 UUID         NOT NULL,
    delivery_id        VARCHAR(128) NOT NULL,
    event_type         VARCHAR(64)  NOT NULL,
    installation_id    BIGINT       NULL,
    repository_id      BIGINT       NULL,
    received_at        TIMESTAMPTZ  NOT NULL,
    processed_at       TIMESTAMPTZ  NULL,
    processing_status  VARCHAR(32)  NOT NULL,
    attempt_count      INTEGER      NOT NULL,
    failure_category   VARCHAR(64)  NULL,
    CONSTRAINT pk_github_webhook_events PRIMARY KEY (id),
    CONSTRAINT uq_github_webhook_events_delivery_id UNIQUE (delivery_id),
    CONSTRAINT chk_github_webhook_status
        CHECK (processing_status IN ('RECEIVED', 'PROCESSED', 'IGNORED', 'FAILED'))
);

CREATE INDEX idx_github_webhook_events_status ON github_webhook_events (processing_status);

CREATE TABLE execution_jobs (
    id                            UUID         NOT NULL,
    tenant_id                     UUID         NOT NULL,
    project_id                    UUID         NULL,
    repository_id                 UUID         NOT NULL,
    pull_request_number           INTEGER      NULL,
    commit_sha                    VARCHAR(64)  NOT NULL,
    base_sha                      VARCHAR(64)  NULL,
    execution_profile             VARCHAR(64)  NOT NULL,
    job_status                    VARCHAR(32)  NOT NULL,
    is_fork_pr                    BOOLEAN      NOT NULL,
    privileged_execution_allowed  BOOLEAN      NOT NULL,
    correlation_id                VARCHAR(128) NOT NULL,
    idempotency_key               VARCHAR(255) NOT NULL,
    created_at                    TIMESTAMPTZ  NOT NULL,
    updated_at                    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_execution_jobs PRIMARY KEY (id),
    CONSTRAINT fk_execution_jobs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_execution_jobs_project_tenant
        FOREIGN KEY (project_id, tenant_id) REFERENCES projects (id, tenant_id),
    CONSTRAINT fk_execution_jobs_repo_tenant
        FOREIGN KEY (repository_id, tenant_id) REFERENCES github_repositories (id, tenant_id),
    CONSTRAINT uq_execution_jobs_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT chk_execution_jobs_status
        CHECK (job_status IN ('QUEUED', 'DISPATCHED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_execution_jobs_tenant_id ON execution_jobs (tenant_id);
CREATE INDEX idx_execution_jobs_repo_commit ON execution_jobs (repository_id, commit_sha);
