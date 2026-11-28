# PHANTOM Digital Twin — Infrastructure Domain Model (Milestone 8.1)

## 1. Purpose

The PHANTOM Digital Twin maintains a continuously versioned, tenant-isolated model of a customer's infrastructure so future milestones can reason about component dependencies, blast radius, and controlled failure propagation without exfiltrating credentials, secrets, or proprietary source code.

**Milestone 8.1 Scope:** Establishes the canonical domain model, PostgreSQL + Flyway persistence foundation, tenant-scoped services, and initial REST API contracts.

---

## 2. Implemented vs. Planned Capabilities

| Capability | Status in M8.1 | Notes |
| --- | --- | --- |
| Canonical topology, node, and directed edge model | **Implemented** | PostgreSQL `V5__create_digital_twin_tables.sql` + JPA entities |
| Versioned immutable topology snapshots | **Implemented** | `topology_snapshots` + `topology_snapshot_nodes` / `topology_snapshot_edges` |
| Separated infrastructure observations | **Implemented** | Append-only `topology_observations` table & API |
| Secret-hygiene metadata validation | **Implemented** | `TopologyMetadataSanitizer` fails closed on credential/DSN patterns |
| Tenant-scoped REST API (`/api/v1/...`) | **Implemented** | `DigitalTwinController` + `X-Phantom-Tenant-Id` header |
| Graph simulation & failure propagation engine | **Planned (M8.2+)** | Not implemented yet |
| Live AWS / Azure / GCP / K8s / OTel discovery | **Planned (M8.3+)** | Enum values exist in `ObservationSource`; live integrations are not active |
| Frontend Digital Twin visualization | **Planned (M9+)** | Not implemented yet |

---

## 3. Domain Entities & Database Model

```mermaid
erDiagram
    TENANTS ||--o{ PROJECTS : owns
    PROJECTS ||--o{ EXECUTION_ENVIRONMENTS : contains
    EXECUTION_ENVIRONMENTS ||--o{ TOPOLOGIES : scopes
    TOPOLOGIES ||--o{ TOPOLOGY_NODES : contains
    TOPOLOGIES ||--o{ TOPOLOGY_EDGES : connects
    TOPOLOGIES ||--o{ TOPOLOGY_SNAPSHOTS : versions
    TOPOLOGY_SNAPSHOTS ||--o{ TOPOLOGY_SNAPSHOT_NODES : captures
    TOPOLOGY_SNAPSHOTS ||--o{ TOPOLOGY_SNAPSHOT_EDGES : captures
    EXECUTION_ENVIRONMENTS ||--o{ TOPOLOGY_OBSERVATIONS : records
```

- **`topologies`:** Versioned graph scoped to `(tenant_id, project_id, environment_id)`. Supports multiple named topologies per environment (`UNIQUE (environment_id, name)`), lifecycle status (`DRAFT`, `ACTIVE`, `ARCHIVED`), `current_version`, and `@Version` optimistic locking.
- **`topology_nodes`:** Typed infrastructure components (`ComponentType`: 19 types including `MICROSERVICE`, `DATABASE`, `KUBERNETES_CLUSTER`, `API_GATEWAY`, etc.) with `external_resource_id` uniqueness per topology, provider, region/AZ, lifecycle state, criticality, and sanitized `JSONB` metadata/labels.
- **`topology_edges`:** Directed relationships (`RelationshipType`: 12 types including `DEPENDS_ON`, `CALLS`, `READS_FROM`, `WRITES_TO`, `HOSTED_ON`, etc.) with `provenance`, optional bounded `confidence_score` (`0.0000`–`1.0000`), and database-enforced `source_node_id <> target_node_id`.
- **`topology_snapshots`, `topology_snapshot_nodes`, `topology_snapshot_edges`:** Monotonically versioned point-in-time topology captures.
- **`topology_observations`:** Append-only observed facts from `ObservationSource` (`MANUAL`, `GITHUB`, `KUBERNETES`, `AWS`, `AZURE`, `GCP`, `OPEN_TELEMETRY`, `PROMETHEUS`, `OTHER`) with bounded `confidence`, `observed_at`, `received_at`, and `source_fingerprint`.

---

## 4. Tenant Isolation & Invariants

1. **Composite Foreign Keys:** `topologies`, `topology_nodes`, `topology_edges`, `topology_snapshots`, and `topology_observations` use composite foreign keys referencing `(id, tenant_id)` and `(id, project_id, environment_id, tenant_id)` so cross-tenant or cross-project/environment references are rejected at both the application and PostgreSQL levels.
2. **Tenant-Scoped Queries:** All repository queries filter explicitly by `tenantId`. Requests missing `X-Phantom-Tenant-Id` fail closed with `400 Bad Request`.
3. **Secret Hygiene:** `TopologyMetadataSanitizer` rejects keys/values matching passwords, tokens, private keys, or database connection strings (`jdbc:`, `postgres://`, etc.).

---

## 5. Snapshot Consistency & Trade-Offs

- **Strategy:** Instead of duplicating full `JSONB` node metadata blobs in every snapshot, `topology_snapshots` stores summary counts and metadata, while `topology_snapshot_nodes` and `topology_snapshot_edges` store lightweight relational projections with a SHA-256 `metadata_digest` per node.
- **Immutability:** Once finalized (`SnapshotStatus.FINALIZED`), `@PreUpdate` and domain guards reject any subsequent mutation.
- **Trade-Off:** Relational snapshot projections allow SQL querying of historical graph structure and component counts without JSONB bloat, at the cost of extra rows per snapshot. If full historical metadata attribute diffs are needed later, a content-addressed `metadata_blobs` table keyed by `metadata_digest` can be added without breaking this schema.

---

## 6. Observation vs. Canonical Topology

`topology_observations` is strictly separated from `topology_nodes` and `topology_edges`. Recording an observation **never** silently mutates canonical topology state. Reconciliation/promotion from observations into canonical topology updates is deferred to a future milestone.

---

## 7. Known Limitations & Future Graph Engine

- No graph traversal, blast-radius scoring, or failure-propagation simulation engine is implemented in M8.1.
- PostgreSQL serves as the canonical system of record; a dedicated graph engine (or in-memory adjacency projection for simulation) will be evaluated in M8.2+.
- `X-Phantom-Tenant-Id` header scoping will be superseded by authenticated tenant claims when control-plane user/OIDC authentication is introduced.
