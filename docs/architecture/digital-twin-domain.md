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

## 4. Tenant Authentication, Authorization & Invariants

1. **Authenticated Principal & Header Semantics:** `X-Phantom-Tenant-Id` is treated strictly as a **tenant-selection input**, never as proof of authorization. Every Digital Twin endpoint authenticates the caller via `DigitalTwinAuthorizationService` using the platform's existing mTLS X.509 `Connector` certificate infrastructure (`ConnectorRepository`), failing closed with `401 Unauthorized` on missing/expired/unregistered/revoked certificates and `403 Forbidden` if `X-Phantom-Tenant-Id` is missing, does not match the authenticated connector's `tenantId`, or if the caller attempts cross-environment access (`environmentId` mismatch).
   - **Current Limitation:** PHANTOM does not yet include an end-user OIDC/JWT or user-tenant-membership subsystem. Until user authentication is added in a future milestone, Digital Twin APIs are authorized exclusively for enrolled mTLS connector principals.
2. **Composite Foreign Keys (Database Level):** `topologies`, `topology_nodes`, `topology_edges`, `topology_snapshots`, and `topology_observations` use composite foreign keys referencing `(id, tenant_id)` and `(id, project_id, environment_id, tenant_id)` so cross-tenant or cross-project/environment references are rejected in PostgreSQL.
3. **Secret Hygiene:** `TopologyMetadataSanitizer` rejects keys/values matching passwords, tokens, private keys, or database connection strings (`jdbc:`, `postgres://`, etc.). `V6__harden_digital_twin_integrity.sql` adds PostgreSQL `CHECK (jsonb_typeof(...) = 'object')` and non-blank text checks.

---

## 5. Snapshot Consistency, Concurrency & Immutability

- **Strategy:** `topology_snapshots` stores summary counts and metadata, while `topology_snapshot_nodes` and `topology_snapshot_edges` store lightweight relational projections with a SHA-256 `metadata_digest` per node.
- **Concurrent Versioning:** `DigitalTwinService.createSnapshot` acquires a `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) lock on the parent `Topology` row (`TopologyRepository.findByIdAndTenantIdForUpdate`) before reading nodes/edges and allocating `version_number`. This serializes concurrent snapshot creation per topology within a single ACID transaction.
- **Immutability Enforcement:**
  - **Application Level:** `@PreUpdate` and `@PreRemove` on `TopologySnapshot`, plus `@PrePersist`, `@PreUpdate`, and `@PreRemove` on `TopologySnapshotNode` and `TopologySnapshotEdge`, reject any mutation or child insertion/deletion once `SnapshotStatus == FINALIZED`.
  - **Database Level (`V6`):** PostgreSQL triggers `trg_topology_snapshots_immutable`, `trg_topology_snapshot_nodes_immutable`, and `trg_topology_snapshot_edges_immutable` block `UPDATE`, `DELETE`, and child `INSERT` against `FINALIZED` snapshots even via native SQL or bulk JPQL. *(Note: Trigger enforcement is pending live PostgreSQL verification when Docker is available.)*

---

## 6. Observation vs. Canonical Topology

`topology_observations` is strictly separated from `topology_nodes` and `topology_edges`. Recording an observation **never** silently mutates canonical topology state. Customer-side observation collection and idempotent batch ingestion (`M8.2.1`) are documented in [infrastructure-ingestion.md](infrastructure-ingestion.md), and deterministic reconciliation into canonical topology state (`M8.2.3`) is documented in [topology-reconciliation.md](topology-reconciliation.md).

---

## 7. Known Limitations & Future Graph Engine

- Graph traversal, blast-radius analysis, exposure scoring, and structural SPOF candidate detection (`M8.3`) are documented in [dependency-intelligence.md](dependency-intelligence.md).
- PostgreSQL serves as the canonical system of record; a dedicated graph database is not used in M8.x.
- `X-Phantom-Tenant-Id` header scoping will be superseded by authenticated tenant claims when control-plane user/OIDC authentication is introduced.
