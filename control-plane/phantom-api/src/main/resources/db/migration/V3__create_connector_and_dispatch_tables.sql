-- PHANTOM Connector Registry, Enrollment, Job Leasing, Events & Results (Milestone 6)

ALTER TABLE execution_environments
    ADD CONSTRAINT uq_execution_environments_id_tenant UNIQUE (id, tenant_id);

CREATE TABLE connectors (
    id                       UUID         NOT NULL,
    tenant_id                UUID         NOT NULL,
    project_id               UUID         NULL,
    environment_id           UUID         NOT NULL,
    certificate_fingerprint  VARCHAR(128) NULL,
    certificate_expires_at   TIMESTAMPTZ  NULL,
    public_key_base64        TEXT         NULL,
    key_algorithm            VARCHAR(32)  NULL,
    connector_version        VARCHAR(64)  NULL,
    protocol_version         VARCHAR(32)  NULL,
    status                   VARCHAR(32)  NOT NULL,
    capabilities             TEXT         NULL,
    last_heartbeat_at        TIMESTAMPTZ  NULL,
    created_at               TIMESTAMPTZ  NOT NULL,
    updated_at               TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_connectors PRIMARY KEY (id),
    CONSTRAINT fk_connectors_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_connectors_project_tenant
        FOREIGN KEY (project_id, tenant_id) REFERENCES projects (id, tenant_id),
    CONSTRAINT fk_connectors_environment_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT uq_connectors_cert_fingerprint UNIQUE (certificate_fingerprint),
    CONSTRAINT chk_connectors_status
        CHECK (status IN ('PENDING_ENROLLMENT', 'ACTIVE', 'DEGRADED', 'DISCONNECTED', 'REVOKED', 'QUARANTINED'))
);

CREATE INDEX idx_connectors_tenant_env ON connectors (tenant_id, environment_id);
CREATE INDEX idx_connectors_status ON connectors (status);

CREATE TABLE connector_enrollment_tokens (
    id                    UUID         NOT NULL,
    tenant_id             UUID         NOT NULL,
    environment_id        UUID         NOT NULL,
    token_hash            VARCHAR(128) NOT NULL,
    expires_at            TIMESTAMPTZ  NOT NULL,
    used_at               TIMESTAMPTZ  NULL,
    used_by_connector_id  UUID         NULL,
    created_at            TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_connector_enrollment_tokens PRIMARY KEY (id),
    CONSTRAINT fk_enroll_tokens_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_enroll_tokens_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_enroll_tokens_connector FOREIGN KEY (used_by_connector_id) REFERENCES connectors (id),
    CONSTRAINT uq_enroll_tokens_hash UNIQUE (token_hash)
);

ALTER TABLE execution_jobs
    ADD COLUMN environment_id UUID NULL,
    ADD COLUMN leased_by_connector_id UUID NULL,
    ADD COLUMN lease_expires_at TIMESTAMPTZ NULL,
    ADD COLUMN attempt_number INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN fencing_token BIGINT NOT NULL DEFAULT 0;

ALTER TABLE execution_jobs
    ADD CONSTRAINT fk_execution_jobs_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    ADD CONSTRAINT fk_execution_jobs_connector
        FOREIGN KEY (leased_by_connector_id) REFERENCES connectors (id);

ALTER TABLE execution_jobs DROP CONSTRAINT chk_execution_jobs_status;
ALTER TABLE execution_jobs
    ADD CONSTRAINT chk_execution_jobs_status
        CHECK (job_status IN (
            'QUEUED', 'DISPATCHED', 'ACCEPTED', 'PROVISIONING', 'RUNNING',
            'COLLECTING_RESULTS', 'COMPLETED', 'FAILED', 'REJECTED',
            'EXPIRED', 'CANCELLED', 'TIMED_OUT'
        ));

CREATE INDEX idx_execution_jobs_dispatch ON execution_jobs (tenant_id, environment_id, job_status, lease_expires_at);

CREATE TABLE execution_job_events (
    id               UUID         NOT NULL,
    job_id           UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    sequence_number  BIGINT       NOT NULL,
    attempt_number   INTEGER      NOT NULL,
    event_type       VARCHAR(64)  NOT NULL,
    message          VARCHAR(512) NOT NULL,
    occurred_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_execution_job_events PRIMARY KEY (id),
    CONSTRAINT fk_job_events_job FOREIGN KEY (job_id) REFERENCES execution_jobs (id),
    CONSTRAINT fk_job_events_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT uq_execution_job_events_job_seq UNIQUE (job_id, sequence_number)
);

CREATE TABLE execution_job_results (
    id                UUID        NOT NULL,
    job_id            UUID        NOT NULL,
    tenant_id         UUID        NOT NULL,
    attempt_number    INTEGER     NOT NULL,
    outcome           VARCHAR(64) NOT NULL,
    exit_code         INTEGER     NULL,
    started_at        TIMESTAMPTZ NULL,
    finished_at       TIMESTAMPTZ NULL,
    failure_category  VARCHAR(64) NULL,
    summary_metrics   TEXT        NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_execution_job_results PRIMARY KEY (id),
    CONSTRAINT fk_job_results_job FOREIGN KEY (job_id) REFERENCES execution_jobs (id),
    CONSTRAINT fk_job_results_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT uq_execution_job_results_job_attempt UNIQUE (job_id, attempt_number)
);

CREATE TABLE connector_audit_events (
    id            UUID         NOT NULL,
    tenant_id     UUID         NOT NULL,
    connector_id  UUID         NULL,
    event_type    VARCHAR(64)  NOT NULL,
    details       VARCHAR(512) NOT NULL,
    occurred_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_connector_audit_events PRIMARY KEY (id)
);

CREATE INDEX idx_connector_audit_tenant ON connector_audit_events (tenant_id, occurred_at);
