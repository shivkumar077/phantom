-- PHANTOM Digital Twin Infrastructure Domain Model (Milestone 8.1)
-- Establishes topologies, topology_nodes, topology_edges, topology_snapshots,
-- topology_snapshot_nodes, topology_snapshot_edges, and topology_observations
-- with strict tenant/project/environment composite foreign keys and invariants.

ALTER TABLE execution_environments
    ADD CONSTRAINT uq_execution_environments_id_project_tenant UNIQUE (id, project_id, tenant_id);

CREATE TABLE topologies (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    project_id       UUID         NOT NULL,
    environment_id   UUID         NOT NULL,
    name             VARCHAR(160) NOT NULL,
    description      TEXT         NULL,
    lifecycle_status VARCHAR(32)  NOT NULL,
    current_version  BIGINT       NOT NULL DEFAULT 1,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_topologies PRIMARY KEY (id),
    CONSTRAINT fk_topologies_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_topologies_project_tenant
        FOREIGN KEY (project_id, tenant_id) REFERENCES projects (id, tenant_id),
    CONSTRAINT fk_topologies_env_project_tenant
        FOREIGN KEY (environment_id, project_id, tenant_id)
            REFERENCES execution_environments (id, project_id, tenant_id),
    CONSTRAINT uq_topologies_env_name UNIQUE (environment_id, name),
    CONSTRAINT uq_topologies_id_tenant UNIQUE (id, tenant_id),
    CONSTRAINT uq_topologies_id_project_env_tenant UNIQUE (id, project_id, environment_id, tenant_id),
    CONSTRAINT chk_topologies_lifecycle_status
        CHECK (lifecycle_status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    CONSTRAINT chk_topologies_current_version CHECK (current_version >= 1)
);

CREATE INDEX idx_topologies_tenant_id ON topologies (tenant_id);
CREATE INDEX idx_topologies_tenant_project_env ON topologies (tenant_id, project_id, environment_id);

CREATE TABLE topology_nodes (
    id                   UUID         NOT NULL,
    tenant_id            UUID         NOT NULL,
    project_id           UUID         NOT NULL,
    environment_id       UUID         NOT NULL,
    topology_id          UUID         NOT NULL,
    external_resource_id VARCHAR(255) NOT NULL,
    display_name         VARCHAR(160) NOT NULL,
    component_type       VARCHAR(48)  NOT NULL,
    provider             VARCHAR(32)  NOT NULL,
    region               VARCHAR(64)  NULL,
    availability_zone    VARCHAR(64)  NULL,
    lifecycle_state      VARCHAR(32)  NOT NULL,
    criticality          VARCHAR(32)  NOT NULL,
    metadata_json        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    labels_json          JSONB        NOT NULL DEFAULT '{}'::jsonb,
    version              BIGINT       NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ  NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_topology_nodes PRIMARY KEY (id),
    CONSTRAINT fk_topology_nodes_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_topology_nodes_topology_scope
        FOREIGN KEY (topology_id, project_id, environment_id, tenant_id)
            REFERENCES topologies (id, project_id, environment_id, tenant_id),
    CONSTRAINT uq_topology_nodes_topology_ext_id UNIQUE (topology_id, external_resource_id),
    CONSTRAINT uq_topology_nodes_id_topology_tenant UNIQUE (id, topology_id, tenant_id),
    CONSTRAINT chk_topology_nodes_component_type
        CHECK (component_type IN (
            'APPLICATION', 'MICROSERVICE', 'API_GATEWAY', 'LOAD_BALANCER',
            'DATABASE', 'CACHE', 'MESSAGE_BROKER', 'MESSAGE_QUEUE',
            'CONTAINER', 'CONTAINER_CLUSTER', 'KUBERNETES_CLUSTER', 'KUBERNETES_NODE',
            'STORAGE', 'NETWORK', 'DNS', 'EXTERNAL_API', 'EXTERNAL_SERVICE',
            'COMPUTE_INSTANCE', 'UNKNOWN'
        )),
    CONSTRAINT chk_topology_nodes_provider
        CHECK (provider IN ('AWS', 'AZURE', 'GCP', 'KUBERNETES', 'GITHUB', 'ON_PREMISE', 'HYBRID', 'OTHER', 'UNKNOWN')),
    CONSTRAINT chk_topology_nodes_lifecycle_state
        CHECK (lifecycle_state IN ('ACTIVE', 'DEGRADED', 'INACTIVE', 'DECOMMISSIONED', 'UNKNOWN')),
    CONSTRAINT chk_topology_nodes_criticality
        CHECK (criticality IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'UNKNOWN'))
);

CREATE INDEX idx_topology_nodes_tenant_topology ON topology_nodes (tenant_id, topology_id);
CREATE INDEX idx_topology_nodes_tenant_type ON topology_nodes (tenant_id, component_type);

