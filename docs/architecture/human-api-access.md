# Unified Human API Access & Authorization Hardening (M9.4)

## 1. Authentication Boundaries

PHANTOM enforces three strictly separated authentication channels:

| Channel | Mechanism | Routes | Cross-Impersonation Guard |
| :--- | :--- | :--- | :--- |
| **Human Users** | OIDC JWT (`Authorization: Bearer`) validated for RS256 signature, `iss`, `aud`, `exp`, `nbf`, mapped by `(issuer, subject)` | `/api/v1/me/**`, `/api/v1/tenants/**`, `/api/v1/roles/**`, `/api/v1/safety-policy`, `/api/v1/environments/*/safety-policy`, `/api/v1/topologies/*/experiments/**`, plus hybrid human/connector Digital Twin, Analysis & Simulation routes | `HumanIdentityService` rejects non-`JwtAuthenticationToken` principals; `/pcp/v1/**` ignores JWTs and requires X.509 mTLS |
| **Customer Connectors** | mTLS X.509 client certificate (`jakarta.servlet.request.X509Certificate`), SHA-256 fingerprint bound to `(tenant_id, environment_id)` | `/pcp/v1/**` and Digital Twin / Analysis / Simulation routes | `@Order(3)` human-only routes reject connector certificates (`401`); connectors cannot access `/api/v1/me/**`, `/api/v1/tenants/**`, `/api/v1/safety-policy`, or `/api/v1/topologies/*/experiments/**` |
| **GitHub App** | GitHub App JWT + webhook HMAC-SHA256 signature (`X-Hub-Signature-256`) | `/api/v1/integrations/github/**` | Validated by `GitHubWebhookSignatureVerifier` before deserialization |

## 2. Spring Security Filter-Chain Boundaries (`SecurityConfiguration`)

1. `@Order(1)` `/pcp/v1/**`: Connector mTLS channel (stateless, no OAuth2 Resource Server).
2. `@Order(2)` `/api/v1/health`, `/actuator/health/**`, `/api/v1/integrations/github/**`: Public health & HMAC-verified GitHub webhooks.
3. `@Order(3)` `/api/v1/me/**`, `/api/v1/tenants/**`, `/api/v1/roles/**`, `/api/v1/safety-policy`, `/api/v1/environments/*/safety-policy`, `/api/v1/topologies/*/experiments/**`: Human-only OIDC JWT required (`authenticated()`).
4. `@Order(4)` `/api/v1/projects/*/topologies/**`, `/api/v1/topologies/**`: Hybrid Human OIDC JWT / Connector mTLS (`oauth2ResourceServer().jwt()` validates any Bearer token before reaching controllers; `DigitalTwinAuthorizationService` enforces either OIDC + RBAC or mTLS connector binding).
5. `@Order(5)` `/api/v1/**`: Deny-by-default fallback (`denyAll()`), preventing accidental catch-all exposure.

When `phantom.security.oidc.issuer-uri` and `phantom.security.oidc.jwk-set-uri` are both blank, `JwtDecoder` fails closed on every token.

## 3. Human API Authorization & RBAC Permission Mapping

| API Group | Endpoints | Required Permission |
| :--- | :--- | :--- |
| **Identity & RBAC** | `GET /api/v1/me`, `GET /api/v1/me/memberships`, `GET /api/v1/roles` | Authenticated active `PhantomUser` |
| **Membership & Role Admin** | `GET/PUT /api/v1/tenants/{id}/members/**` | `membership.manage`, `role.manage` |
| **Digital Twin Read** | `GET` topologies, nodes, edges, observations, snapshots, reconciliations | `topology.read` |
| **Digital Twin Write & Reconcile** | `POST/PATCH/DELETE` topologies, nodes, edges, observations, snapshots, reconciliations | `topology.manage` |
| **Dependency, Blast-Radius & SPOF** | `POST /analysis/blast-radius`, `POST /analysis/dependencies`, `GET /components/{id}/exposure`, `POST /analysis/single-points-of-failure` | `topology.read` |
| **Simulation Read** | `GET` scenarios, simulation runs, simulation results | `topology.read` |
| **Simulation Create & Run** | `POST /scenarios`, `POST /scenarios/{id}/simulate` | `simulation.create` |
| **Safety Policies** | `GET/PUT /safety-policy`, `/environments/{id}/safety-policy` | `policy.read`, `policy.manage` |
| **Experiment Governance** | `POST/GET` experiments, evaluate, approvals, revoke, authorize contract, audit | `experiment.create`, `experiment.read`, `experiment.evaluate`, `experiment.approve`, `experiment.reject`, `experiment.revoke_approval`, `experiment.authorize_execution`, `audit.read` |

## 4. Tenant, Environment & Audit Isolation

- Every human request resolves `PhantomUser` via `(issuer, subject)` and requires an `ACTIVE` `TenantMembership` for `X-Phantom-Tenant-Id`. Suspended or revoked memberships and deactivated users are denied (`403`).
- Service methods (`DigitalTwinService`, `TopologyReconciliationService`, `BlastRadiusAnalysisService`, `ReliabilitySimulationService`, `ChaosGovernanceService`) scope all repository queries by `auth.tenantId()`.
- Connector principals remain bound to their single `environmentId` via `auth.requireEnvironmentAccess(...)`.
- `AuthorizedTenantContext.actorIdentity()` records `"user:" + actorUserId` for human actions and `"connector:" + connectorId` for connector actions. `RbacAuditEvent` logs authorization outcomes (`ALLOWED` / `DENIED`) without logging tokens or secrets.

## 5. Frontend Authentication Configuration

The React frontend (`frontend/src/auth/`) provides an OIDC Authorization Code + PKCE foundation:
- `frontend/src/auth/oidcClient.ts`: PKCE S256 redirect login/logout, session expiration listeners, and **in-memory** access token storage (never `localStorage`).
- `frontend/src/auth/apiClient.ts`: Attaches `Authorization: Bearer` and `X-Phantom-Tenant-Id`, clears expired sessions on `401`, and surfaces `403` permission errors.
- **Required environment variables** (no hardcoded client IDs or secrets):
  - `VITE_OIDC_ISSUER`
  - `VITE_OIDC_CLIENT_ID`
  - `VITE_OIDC_REDIRECT_URI`
  - `VITE_OIDC_AUDIENCE` (optional, e.g. `phantom-api`)
  - `VITE_API_BASE_URL`

## 6. Staging / Production OIDC Configuration

Backend (`control-plane/phantom-api`):
- Set `PHANTOM_OIDC_ISSUER_URI` (e.g. `https://login.example.com/oauth2/default`)
- Optionally set `PHANTOM_OIDC_JWK_SET_URI` (defaults to `<issuer-uri>/.well-known/jwks.json`)
- Set `phantom.security.oidc.accepted-audiences` (default `phantom-api`)
- Register external `(issuer, subject)` mappings in `external_identities` and assign tenant roles in `tenant_memberships`.
