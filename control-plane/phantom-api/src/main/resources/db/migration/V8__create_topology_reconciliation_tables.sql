-- PHANTOM Topology Reconciliation Engine (Milestone 8.2.3)
-- Extends node lifecycle states (STALE, MISSING) and edge relationship types (OWNS),
-- adds reconciliation/stale tracking columns, and creates durable reconciliation_runs.

ALTER TABLE topology_nodes
    DROP CONSTRAINT chk_topology_nodes_lifecycle_state;

ALTER TABLE topology_nodes
    ADD CONSTRAINT chk_topology_nodes_lifecycle_state
        CHECK (lifecycle_state IN (
            'ACTIVE', 'DEGRADED', 'INACTIVE', 'DECOMMISSIONED', 'STALE', 'MISSING', 'UNKNOWN'
        )),
    ADD COLUMN source_type        VARCHAR(32)  NULL,
    ADD COLUMN last_observed_at   TIMESTAMPTZ  NULL,
    ADD COLUMN last_reconciled_at TIMESTAMPTZ  NULL,
    ADD COLUMN stale_since        TIMESTAMPTZ  NULL,
    ADD COLUMN stale_reason       VARCHAR(255) NULL;

ALTER TABLE topology_edges
    DROP CONSTRAINT chk_topology_edges_type;

ALTER TABLE topology_edges
    ADD CONSTRAINT chk_topology_edges_type
        CHECK (relationship_type IN (
            'DEPENDS_ON', 'CALLS', 'CONNECTS_TO', 'READS_FROM', 'WRITES_TO',
            'PUBLISHES_TO', 'CONSUMES_FROM', 'HOSTED_ON', 'REPLICATES_TO',
            'ROUTES_TO', 'STORES_IN', 'BACKED_BY', 'OWNS'
        )),
    ADD COLUMN lifecycle_state  VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN last_observed_at TIMESTAMPTZ NULL,
    ADD COLUMN stale_since      TIMESTAMPTZ NULL,
    ADD CONSTRAINT chk_topology_edges_lifecycle_state
        CHECK (lifecycle_state IN ('ACTIVE', 'STALE', 'MISSING'));

CREATE TABLE reconciliation_runs (
    id                           UUID         NOT NULL,
    tenant_id                    UUID         NOT NULL,
    environment_id               UUID         NOT NULL,
    topology_id                  UUID         NOT NULL,
    batch_id                     UUID         NOT NULL,
    discovery_id                 UUID         NOT NULL,
    source_type                  VARCHAR(32)  NOT NULL,
    idempotency_key              VARCHAR(128) NOT NULL,
    status                       VARCHAR(32)  NOT NULL,
    complete_full_scan           BOOLEAN      NOT NULL DEFAULT FALSE,
    observations_examined        INTEGER      NOT NULL DEFAULT 0,
    nodes_created                INTEGER      NOT NULL DEFAULT 0,
    nodes_updated                INTEGER      NOT NULL DEFAULT 0,
    nodes_unchanged              INTEGER      NOT NULL DEFAULT 0,
    nodes_marked_stale           INTEGER      NOT NULL DEFAULT 0,
    edges_created                INTEGER      NOT NULL DEFAULT 0,
    edges_updated                INTEGER      NOT NULL DEFAULT 0,
    edges_unchanged              INTEGER      NOT NULL DEFAULT 0,
    edges_marked_stale           INTEGER      NOT NULL DEFAULT 0,
    unresolved_relationships     INTEGER      NOT NULL DEFAULT 0,
    conflicts_count              INTEGER      NOT NULL DEFAULT 0,
    snapshot_id                  UUID         NULL,
    failure_summary              TEXT         NULL,
    unresolved_diagnostics_json  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    started_at                   TIMESTAMPTZ  NOT NULL,
    completed_at                 TIMESTAMPTZ  NULL,
    CONSTRAINT pk_reconciliation_runs PRIMARY KEY (id),
    CONSTRAINT fk_reconciliation_runs_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_reconciliation_runs_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_reconciliation_runs_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT fk_reconciliation_runs_batch
        FOREIGN KEY (batch_id) REFERENCES discovery_ingestion_batches (id),
    CONSTRAINT fk_reconciliation_runs_snapshot
        FOREIGN KEY (snapshot_id) REFERENCES topology_snapshots (id),
    CONSTRAINT uq_reconciliation_runs_tenant_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT chk_reconciliation_runs_status CHECK (
        status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED', 'CANCELLED')
    ),
    CONSTRAINT chk_reconciliation_runs_diagnostics_array
        CHECK (jsonb_typeof(unresolved_diagnostics_json) = 'array')
);

CREATE INDEX idx_reconciliation_runs_tenant_topology
    ON reconciliation_runs (tenant_id, topology_id, started_at DESC);
