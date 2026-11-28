# PHANTOM Customer-Side Infrastructure Ingestion Framework (Milestone 8.2.1)

## 1. Purpose

The infrastructure ingestion framework enables PHANTOM's customer-side Java connector to perform **read-only**, least-privilege discovery inside private customer infrastructure, normalize and filter observations locally, and stream bounded, idempotent batches to PHANTOM SaaS over the existing mTLS-authenticated PCP v1 transport.

---

## 2. Architecture Flow

```mermaid
flowchart LR
    Infra["Customer Infrastructure"] --> Adapter["DiscoveryAdapter (Read-Only)"]
    Adapter --> Norm["NormalizedObservation"]
    Norm --> Filter["ObservationMetadataFilter (Secret & PII Filtering)"]
    Filter --> Transport["Authenticated Connector Transport (mTLS / PCP v1)"]
    Transport --> API["PHANTOM Ingestion API (/pcp/v1/discovery/observations)"]
    API --> Obs["Topology Observations (PostgreSQL V7)"]
```

### Trust Boundary Placement
- **Inside Customer Infrastructure (`execution/connector/connector-discovery/`):**
  - `DiscoveryAdapter`, `DiscoveryAdapterRegistry`, `DiscoveryContext`, `DiscoveryScheduler`
  - `NormalizedObservation`, `ObservationMetadataFilter` (using `CredentialRedactor`)
  - Local discovery credentials and configuration never leave the customer perimeter.
- **PHANTOM SaaS Control Plane (`control-plane/phantom-api/`):**
  - `PcpController` (`/pcp/v1/discovery/observations`) + `ConnectorAuthenticationService` (mTLS X.509)
  - `DiscoveryIngestionService` + `DiscoveryIngestionBatch` + `TopologyObservation` (`V7__create_discovery_ingestion_tables.sql`)

---

## 3. Supported Source Contracts vs. Implemented Adapters

| Source | Contract Status (`DiscoverySource`) | Live Adapter Status (M8.2.2) |
| --- | --- | --- |
| `KUBERNETES` | Defined | **Implemented (`KubernetesDiscoveryAdapter`, Fabric8 6.13.4, read-only)** |
| `AWS` | Defined | **Planned (Future)** |
| `AZURE` | Defined | **Planned (Future)** |
| `GCP` | Defined | **Planned (Future)** |
| `PROMETHEUS` | Defined | **Planned (Future)** |
| `OPEN_TELEMETRY` | Defined | **Planned (Future)** |
| `MANUAL` | Defined | Framework contract / test stub only |

---

## 4. Idempotency, Deduplication & Canonical Separation

- **Batch Idempotency:** Each batch carries a deterministic `idempotencyKey` (`<discoveryId>:batch:<index>`), enforced by `uq_discovery_batches_tenant_idempotency UNIQUE (tenant_id, idempotency_key)`. Retries return `idempotentReplay = true` without duplicate writes.
- **Observation Deduplication:** `TopologyObservation` computes a SHA-256 `observation_fingerprint` over `(resource_identifier, source_fingerprint | observed_at)` with a PostgreSQL partial unique index `uq_topology_obs_tenant_env_fp`.
- **No Automatic Canonical Overwrite:** Observations remain strictly separated from canonical `topology_nodes` and `topology_edges`; deterministic reconciliation is handled explicitly by [topology-reconciliation.md](topology-reconciliation.md) (`M8.2.3`).
