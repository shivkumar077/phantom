-- PHANTOM Initial Domain Schema (Milestone 2)
-- Establishes tenants, projects, and execution_environments with strict
-- database-level referential integrity and tenant isolation constraints.

CREATE TABLE tenants (
    id          UUID         NOT NULL,
    name        VARCHAR(160) NOT NULL,
    slug        VARCHAR(100) NOT NULL,
    status      VARCHAR(32)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_tenants PRIMARY KEY (id),
    CONSTRAINT uq_tenants_slug UNIQUE (slug),
    CONSTRAINT chk_tenants_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

CREATE TABLE projects (
    id          UUID         NOT NULL,
    tenant_id   UUID         NOT NULL,
    name        VARCHAR(160) NOT NULL,
    slug        VARCHAR(100) NOT NULL,
    description TEXT         NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT fk_projects_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT uq_projects_tenant_slug UNIQUE (tenant_id, slug),
    CONSTRAINT uq_projects_id_tenant UNIQUE (id, tenant_id)
);

CREATE INDEX idx_projects_tenant_id ON projects (tenant_id);

CREATE TABLE execution_environments (
    id               UUID         NOT NULL,
    tenant_id        UUID         NOT NULL,
    project_id       UUID         NOT NULL,
    name             VARCHAR(160) NOT NULL,
    environment_type VARCHAR(32)  NOT NULL,
    status           VARCHAR(32)  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_execution_environments PRIMARY KEY (id),
    CONSTRAINT fk_execution_environments_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_execution_environments_project_tenant
        FOREIGN KEY (project_id, tenant_id) REFERENCES projects (id, tenant_id),
    CONSTRAINT uq_execution_environments_project_name UNIQUE (project_id, name),
    CONSTRAINT chk_execution_environments_type
        CHECK (environment_type IN ('DEVELOPMENT', 'STAGING', 'PRODUCTION')),
    CONSTRAINT chk_execution_environments_status
        CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE INDEX idx_execution_environments_tenant_id ON execution_environments (tenant_id);
CREATE INDEX idx_execution_environments_project_id ON execution_environments (project_id);