CREATE TABLE topology_edges (
    id                UUID          NOT NULL,
    tenant_id         UUID          NOT NULL,
    topology_id       UUID          NOT NULL,
    source_node_id    UUID          NOT NULL,
    target_node_id    UUID          NOT NULL,
    relationship_type VARCHAR(32)   NOT NULL,
    criticality       VARCHAR(32)   NOT NULL,
    provenance        VARCHAR(32)   NOT NULL,
    confidence_score  NUMERIC(5, 4) NULL,
    metadata_json     JSONB         NOT NULL DEFAULT '{}'::jsonb,
    version           BIGINT        NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ   NOT NULL,
    updated_at        TIMESTAMPTZ   NOT NULL,
    CONSTRAINT pk_topology_edges PRIMARY KEY (id),
    CONSTRAINT fk_topology_edges_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_topology_edges_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT fk_topology_edges_source_node
        FOREIGN KEY (source_node_id, topology_id, tenant_id)
            REFERENCES topology_nodes (id, topology_id, tenant_id),
    CONSTRAINT fk_topology_edges_target_node
        FOREIGN KEY (target_node_id, topology_id, tenant_id)
            REFERENCES topology_nodes (id, topology_id, tenant_id),
    CONSTRAINT chk_topology_edges_no_self_loop CHECK (source_node_id <> target_node_id),
    CONSTRAINT uq_topology_edges_unique_rel
        UNIQUE (topology_id, source_node_id, target_node_id, relationship_type),
    CONSTRAINT chk_topology_edges_type
        CHECK (relationship_type IN (
            'DEPENDS_ON', 'CALLS', 'CONNECTS_TO', 'READS_FROM', 'WRITES_TO',
            'PUBLISHES_TO', 'CONSUMES_FROM', 'HOSTED_ON', 'REPLICATES_TO',
            'ROUTES_TO', 'STORES_IN', 'BACKED_BY'
        )),
    CONSTRAINT chk_topology_edges_criticality
        CHECK (criticality IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'UNKNOWN')),
    CONSTRAINT chk_topology_edges_provenance
        CHECK (provenance IN ('MANUAL', 'OBSERVED', 'INFERRED', 'IMPORTED')),
    CONSTRAINT chk_topology_edges_confidence
        CHECK (confidence_score IS NULL OR (confidence_score >= 0.0000 AND confidence_score <= 1.0000))
);

CREATE INDEX idx_topology_edges_tenant_topology ON topology_edges (tenant_id, topology_id);
CREATE INDEX idx_topology_edges_source ON topology_edges (topology_id, source_node_id);
CREATE INDEX idx_topology_edges_target ON topology_edges (topology_id, target_node_id);

CREATE TABLE topology_snapshots (
    id                    UUID        NOT NULL,
    tenant_id             UUID        NOT NULL,
    topology_id           UUID        NOT NULL,
    version_number        BIGINT      NOT NULL,
    snapshot_status       VARCHAR(32) NOT NULL,
    provenance            VARCHAR(32) NOT NULL,
    summary_metadata_json JSONB       NOT NULL DEFAULT '{}'::jsonb,
    component_count       INTEGER     NOT NULL,
    relationship_count    INTEGER     NOT NULL,
    created_at            TIMESTAMPTZ NOT NULL,
    finalized_at          TIMESTAMPTZ NULL,
    CONSTRAINT pk_topology_snapshots PRIMARY KEY (id),
    CONSTRAINT fk_topology_snapshots_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_topology_snapshots_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT uq_topology_snapshots_topology_version UNIQUE (topology_id, version_number),
    CONSTRAINT chk_topology_snapshots_version CHECK (version_number >= 1),
    CONSTRAINT chk_topology_snapshots_status
        CHECK (snapshot_status IN ('PENDING', 'FINALIZED', 'SUPERSEDED')),
    CONSTRAINT chk_topology_snapshots_provenance
        CHECK (provenance IN ('MANUAL', 'OBSERVED', 'INFERRED', 'IMPORTED')),
    CONSTRAINT chk_topology_snapshots_counts
        CHECK (component_count >= 0 AND relationship_count >= 0)
);

CREATE INDEX idx_topology_snapshots_tenant_topology
    ON topology_snapshots (tenant_id, topology_id, version_number DESC);

