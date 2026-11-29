# PHANTOM Reliability Scenario Simulation Engine (Milestone 9.1)

## 1. Purpose & Safety Boundary

The Reliability Scenario Simulation Engine (`ReliabilitySimulationService`) evaluates hypothetical infrastructure failure scenarios strictly against **immutable `TopologySnapshot` projections** in memory.

**Non-Destructive Guarantee (`SIMULATION_ONLY`):**
- Zero Kubernetes API mutations or chaos job creation.
- Zero cloud infrastructure or production traffic manipulation.
- Zero execution of customer scripts or arbitrary commands.
- Zero mutation of canonical `topology_nodes`, `topology_edges`, `topology_observations`, or `topology_snapshots`.

---

## 2. Supported Scenario Failure Types & Semantics

| Failure Type | Simulation Semantics | Required / Allowed Parameters |
| --- | --- | --- |
| `POD_FAILURE` | Marks target Pod unavailable; checks sibling Pods under the same `OWNS` controller; flags `UNCERTAIN_IMPACT` if healthy replicas remain. | `replicaDrainRatio`, `ignoreRedundancy` |
| `NODE_FAILURE` | Marks workloads `HOSTED_ON` the Node potentially unavailable; checks multi-node replica redundancy; notes unknown autoscaling/rescheduling. | `includeStorageImpact` |
| `DATABASE_UNAVAILABLE` | Propagates impact downstream through confirmed dependency relationships (`READS_FROM`, `WRITES_TO`, `DEPENDS_ON`, `CALLS`). | `readOnlyFallback` |
| `SERVICE_UNAVAILABLE` | Evaluates both `ROUTING` (`ROUTES_TO`) and application `DEPENDENCY` edges. | `includeRoutingImpact` |
| `NETWORK_PARTITION` | Requires `peerNodeId` or `partitionScope` (`INGRESS`/`EGRESS`/`BIDIRECTIONAL`); evaluates confirmed paths without inventing reachability. | `peerNodeId`, `partitionScope` |
| `INCREASED_LATENCY` | Records hypothetical `addedLatencyMs`; traverses downstream paths as `UNCERTAIN_IMPACT` without claiming SLA violations. | `addedLatencyMs` (required), `timeoutThresholdMs` |
| `STORAGE_UNAVAILABLE` | Traverses confirmed storage relationships (`STORES_IN`, `BACKED_BY`); marks runtime mount/I/O behavior uncertain. | `mountMode` |

---

## 3. Persistence & Immutability (`V9__create_reliability_simulation_tables.sql`)

- **`reliability_scenarios`:** Versioned scenario definitions scoped to `(tenant_id, environment_id, topology_id)` with strict parameter validation (`ScenarioParameterValidator`).
- **`simulation_runs`:** References exact `scenario_version` and `snapshot_id`/`snapshot_version`, enforces `simulation_mode = 'SIMULATION_ONLY'`, `UNIQUE (tenant_id, idempotency_key)`, and PostgreSQL trigger `trg_simulation_runs_immutable` once terminal.
- **`simulation_impact_records`:** Structured direct/indirect impact items and dependency paths traceable to the evaluated snapshot.

---

## 4. Deferred Capabilities

- Controlled live chaos experiments and fault injection remain deferred to future milestones.
