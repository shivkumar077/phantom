-- PHANTOM Chaos Experiment Governance & Safety Engine (Milestone 9.2)
-- Establishes safety policies, chaos experiment proposals, immutable version history,
-- policy/risk evaluations, approvals, immutable execution authorization contracts
-- (GOVERNANCE_ONLY), and append-only audit events.

CREATE TABLE experiment_safety_policies (
    id                             UUID          NOT NULL,
    tenant_id                      UUID          NOT NULL,
    environment_id                 UUID          NULL,
    policy_version                 BIGINT        NOT NULL DEFAULT 1,
    enabled                        BOOLEAN       NOT NULL DEFAULT TRUE,
    prohibit_production            BOOLEAN       NOT NULL DEFAULT TRUE,
    allowed_environment_types_json JSONB         NOT NULL DEFAULT '["DEVELOPMENT","STAGING"]'::jsonb,
    allowed_failure_types_json     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    allowed_component_types_json   JSONB         NOT NULL DEFAULT '[]'::jsonb,
    restricted_component_types_json JSONB        NOT NULL DEFAULT '[]'::jsonb,
    excluded_resource_ids_json     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    max_duration_seconds           INTEGER       NOT NULL,
    max_affected_resources         INTEGER       NOT NULL,
    max_blast_radius_score         NUMERIC(5, 2) NOT NULL,
    min_approvers                  INTEGER       NOT NULL DEFAULT 1,
    allow_self_approval            BOOLEAN       NOT NULL DEFAULT FALSE,
    require_recovery_plan          BOOLEAN       NOT NULL DEFAULT TRUE,
    require_maintenance_window     BOOLEAN       NOT NULL DEFAULT FALSE,
    block_stale_topology           BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at                     TIMESTAMPTZ   NOT NULL,
    updated_at                     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT pk_experiment_safety_policies PRIMARY KEY (id),
    CONSTRAINT fk_safety_policies_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_safety_policies_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT chk_safety_policies_limits CHECK (
        max_duration_seconds > 0 AND max_affected_resources >= 0
        AND max_blast_radius_score >= 0 AND max_blast_radius_score <= 100
        AND min_approvers >= 1
    )
);

CREATE UNIQUE INDEX uq_safety_policy_tenant_default
    ON experiment_safety_policies (tenant_id) WHERE environment_id IS NULL;
CREATE UNIQUE INDEX uq_safety_policy_tenant_env
    ON experiment_safety_policies (tenant_id, environment_id) WHERE environment_id IS NOT NULL;

CREATE TABLE chaos_experiments (
    id                           UUID          NOT NULL,
    tenant_id                    UUID          NOT NULL,
    environment_id               UUID          NOT NULL,
    topology_id                  UUID          NOT NULL,
    snapshot_id                  UUID          NOT NULL,
    target_node_id               UUID          NOT NULL,
    simulation_run_id            UUID          NULL,
    name                         VARCHAR(160)  NOT NULL,
    description                  TEXT          NULL,
    failure_type                 VARCHAR(48)   NOT NULL,
    parameters_json              JSONB         NOT NULL DEFAULT '{}'::jsonb,
    requested_duration_seconds   INTEGER       NOT NULL,
    requested_blast_radius_limit INTEGER       NOT NULL,
    risk_classification          VARCHAR(32)   NOT NULL,
    risk_score                   NUMERIC(5, 2) NOT NULL DEFAULT 0.00,
    creator_identity             VARCHAR(160)  NOT NULL,
    experiment_version           BIGINT        NOT NULL DEFAULT 1,
    lifecycle_state              VARCHAR(32)   NOT NULL,
    maintenance_window_start     TIMESTAMPTZ   NULL,
    maintenance_window_end       TIMESTAMPTZ   NULL,
    recovery_plan_json           JSONB         NOT NULL DEFAULT '{}'::jsonb,
    abort_conditions_json        JSONB         NOT NULL DEFAULT '[]'::jsonb,
    version                      BIGINT        NOT NULL DEFAULT 0,
    created_at                   TIMESTAMPTZ   NOT NULL,
    updated_at                   TIMESTAMPTZ   NOT NULL,
    CONSTRAINT pk_chaos_experiments PRIMARY KEY (id),
    CONSTRAINT fk_experiments_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_experiments_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_experiments_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT fk_experiments_snapshot FOREIGN KEY (snapshot_id) REFERENCES topology_snapshots (id),
    CONSTRAINT fk_experiments_target_node
        FOREIGN KEY (target_node_id, topology_id, tenant_id)
            REFERENCES topology_nodes (id, topology_id, tenant_id),
    CONSTRAINT fk_experiments_sim_run FOREIGN KEY (simulation_run_id) REFERENCES simulation_runs (id),
    CONSTRAINT uq_experiments_id_tenant UNIQUE (id, tenant_id),
    CONSTRAINT chk_experiments_state CHECK (lifecycle_state IN (
        'DRAFT', 'PROPOSED', 'VALIDATING', 'AWAITING_APPROVAL', 'APPROVED',
        'REJECTED', 'EXPIRED', 'CANCELLED', 'READY_FOR_EXECUTION',
        'EXECUTING', 'ABORT_REQUESTED', 'ABORTED', 'COMPLETED', 'FAILED'
    )),
    CONSTRAINT chk_experiments_duration CHECK (requested_duration_seconds > 0),
    CONSTRAINT chk_experiments_blast_limit CHECK (requested_blast_radius_limit >= 0)
);

