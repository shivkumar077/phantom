# PHANTOM Dependency Intelligence & Blast-Radius Analysis (Milestone 8.3)

## 1. Overview

The Dependency Intelligence engine (`BlastRadiusAnalysisService`, `TopologyGraphProjection`, `RelationshipTraversalPolicy`) analyzes the canonical Digital Twin graph in PostgreSQL to answer upstream dependency, downstream blast-radius, component exposure, and structural single-point-of-failure questions without mutating topology state or introducing a separate graph database.

---

## 2. Graph Representation & Complexity Limits

- **In-Memory Request Projection:** `TopologyGraphProjection` loads `topology_nodes` and `topology_edges` for a single authorized `(tenant_id, topology_id)` in one read-only transaction (no N+1 queries) and builds deterministic sorted adjacency lists.
- **Bounded BFS:** Traversals enforce strict depth (`DEFAULT_MAX_DEPTH = 5`, `HARD_MAX_DEPTH = 10`) and visited-node limits (`DEFAULT_MAX_VISITED_NODES = 200`, `HARD_MAX_VISITED_NODES = 1000`), detect cycles via visited tracking, and set `truncated = true` (`MAX_DEPTH_REACHED` or `MAX_VISITED_NODES_REACHED`) when limits are hit.

---

## 3. Relationship Traversal Policy

| Category | Relationship Types | Default Propagation | Semantics |
| --- | --- | --- | --- |
| `DEPENDENCY` | `DEPENDS_ON`, `CALLS`, `CONNECTS_TO`, `READS_FROM`, `WRITES_TO`, `PUBLISHES_TO`, `CONSUMES_FROM` | **Included** | `A -> B` means `A` depends on `B` (`B` failure impacts `A`) |
| `STORAGE` | `STORES_IN`, `BACKED_BY` | **Included** | `A -> B` means `A` relies on storage `B` |
| `HOSTING` | `HOSTED_ON` | **Included** | `A -> B` means `A` runs on host `B` (`B` failure impacts `A`) |
| `ROUTING` | `ROUTES_TO` | **Included** | `A -> B` means `A` routes traffic to `B` |
| `OWNERSHIP` | `OWNS` | **Excluded** (opt-in) | Structural controller ownership (`Deployment OWNS ReplicaSet`) |
| `REPLICATION` | `REPLICATES_TO` | **Excluded** (opt-in) | Data replication link |

---

## 4. Explainable Exposure Scoring Formula

`rawExposureScore` (`0.0`–`100.0`) is kept separate from `SeverityLabel` (`LOW` `< 25`, `MODERATE` `25–49`, `HIGH` `50–74`, `CRITICAL` `>= 75`):

- **Base Criticality:** `CRITICAL = 30`, `HIGH = 20`, `MEDIUM = 10`, `LOW = 5`, `UNKNOWN = 8`
- **Downstream Dependants:** `min(30, directDependants * 6 + indirectDependants * 2)`
- **Critical Applications Reachable:** `min(25, criticalApps * 10 + highCriticalityNodes * 4)`
- **Depth Proximity:** `15` if `directDependants > 0`, else `max(3, 15 - minDepth * 3)` (or `0` if none)
- **Topology Uncertainty:** Paths containing `STALE`/`MISSING` nodes/edges or `confidenceScore < 0.70` are flagged `UNCERTAIN_IMPACT` and `uncertainDueToStaleTopology = true`.

---

## 5. Known Limitations

- Structural SPOF detection (`STRUCTURAL_CANDIDATE`) evaluates graph fan-in/reachability heuristics and does not represent calibrated outage probabilities or live chaos test results.
- Chaos execution and failure injection remain deferred to later milestones.
