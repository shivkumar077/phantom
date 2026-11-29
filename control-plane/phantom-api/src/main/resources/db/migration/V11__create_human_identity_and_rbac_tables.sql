-- PHANTOM Human Identity, OIDC Mapping & Enterprise RBAC (Milestone 9.3)
-- Establishes users, (issuer, subject) external identity mappings, tenant memberships,
-- roles, permissions, role-permission mappings, membership-role assignments, and immutable RBAC audit events.

CREATE TABLE phantom_users (
    id           UUID         NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    email        VARCHAR(255) NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_phantom_users PRIMARY KEY (id)
);

CREATE TABLE external_identities (
    id         UUID         NOT NULL,
    user_id    UUID         NOT NULL,
    issuer     VARCHAR(512) NOT NULL,
    subject    VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_external_identities PRIMARY KEY (id),
    CONSTRAINT fk_ext_identities_user FOREIGN KEY (user_id) REFERENCES phantom_users (id),
    CONSTRAINT uq_external_identities_issuer_subject UNIQUE (issuer, subject)
);

CREATE INDEX idx_external_identities_user_id ON external_identities (user_id);

CREATE TABLE rbac_permissions (
    id          UUID         NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description VARCHAR(255) NOT NULL,
    CONSTRAINT pk_rbac_permissions PRIMARY KEY (id),
    CONSTRAINT uq_rbac_permissions_name UNIQUE (name)
);

CREATE TABLE rbac_roles (
    id          UUID         NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description VARCHAR(255) NOT NULL,
    system_role BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT pk_rbac_roles PRIMARY KEY (id),
    CONSTRAINT uq_rbac_roles_name UNIQUE (name)
);

CREATE TABLE rbac_role_permissions (
    role_id       UUID NOT NULL,
    permission_id UUID NOT NULL,
    CONSTRAINT pk_rbac_role_permissions PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_role_perms_role FOREIGN KEY (role_id) REFERENCES rbac_roles (id),
    CONSTRAINT fk_role_perms_perm FOREIGN KEY (permission_id) REFERENCES rbac_permissions (id)
);