CREATE INDEX idx_chaos_experiments_tenant_topology
    ON chaos_experiments (tenant_id, topology_id, created_at DESC);

CREATE TABLE experiment_versions (
    id                           UUID         NOT NULL,
    tenant_id                    UUID         NOT NULL,
    experiment_id                UUID         NOT NULL,
    version_number               BIGINT       NOT NULL,
    failure_type                 VARCHAR(48)  NOT NULL,
    target_node_id               UUID         NOT NULL,
    parameters_json              JSONB        NOT NULL DEFAULT '{}'::jsonb,
    requested_duration_seconds   INTEGER      NOT NULL,
    requested_blast_radius_limit INTEGER      NOT NULL,
    recovery_plan_json           JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at                   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_experiment_versions PRIMARY KEY (id),
    CONSTRAINT fk_exp_versions_exp_tenant
        FOREIGN KEY (experiment_id, tenant_id) REFERENCES chaos_experiments (id, tenant_id),
    CONSTRAINT uq_exp_versions_exp_num UNIQUE (experiment_id, version_number)
);

CREATE TABLE experiment_policy_evaluations (
    id                    UUID          NOT NULL,
    tenant_id             UUID          NOT NULL,
    experiment_id         UUID          NOT NULL,
    experiment_version    BIGINT        NOT NULL,
    policy_id             UUID          NULL,
    policy_version        BIGINT        NULL,
    decision              VARCHAR(32)   NOT NULL,
    risk_score            NUMERIC(5, 2) NOT NULL,
    risk_classification   VARCHAR(32)   NOT NULL,
    blocking_reasons_json JSONB         NOT NULL DEFAULT '[]'::jsonb,
    warnings_json         JSONB         NOT NULL DEFAULT '[]'::jsonb,
    risk_factors_json     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    evaluated_at          TIMESTAMPTZ   NOT NULL,
    CONSTRAINT pk_experiment_policy_evaluations PRIMARY KEY (id),
    CONSTRAINT fk_policy_evals_exp_tenant
        FOREIGN KEY (experiment_id, tenant_id) REFERENCES chaos_experiments (id, tenant_id),
    CONSTRAINT chk_policy_evals_decision CHECK (decision IN ('ALLOW', 'DENY'))
);

CREATE INDEX idx_policy_evals_exp ON experiment_policy_evaluations (experiment_id, evaluated_at DESC);

