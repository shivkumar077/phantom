-- PHANTOM Reliability Scenario Simulation Engine (Milestone 9.1)
-- Establishes non-destructive scenario definitions, immutable simulation runs
-- (SIMULATION_ONLY), and structured impact records referencing exact topology snapshots.

CREATE TABLE reliability_scenarios (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    environment_id   UUID         NOT NULL,
    topology_id      UUID         NOT NULL,
    name             VARCHAR(160) NOT NULL,
    description      TEXT         NULL,
    failure_type     VARCHAR(48)  NOT NULL,
    target_node_id   UUID         NOT NULL,
    parameters_json  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    severity         VARCHAR(32)  NOT NULL,
    scenario_version BIGINT       NOT NULL DEFAULT 1,
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by       VARCHAR(160) NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_reliability_scenarios PRIMARY KEY (id),
    CONSTRAINT fk_scenarios_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_scenarios_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_scenarios_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT fk_scenarios_target_node
        FOREIGN KEY (target_node_id, topology_id, tenant_id)
            REFERENCES topology_nodes (id, topology_id, tenant_id),
    CONSTRAINT uq_reliability_scenarios_topology_name UNIQUE (topology_id, name),
    CONSTRAINT uq_reliability_scenarios_id_topology_tenant UNIQUE (id, topology_id, tenant_id),
    CONSTRAINT chk_scenarios_failure_type CHECK (failure_type IN (
        'POD_FAILURE', 'NODE_FAILURE', 'DATABASE_UNAVAILABLE', 'SERVICE_UNAVAILABLE',
        'NETWORK_PARTITION', 'INCREASED_LATENCY', 'STORAGE_UNAVAILABLE'
    )),
    CONSTRAINT chk_scenarios_severity CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'UNKNOWN')),
    CONSTRAINT chk_scenarios_version CHECK (scenario_version >= 1),
    CONSTRAINT chk_scenarios_params_object CHECK (jsonb_typeof(parameters_json) = 'object')
);

CREATE INDEX idx_reliability_scenarios_tenant_topology
    ON reliability_scenarios (tenant_id, topology_id);

CREATE TABLE simulation_runs (
    id                  UUID         NOT NULL,
    tenant_id           UUID         NOT NULL,
    environment_id      UUID         NOT NULL,
    topology_id         UUID         NOT NULL,
    scenario_id         UUID         NOT NULL,
    scenario_version    BIGINT       NOT NULL,
    snapshot_id         UUID         NOT NULL,
    snapshot_version    BIGINT       NOT NULL,
    idempotency_key     VARCHAR(128) NOT NULL,
    status              VARCHAR(32)  NOT NULL,
    engine_version      VARCHAR(32)  NOT NULL,
    parameters_digest   VARCHAR(64)  NOT NULL,
    simulation_mode     VARCHAR(32)  NOT NULL DEFAULT 'SIMULATION_ONLY',
    max_depth           INTEGER      NOT NULL,
    max_visited_nodes   INTEGER      NOT NULL,
    truncated           BOOLEAN      NOT NULL DEFAULT FALSE,
    result_summary_json JSONB        NOT NULL DEFAULT '{}'::jsonb,
    failure_diagnostics TEXT         NULL,
    started_at          TIMESTAMPTZ  NOT NULL,
    completed_at        TIMESTAMPTZ  NULL,
    CONSTRAINT pk_simulation_runs PRIMARY KEY (id),
    CONSTRAINT fk_sim_runs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_sim_runs_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_sim_runs_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT fk_sim_runs_scenario
        FOREIGN KEY (scenario_id, topology_id, tenant_id)
            REFERENCES reliability_scenarios (id, topology_id, tenant_id),
    CONSTRAINT fk_sim_runs_snapshot FOREIGN KEY (snapshot_id) REFERENCES topology_snapshots (id),
    CONSTRAINT uq_simulation_runs_tenant_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT chk_sim_runs_status CHECK (status IN (
        'QUEUED', 'VALIDATING', 'RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED', 'CANCELLED'
    )),
    CONSTRAINT chk_sim_runs_mode CHECK (simulation_mode = 'SIMULATION_ONLY'),
    CONSTRAINT chk_sim_runs_summary_object CHECK (jsonb_typeof(result_summary_json) = 'object')
);

CREATE INDEX idx_simulation_runs_tenant_topology
    ON simulation_runs (tenant_id, topology_id, started_at DESC);

CREATE TABLE simulation_impact_records (
    id                    UUID         NOT NULL,
    simulation_run_id     UUID         NOT NULL,
    affected_node_id      UUID         NOT NULL,
    external_resource_id  VARCHAR(255) NOT NULL,
    display_name          VARCHAR(160) NOT NULL,
    component_type        VARCHAR(48)  NOT NULL,
    criticality           VARCHAR(32)  NOT NULL,
    impact_tier           VARCHAR(32)  NOT NULL,
    impact_classification VARCHAR(48)  NOT NULL,
    depth                 INTEGER      NOT NULL,
    uncertain             BOOLEAN      NOT NULL,
    dependency_path_json  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    CONSTRAINT pk_simulation_impact_records PRIMARY KEY (id),
    CONSTRAINT fk_sim_impact_run FOREIGN KEY (simulation_run_id) REFERENCES simulation_runs (id),
    CONSTRAINT chk_sim_impact_tier CHECK (impact_tier IN ('DIRECT', 'INDIRECT')),
    CONSTRAINT chk_sim_impact_depth CHECK (depth >= 1),
    CONSTRAINT chk_sim_impact_path_array CHECK (jsonb_typeof(dependency_path_json) = 'array')
);

CREATE INDEX idx_simulation_impact_run ON simulation_impact_records (simulation_run_id);

-- Enforce immutability of terminal simulation runs (COMPLETED, PARTIAL, FAILED, CANCELLED)
CREATE OR REPLACE FUNCTION prevent_terminal_simulation_run_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.status IN ('COMPLETED', 'PARTIAL', 'FAILED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Simulation run % is in terminal state % and immutable', OLD.id, OLD.status
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_simulation_runs_immutable
    BEFORE UPDATE OR DELETE ON simulation_runs
    FOR EACH ROW
    EXECUTE FUNCTION prevent_terminal_simulation_run_mutation();