CREATE TABLE tenant_memberships (
    id         UUID        NOT NULL,
    tenant_id  UUID        NOT NULL,
    user_id    UUID        NOT NULL,
    status     VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_tenant_memberships PRIMARY KEY (id),
    CONSTRAINT fk_memberships_tenant FOREIGN KEY (tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_memberships_user FOREIGN KEY (user_id) REFERENCES phantom_users (id),
    CONSTRAINT uq_tenant_memberships_tenant_user UNIQUE (tenant_id, user_id),
    CONSTRAINT chk_tenant_memberships_status CHECK (status IN ('ACTIVE', 'SUSPENDED', 'REVOKED'))
);

CREATE INDEX idx_tenant_memberships_user ON tenant_memberships (user_id);

CREATE TABLE tenant_membership_roles (
    membership_id UUID NOT NULL,
    role_id       UUID NOT NULL,
    CONSTRAINT pk_tenant_membership_roles PRIMARY KEY (membership_id, role_id),
    CONSTRAINT fk_membership_roles_membership FOREIGN KEY (membership_id) REFERENCES tenant_memberships (id),
    CONSTRAINT fk_membership_roles_role FOREIGN KEY (role_id) REFERENCES rbac_roles (id)
);

CREATE TABLE rbac_audit_events (
    id              UUID         NOT NULL,
    tenant_id       UUID         NULL,
    actor_user_id   UUID         NULL,
    action          VARCHAR(64)  NOT NULL,
    target_resource VARCHAR(255) NOT NULL,
    outcome         VARCHAR(32)  NOT NULL,
    details_json    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_rbac_audit_events PRIMARY KEY (id),
    CONSTRAINT chk_rbac_audit_outcome CHECK (outcome IN ('ALLOWED', 'DENIED', 'ERROR'))
);

CREATE INDEX idx_rbac_audit_tenant_created ON rbac_audit_events (tenant_id, created_at DESC);

CREATE OR REPLACE FUNCTION prevent_rbac_audit_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'rbac_audit_events is append-only and immutable'
        USING ERRCODE = 'check_violation';
END;
$$;

CREATE TRIGGER trg_rbac_audit_events_immutable
    BEFORE UPDATE OR DELETE ON rbac_audit_events
    FOR EACH ROW
    EXECUTE FUNCTION prevent_rbac_audit_mutation();

-- Seed canonical permissions
INSERT INTO rbac_permissions (id, name, description) VALUES
    ('10000000-0000-0000-0000-000000000001', 'tenant.read', 'Read tenant metadata'),
    ('10000000-0000-0000-0000-000000000002', 'tenant.manage', 'Manage tenant settings'),
    ('10000000-0000-0000-0000-000000000003', 'project.read', 'Read project metadata'),
    ('10000000-0000-0000-0000-000000000004', 'project.manage', 'Create and update projects'),
    ('10000000-0000-0000-0000-000000000005', 'topology.read', 'Read Digital Twin topologies and analysis'),
    ('10000000-0000-0000-0000-000000000006', 'topology.manage', 'Modify Digital Twin topologies and reconcile'),
    ('10000000-0000-0000-0000-000000000007', 'simulation.create', 'Run reliability scenario simulations'),
    ('10000000-0000-0000-0000-000000000008', 'experiment.create', 'Propose chaos experiments'),
    ('10000000-0000-0000-0000-000000000009', 'experiment.read', 'Read chaos experiment proposals'),
    ('10000000-0000-0000-0000-000000000010', 'experiment.approve', 'Approve chaos experiments'),
    ('10000000-0000-0000-0000-000000000011', 'experiment.reject', 'Reject chaos experiments'),
    ('10000000-0000-0000-0000-000000000012', 'experiment.revoke_approval', 'Revoke chaos experiment approvals'),
    ('10000000-0000-0000-0000-000000000013', 'policy.read', 'Read experiment safety policies'),
    ('10000000-0000-0000-0000-000000000014', 'policy.manage', 'Create and update experiment safety policies'),
    ('10000000-0000-0000-0000-000000000015', 'audit.read', 'Read governance and RBAC audit logs'),
    ('10000000-0000-0000-0000-000000000016', 'membership.manage', 'Manage tenant memberships'),
    ('10000000-0000-0000-0000-000000000017', 'role.manage', 'Assign and revoke tenant roles');

-- Seed default roles
INSERT INTO rbac_roles (id, name, description, system_role) VALUES
    ('20000000-0000-0000-0000-000000000001', 'TENANT_OWNER', 'Full tenant ownership and governance authority', TRUE),
    ('20000000-0000-0000-0000-000000000002', 'TENANT_ADMIN', 'Tenant administration excluding billing/owner transfer', TRUE),
    ('20000000-0000-0000-0000-000000000003', 'PLATFORM_ENGINEER', 'Manages topologies, simulations, and experiment proposals', TRUE),
    ('20000000-0000-0000-0000-000000000004', 'RELIABILITY_ENGINEER', 'Runs simulations and approves/revokes reliability experiments', TRUE),
    ('20000000-0000-0000-0000-000000000005', 'AUDITOR', 'Read-only access to topologies, policies, and audit trails', TRUE),
    ('20000000-0000-0000-0000-000000000006', 'VIEWER', 'Read-only access to topologies and experiments', TRUE);

-- TENANT_OWNER -> all 17 permissions
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000001', id FROM rbac_permissions;

-- TENANT_ADMIN -> all except tenant.manage
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000002', id FROM rbac_permissions WHERE name <> 'tenant.manage';

-- PLATFORM_ENGINEER
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000003', id FROM rbac_permissions
WHERE name IN ('tenant.read', 'project.read', 'project.manage', 'topology.read', 'topology.manage',
               'simulation.create', 'experiment.create', 'experiment.read', 'policy.read', 'audit.read');

-- RELIABILITY_ENGINEER
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000004', id FROM rbac_permissions
WHERE name IN ('tenant.read', 'project.read', 'topology.read', 'simulation.create', 'experiment.create',
               'experiment.read', 'experiment.approve', 'experiment.reject', 'experiment.revoke_approval',
               'policy.read', 'audit.read');

-- AUDITOR
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000005', id FROM rbac_permissions
WHERE name IN ('tenant.read', 'project.read', 'topology.read', 'experiment.read', 'policy.read', 'audit.read');

-- VIEWER
INSERT INTO rbac_role_permissions (role_id, permission_id)
SELECT '20000000-0000-0000-0000-000000000006', id FROM rbac_permissions
WHERE name IN ('tenant.read', 'project.read', 'topology.read', 'experiment.read', 'policy.read');