CREATE TABLE experiment_approvals (
    id                 UUID         NOT NULL,
    tenant_id          UUID         NOT NULL,
    experiment_id      UUID         NOT NULL,
    experiment_version BIGINT       NOT NULL,
    approver_identity  VARCHAR(160) NOT NULL,
    decision           VARCHAR(32)  NOT NULL,
    comments           TEXT         NULL,
    approval_scope     VARCHAR(64)  NOT NULL,
    expires_at         TIMESTAMPTZ  NOT NULL,
    revoked            BOOLEAN      NOT NULL DEFAULT FALSE,
    revoked_by         VARCHAR(160) NULL,
    revoked_at         TIMESTAMPTZ  NULL,
    revocation_reason  VARCHAR(255) NULL,
    decided_at         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_experiment_approvals PRIMARY KEY (id),
    CONSTRAINT fk_exp_approvals_exp_tenant
        FOREIGN KEY (experiment_id, tenant_id) REFERENCES chaos_experiments (id, tenant_id),
    CONSTRAINT uq_exp_approvals_ver_approver UNIQUE (experiment_id, experiment_version, approver_identity),
    CONSTRAINT chk_exp_approvals_decision CHECK (decision IN ('APPROVED', 'REJECTED'))
);

CREATE INDEX idx_exp_approvals_exp ON experiment_approvals (experiment_id, experiment_version);

CREATE TABLE experiment_execution_contracts (
    id                   UUID         NOT NULL,
    tenant_id            UUID         NOT NULL,
    environment_id       UUID         NOT NULL,
    experiment_id        UUID         NOT NULL,
    experiment_version   BIGINT       NOT NULL,
    target_node_id       UUID         NOT NULL,
    failure_type         VARCHAR(48)  NOT NULL,
    parameters_json      JSONB        NOT NULL DEFAULT '{}'::jsonb,
    max_duration_seconds INTEGER      NOT NULL,
    max_blast_radius     INTEGER      NOT NULL,
    approval_ids_json    JSONB        NOT NULL DEFAULT '[]'::jsonb,
    policy_id            UUID         NOT NULL,
    policy_version       BIGINT       NOT NULL,
    snapshot_id          UUID         NOT NULL,
    snapshot_version     BIGINT       NOT NULL,
    issued_at            TIMESTAMPTZ  NOT NULL,
    expires_at           TIMESTAMPTZ  NOT NULL,
    nonce                VARCHAR(64)  NOT NULL,
    abort_conditions_json JSONB       NOT NULL DEFAULT '[]'::jsonb,
    recovery_plan_json   JSONB        NOT NULL DEFAULT '{}'::jsonb,
    contract_digest      VARCHAR(64)  NOT NULL,
    governance_mode      VARCHAR(32)  NOT NULL DEFAULT 'GOVERNANCE_ONLY',
    CONSTRAINT pk_experiment_execution_contracts PRIMARY KEY (id),
    CONSTRAINT fk_exec_contracts_exp_tenant
        FOREIGN KEY (experiment_id, tenant_id) REFERENCES chaos_experiments (id, tenant_id),
    CONSTRAINT uq_exec_contracts_nonce UNIQUE (nonce),
    CONSTRAINT chk_exec_contracts_mode CHECK (governance_mode = 'GOVERNANCE_ONLY')
);

CREATE TABLE experiment_audit_events (
    id                 UUID         NOT NULL,
    tenant_id          UUID         NOT NULL,
    experiment_id      UUID         NOT NULL,
    experiment_version BIGINT       NOT NULL,
    event_type         VARCHAR(64)  NOT NULL,
    actor_identity     VARCHAR(160) NOT NULL,
    from_state         VARCHAR(32)  NULL,
    to_state           VARCHAR(32)  NULL,
    summary            VARCHAR(512) NOT NULL,
    details_json       JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_experiment_audit_events PRIMARY KEY (id),
    CONSTRAINT fk_exp_audit_exp_tenant
        FOREIGN KEY (experiment_id, tenant_id) REFERENCES chaos_experiments (id, tenant_id)
);

CREATE INDEX idx_exp_audit_exp ON experiment_audit_events (experiment_id, created_at ASC);

CREATE OR REPLACE FUNCTION prevent_experiment_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'experiment_audit_events is append-only and immutable'
        USING ERRCODE = 'check_violation';
END;
$$;

CREATE TRIGGER trg_experiment_audit_events_immutable
    BEFORE UPDATE OR DELETE ON experiment_audit_events
    FOR EACH ROW
    EXECUTE FUNCTION prevent_experiment_audit_mutation();
