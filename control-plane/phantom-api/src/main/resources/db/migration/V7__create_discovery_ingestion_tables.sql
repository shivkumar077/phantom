-- PHANTOM Customer-Side Infrastructure Ingestion Foundation (Milestone 8.2.1)
-- Adds durable idempotent batch tracking and observation deduplication fields.

CREATE TABLE discovery_ingestion_batches (
    id                 UUID         NOT NULL,
    tenant_id          UUID         NOT NULL,
    environment_id     UUID         NOT NULL,
    connector_id       UUID         NOT NULL,
    discovery_id       UUID         NOT NULL,
    idempotency_key    VARCHAR(128) NOT NULL,
    source_type        VARCHAR(32)  NOT NULL,
    discovery_mode     VARCHAR(32)  NOT NULL,
    received_count     INTEGER      NOT NULL,
    accepted_count     INTEGER      NOT NULL,
    deduplicated_count INTEGER      NOT NULL,
    rejected_count     INTEGER      NOT NULL,
    status             VARCHAR(32)  NOT NULL,
    diagnostic_summary TEXT         NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_discovery_ingestion_batches PRIMARY KEY (id),
    CONSTRAINT fk_discovery_batches_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_discovery_batches_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_discovery_batches_connector FOREIGN KEY (connector_id) REFERENCES connectors (id),
    CONSTRAINT uq_discovery_batches_tenant_idempotency UNIQUE (tenant_id, idempotency_key),
    CONSTRAINT chk_discovery_batches_counts CHECK (
        received_count >= 0 AND accepted_count >= 0
        AND deduplicated_count >= 0 AND rejected_count >= 0
    ),
    CONSTRAINT chk_discovery_batches_source CHECK (
        source_type IN ('MANUAL', 'GITHUB', 'KUBERNETES', 'AWS', 'AZURE', 'GCP', 'OPEN_TELEMETRY', 'PROMETHEUS', 'OTHER')
    ),
    CONSTRAINT chk_discovery_batches_mode CHECK (discovery_mode IN ('FULL', 'INCREMENTAL')),
    CONSTRAINT chk_discovery_batches_status CHECK (status IN ('ACCEPTED', 'PARTIAL', 'REJECTED'))
);

CREATE INDEX idx_discovery_batches_tenant_env
    ON discovery_ingestion_batches (tenant_id, environment_id, created_at DESC);

ALTER TABLE topology_observations
    ADD COLUMN discovery_id            UUID         NULL,
    ADD COLUMN batch_id                UUID         NULL,
    ADD COLUMN observation_fingerprint VARCHAR(128) NULL,
    ADD COLUMN provenance              VARCHAR(48)  NOT NULL DEFAULT 'DIRECTLY_OBSERVED',
    ADD COLUMN display_name            VARCHAR(160) NULL,
    ADD COLUMN provider                VARCHAR(32)  NULL,
    ADD COLUMN region                  VARCHAR(64)  NULL,
    ADD COLUMN availability_zone       VARCHAR(64)  NULL,
    ADD COLUMN labels_json             JSONB        NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE topology_observations
    ADD CONSTRAINT fk_topology_observations_batch
        FOREIGN KEY (batch_id) REFERENCES discovery_ingestion_batches (id),
    ADD CONSTRAINT chk_topology_observations_provenance CHECK (
        provenance IN ('DIRECTLY_OBSERVED', 'EXPLICIT_CONFIG_RELATIONSHIP', 'INFERRED_RELATIONSHIP')
    ),
    ADD CONSTRAINT chk_topology_observations_labels_object CHECK (jsonb_typeof(labels_json) = 'object');

CREATE UNIQUE INDEX uq_topology_obs_tenant_env_fp
    ON topology_observations (tenant_id, environment_id, observation_source, resource_identifier, observation_fingerprint)
    WHERE observation_fingerprint IS NOT NULL;