CREATE TABLE topology_snapshot_nodes (
    id                   UUID         NOT NULL,
    snapshot_id          UUID         NOT NULL,
    node_id              UUID         NOT NULL,
    external_resource_id VARCHAR(255) NOT NULL,
    display_name         VARCHAR(160) NOT NULL,
    component_type       VARCHAR(48)  NOT NULL,
    provider             VARCHAR(32)  NOT NULL,
    region               VARCHAR(64)  NULL,
    availability_zone    VARCHAR(64)  NULL,
    lifecycle_state      VARCHAR(32)  NOT NULL,
    criticality          VARCHAR(32)  NOT NULL,
    metadata_digest      VARCHAR(64)  NOT NULL,
    CONSTRAINT pk_topology_snapshot_nodes PRIMARY KEY (id),
    CONSTRAINT fk_snapshot_nodes_snapshot
        FOREIGN KEY (snapshot_id) REFERENCES topology_snapshots (id) ON DELETE CASCADE,
    CONSTRAINT uq_snapshot_nodes_snapshot_node UNIQUE (snapshot_id, node_id)
);

CREATE INDEX idx_topology_snapshot_nodes_snapshot ON topology_snapshot_nodes (snapshot_id);

CREATE TABLE topology_snapshot_edges (
    id                UUID          NOT NULL,
    snapshot_id       UUID          NOT NULL,
    edge_id           UUID          NOT NULL,
    source_node_id    UUID          NOT NULL,
    target_node_id    UUID          NOT NULL,
    relationship_type VARCHAR(32)   NOT NULL,
    criticality       VARCHAR(32)   NOT NULL,
    provenance        VARCHAR(32)   NOT NULL,
    confidence_score  NUMERIC(5, 4) NULL,
    CONSTRAINT pk_topology_snapshot_edges PRIMARY KEY (id),
    CONSTRAINT fk_snapshot_edges_snapshot
        FOREIGN KEY (snapshot_id) REFERENCES topology_snapshots (id) ON DELETE CASCADE,
    CONSTRAINT uq_snapshot_edges_snapshot_edge UNIQUE (snapshot_id, edge_id)
);

CREATE INDEX idx_topology_snapshot_edges_snapshot ON topology_snapshot_edges (snapshot_id);

CREATE TABLE topology_observations (
    id                      UUID          NOT NULL,
    tenant_id               UUID          NOT NULL,
    environment_id          UUID          NOT NULL,
    topology_id             UUID          NULL,
    resource_identifier     VARCHAR(255)  NOT NULL,
    observed_component_type VARCHAR(48)   NOT NULL,
    observation_source      VARCHAR(32)   NOT NULL,
    observed_state          VARCHAR(32)   NOT NULL,
    confidence              NUMERIC(5, 4) NOT NULL,
    observed_at             TIMESTAMPTZ   NOT NULL,
    received_at             TIMESTAMPTZ   NOT NULL,
    source_fingerprint      VARCHAR(128)  NULL,
    metadata_json           JSONB         NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT pk_topology_observations PRIMARY KEY (id),
    CONSTRAINT fk_topology_observations_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_topology_observations_env_tenant
        FOREIGN KEY (environment_id, tenant_id) REFERENCES execution_environments (id, tenant_id),
    CONSTRAINT fk_topology_observations_topology_tenant
        FOREIGN KEY (topology_id, tenant_id) REFERENCES topologies (id, tenant_id),
    CONSTRAINT chk_topology_observations_component_type
        CHECK (observed_component_type IN (
            'APPLICATION', 'MICROSERVICE', 'API_GATEWAY', 'LOAD_BALANCER',
            'DATABASE', 'CACHE', 'MESSAGE_BROKER', 'MESSAGE_QUEUE',
            'CONTAINER', 'CONTAINER_CLUSTER', 'KUBERNETES_CLUSTER', 'KUBERNETES_NODE',
            'STORAGE', 'NETWORK', 'DNS', 'EXTERNAL_API', 'EXTERNAL_SERVICE',
            'COMPUTE_INSTANCE', 'UNKNOWN'
        )),
    CONSTRAINT chk_topology_observations_source
        CHECK (observation_source IN (
            'MANUAL', 'GITHUB', 'KUBERNETES', 'AWS', 'AZURE', 'GCP',
            'OPEN_TELEMETRY', 'PROMETHEUS', 'OTHER'
        )),
    CONSTRAINT chk_topology_observations_state
        CHECK (observed_state IN ('ACTIVE', 'DEGRADED', 'INACTIVE', 'DECOMMISSIONED', 'UNKNOWN')),
    CONSTRAINT chk_topology_observations_confidence
        CHECK (confidence >= 0.0000 AND confidence <= 1.0000)
);

CREATE INDEX idx_topology_observations_tenant_env
    ON topology_observations (tenant_id, environment_id, observed_at DESC);
CREATE INDEX idx_topology_observations_tenant_topology
    ON topology_observations (tenant_id, topology_id);
CREATE INDEX idx_topology_observations_tenant_resource
    ON topology_observations (tenant_id, resource_identifier);
