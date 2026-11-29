# PHANTOM Enterprise Reliability Command Center (M10.1)

## 1. Architecture & Navigation

The React 19 + TypeScript 5.7 + Vite 7 Command Center (`frontend/`) exposes PHANTOM's control-plane capabilities inside a persistent, responsive application shell (`src/components/shell/AppShell.tsx`) with collapsible sidebar navigation, breadcrumbs, tenant/environment selectors, notifications, and OIDC session controls:

- **OVERVIEW**: `Dashboard`
- **INFRASTRUCTURE**: `Digital Twin`, `Dependencies`, `Blast Radius`, `Connectors`
- **RELIABILITY**: `Simulations`, `Experiments`
- **GOVERNANCE**: `Approvals`, `Safety Policies`, `Audit & Security`

## 2. Design System

- **Dark-first charcoal/navy palette** (`src/styles/tokens.css`, `src/styles/global.css`): `#080b10` canvas, `#0e131a` surface, `#141b24` elevated surface, `#e8eef5` primary text, semantic status accents (`telemetry` green, `warning` amber, `critical` red, `info` cyan).
- **Reusable Primitives** (`src/components/ui/Primitives.tsx`): `Panel`, `MetricCard`, `StatusBadge`, `EmptyState`, `LoadingSkeleton`, `toneForCriticality`, `toneForLifecycle`.

## 3. Screen-to-API Mapping

| Screen | Backend Endpoints Integrated |
| :--- | :--- |
| **Auth & Context** | `GET /api/v1/health`, `GET /api/v1/me`, `GET /api/v1/me/memberships`, `GET /api/v1/roles` |
| **Dashboard & Digital Twin** | `GET /api/v1/projects/{id}/topologies`, `GET /api/v1/topologies/{id}`, `/nodes`, `/edges`, `/snapshots`, `/reconciliations` |
| **Dependencies** | `POST /api/v1/topologies/{id}/analysis/dependencies`, `GET /components/{id}/exposure`, `POST /analysis/single-points-of-failure` |
| **Blast Radius** | `POST /api/v1/topologies/{id}/analysis/blast-radius` |
| **Simulations** | `GET/POST /api/v1/topologies/{id}/scenarios`, `POST /scenarios/{id}/simulate`, `GET /simulations/{runId}/results` |
| **Experiments / Approvals / Policies** | `GET/PUT /api/v1/safety-policy`, `/environments/{id}/safety-policy`, `POST/GET /topologies/{id}/experiments/**` (`evaluate`, `approvals`, `revoke`, `authorize-execution`) |
| **Audit & Security** | `GET /api/v1/topologies/{id}/experiments/{expId}/audit-events` |

## 4. Authentication & Demo Mode

- **OIDC PKCE (`src/auth/oidcClient.ts`, `src/auth/apiClient.ts`)**: Uses Authorization Code + PKCE (`S256`) with **in-memory** access tokens (never `localStorage`), no hardcoded secrets, no fake production login, and automatic session clearing on `401` or token expiration.
- **Demo Mode (`src/data/demoFixtures.ts`)**: Explicit, opt-in `DEMO MODE` banner with synthetic fixtures strictly isolated from live API calls. Never silently falls back from failed live requests.

## 5. Known Backend Integration Gaps

1. **`GET /api/v1/projects` & `GET /api/v1/environments`**: Not yet implemented; live mode accepts a Project UUID or Topology UUID to load topologies.
2. **`GET /api/v1/connectors` & connector event APIs**: Connectors currently authenticate over `/pcp/v1/**` (mTLS only); no human-accessible REST listing endpoint exists yet.
3. **`GET /api/v1/rbac/audit-events`**: Only experiment-scoped audit events are exposed via REST; tenant-wide RBAC audit listing is not yet exposed.
4. **`GET /api/v1/topologies/{id}/experiments` (list)**: Only single-experiment retrieval (`GET .../experiments/{expId}`) exists on the backend.
