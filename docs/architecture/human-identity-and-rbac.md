# Human Identity, OIDC Authentication & Enterprise RBAC (M9.3)

## Overview

Milestone 9.3 introduces enterprise human authentication and tenant-scoped Role-Based Access Control (RBAC) for the PHANTOM control plane while preserving existing customer-side connector mTLS (`/pcp/v1/**`), Digital Twin mTLS APIs, and GitHub webhook HMAC verification (`/api/v1/webhooks/github`).

## 1. Authentication & OIDC Resource Server

- **Spring Security OAuth2 Resource Server (`SecurityConfiguration`)**:
  - `@Order(1)` `/pcp/v1/**`: Outbound connector mTLS channel (stateless, no JWT).
  - `@Order(2)` `/api/v1/health`, `/actuator/health/**`, `/api/v1/webhooks/github`: Public health and HMAC-verified webhooks.
  - `@Order(3)` `/api/v1/me/**`, `/api/v1/tenants/**`, `/api/v1/roles/**`, `/api/v1/safety-policy`, `/api/v1/environments/*/safety-policy`, `/api/v1/topologies/*/experiments/**`: Requires valid OIDC JWT Bearer authentication.
  - `@Order(4)` `/api/v1/**`: Preserves existing mTLS-authenticated Digital Twin, Dependency Intelligence, and Reliability Simulation endpoints.
- **JWT Validation (`OidcSecurityProperties` + `SecurityConfiguration.jwtDecoder`)**:
  - Validates RS256/JWK signatures via `NimbusJwtDecoder`.
  - Validates `iss` (`JwtIssuerValidator`), `aud` (`AudienceValidator` against `phantom.security.oidc.accepted-audiences`), and `exp`/`nbf` (`JwtTimestampValidator`).
  - **Fail-Closed Default**: When neither `phantom.security.oidc.issuer-uri` nor `jwk-set-uri` is configured, `JwtDecoder` rejects all tokens.
- **Channel Separation**: `HumanIdentityService.resolveAuthenticatedUser` requires `JwtAuthenticationToken` with authenticated status and non-blank `iss` and `sub` claims. Connector identities or non-JWT tokens cannot impersonate human principals.

## 2. Human Identity & Tenant Membership Model (`V11`)

- **`phantom_users`**: Internal human user records (`id`, `display_name`, `email`, `active`).
- **`external_identities`**: Maps `(issuer, subject)` with `UNIQUE (issuer, subject)` to a `PhantomUser`. Email is never used as a sole identity key.
- **`tenant_memberships` & `tenant_membership_roles`**: Binds a `PhantomUser` to a `Tenant` with lifecycle status (`ACTIVE`, `SUSPENDED`, `REVOKED`) and assigned `RbacRole`s.
- **`rbac_audit_events`**: Append-only RBAC audit log protected by PostgreSQL trigger `trg_rbac_audit_events_immutable` blocking `UPDATE` and `DELETE`.

## 3. Roles & Permissions

Seeded system roles in `V11__create_human_identity_and_rbac_tables.sql`:

| Role | Key Capabilities |
| :--- | :--- |
| `TENANT_OWNER` | Full tenant, membership, role, policy, experiment, simulation, and audit permissions |
| `TENANT_ADMIN` | Membership, role, policy, topology, simulation, and experiment read/audit permissions |
| `PLATFORM_ENGINEER` | Topology, simulation, policy read, and experiment creation/evaluation |
| `RELIABILITY_ENGINEER` | Simulation, experiment creation/evaluation, approval/rejection/revocation, and execution authorization |
| `AUDITOR` | Read-only access to topologies, policies, experiments, and audit events |
| `VIEWER` | Read-only access to topologies, policies, and experiments |

## 4. Governance Integration & Identity APIs

- **`ChaosGovernanceService` & `ChaosGovernanceController`**:
  - Every governance operation authenticates the caller via `HumanIdentityService.authorizeTenantAction`, enforcing tenant membership and specific permissions (`policy.read`, `policy.manage`, `experiment.create`, `experiment.read`, `experiment.evaluate`, `experiment.approve`, `experiment.reject`, `experiment.revoke_approval`, `experiment.authorize_execution`, `audit.read`).
  - Caller-supplied `approverIdentity` and `revokedBy` fields were removed from `ApprovalDecisionRequest` and `RevokeApprovalRequest`; all creator, approver, revoker, and audit actor identities are derived server-side as `"user:" + principal.userId()`.
- **`IdentityRbacController`**:
  - `GET /api/v1/me` — Current authenticated `PhantomUser` profile.
  - `GET /api/v1/me/memberships` — Current user's tenant memberships, roles, and effective permissions.
  - `GET /api/v1/tenants/{tenantId}/members` — List tenant members (requires `membership.manage`).
  - `PUT /api/v1/tenants/{tenantId}/members/{membershipId}/roles` — Assign roles (requires `role.manage`).
  - `PUT /api/v1/tenants/{tenantId}/members/{membershipId}/status` — Update membership status (requires `membership.manage`).
  - `GET /api/v1/roles` — List available roles and their permissions.
