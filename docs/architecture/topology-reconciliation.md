# PHANTOM Topology Reconciliation Engine (Milestone 8.2.3)

## 1. Purpose

The Topology Reconciliation Engine transforms untrusted, append-only infrastructure observations (`topology_observations` from `discovery_ingestion_batches`) into canonical, tenant-isolated Digital Twin graph state (`topology_nodes`, `topology_edges`, and immutable `topology_snapshots`) without destructive updates on partial scans.

---

## 2. Observation-to-Topology Data Flow

```mermaid
flowchart LR
    Obs["topology_observations (Batch)"] --> Partition["Partition by Provenance"]
    Partition -->|DIRECTLY_OBSERVED| Nodes["Node Reconciliation (Match / Create / Update / Restore)"]
    Partition -->|EXPLICIT_CONFIG_RELATIONSHIP| Edges["Edge Reconciliation (Validate Both Endpoints)"]
    Partition -->|INFERRED_RELATIONSHIP| Conflicts["Recorded as Conflict (Not Promoted)"]
    Nodes --> Stale{"Complete FULL Scan?"}
    Edges --> Stale
    Stale -->|Yes| MarkStale["Transition Missing Nodes/Edges to STALE"]
    Stale -->|No (PARTIAL / INCREMENTAL / FAILED)| Preserve["Preserve Existing Active State"]
    MarkStale --> Snap["Create Immutable Snapshot (Only if Changed)"]
    Preserve --> Snap
    Snap --> Run["Durable reconciliation_runs Record"]
```

---

## 3. Identity, Deduplication & Relationship Resolution

- **Deterministic Node Identity:** Canonical nodes are matched by `(topology_id, external_resource_id)` within the verified `(tenant_id, environment_id)` scope. Repeated observations update mutable metadata/state only when changed and never create duplicate nodes.
- **Relationship Resolution:** Explicit relationship observations (`OWNS`, `HOSTED_ON`, `ROUTES_TO`, `STORES_IN`, `BACKED_BY`, etc.) are resolved strictly against nodes in the same `(topology_id, tenant_id)`. Missing endpoints are recorded in `unresolved_diagnostics_json` without inventing edges. Inferred relationships are not promoted to confirmed canonical edges.

---

## 4. Safe Stale-Resource Policy

A resource is **never** deleted or marked `STALE` on `PARTIAL`, `INCREMENTAL`, `FAILED`, `CANCELLED`, or `TIMED_OUT` scans. Only when `completeFullScan == true`, `batch.discoveryMode == "FULL"`, `batch.status == "ACCEPTED"`, and `conflictsCount == 0` are absent `sourceType`-owned nodes/edges transitioned to `STALE` with `stale_since` and `stale_reason` recorded. A later observation automatically restores them to `ACTIVE`.

---

## 5. Concurrency, Idempotency & Snapshot Integration

- **Pessimistic Locking:** `TopologyReconciliationService.reconcileBatch` acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) on the target `Topology` row, serializing concurrent reconciliations and snapshot version allocation.
- **Idempotency:** `reconciliation_runs` enforces `uq_reconciliation_runs_tenant_idempotency UNIQUE (tenant_id, idempotency_key)`. Retries return `idempotentReplay = true` with zero duplicate mutations.
- **Snapshots:** Immutable `TopologySnapshot`s are created through the established `V6`-protected snapshot lifecycle **only** when at least one node or edge changed.

---

## 6. Deferred Capabilities

- Graph traversal, blast-radius scoring, and failure-propagation simulation (deferred to M8.3+).
- Automated reconciliation scheduling on batch ingestion (currently triggered via tenant-authorized `POST /api/v1/topologies/{topologyId}/reconciliations`).
