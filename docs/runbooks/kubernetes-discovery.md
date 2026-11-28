# Kubernetes Read-Only Discovery Runbook (Milestone 8.2.2)

## 1. Overview

`KubernetesDiscoveryAdapter` (`execution/connector/connector-discovery`) performs **read-only** infrastructure discovery inside customer-controlled Kubernetes clusters using Fabric8 Kubernetes Client `6.13.4`.

All credentials (`kubeconfig` or in-cluster ServiceAccount tokens) stay strictly inside customer infrastructure. Observations are normalized locally, filtered by `ObservationMetadataFilter`, and sent in bounded idempotent batches over mTLS-authenticated PCP v1 (`/pcp/v1/discovery/observations`).

---

## 2. Discovered Resource Types & Normalization

| Kubernetes Resource | PHANTOM `ComponentType` | Extracted Relationships (`EXPLICIT_CONFIG_RELATIONSHIP`) |
| --- | --- | --- |
| Cluster (`kube-system` UID + `/version`) | `KUBERNETES_CLUSTER` | — |
| Node | `KUBERNETES_NODE` | — |
| Namespace | `APPLICATION` | — |
| Deployment | `MICROSERVICE` | `OWNS` → ReplicaSet |
| StatefulSet | `MICROSERVICE` | `OWNS` → Pod |
| DaemonSet | `MICROSERVICE` | `OWNS` → Pod |
| ReplicaSet | `MICROSERVICE` | `OWNS` → Pod |
| Pod | `CONTAINER` | `HOSTED_ON` → Node, `STORES_IN` → PVC |
| Service | `NETWORK` | `ROUTES_TO` → Pod (selector match) |
| Ingress | `LOAD_BALANCER` | `ROUTES_TO` → Service |
| NetworkPolicy | `NETWORK` | — |
| PersistentVolumeClaim | `STORAGE` | `BACKED_BY` → PV |
| PersistentVolume | `STORAGE` | `BACKED_BY` → StorageClass |
| StorageClass | `STORAGE` | — |

---

## 3. Security & Secret Exclusions

- **Never Read:** `secrets`, `configmaps`, Pod `env` / `envFrom` values, `pods/exec`, `pods/attach`, `pods/portforward`, `nodes/proxy`.
- **Allowlisted Metadata Only:** Only structural fields (`k8s.uid`, `k8s.resourceVersion`, `k8s.namespace`, `k8s.replicas`, `k8s.phase`, `k8s.nodeName`, `k8s.serviceType`, `k8s.storageClass`, etc.) and 4 allowlisted annotations (`kubernetes.io/ingress.class`, `app.kubernetes.io/part-of`, `app.kubernetes.io/component`, `app.kubernetes.io/version`) are collected.
- **Label Filtering:** `ObservationMetadataFilter` drops any label key/value matching secret, token, private key, or connection-string patterns.

---

## 4. Least-Privilege RBAC Setup

Apply [05-discovery-rbac.yaml](file:///c:/Users/sk699/OneDrive/Desktop/PHANTOM/infrastructure/kubernetes/05-discovery-rbac.yaml):

```bash
kubectl apply -f infrastructure/kubernetes/05-discovery-rbac.yaml
```

The `phantom-discovery-readonly` `ClusterRole` grants **only `get` and `list`** on the 13 resource types above—no write verbs, no wildcards, and no `secrets` access. For namespace-restricted environments, configure `phantom.connector.kubernetes-discovery.namespace-allowlist` and bind a namespace-scoped `Role` instead.

---

## 5. Connector Configuration (`phantom.connector.kubernetes-discovery.*`)

- `enabled`: `false` by default (logs safe startup diagnostic when disabled).
- `kubeconfig-path`: Optional local kubeconfig path (omit for in-cluster ServiceAccount auto-configuration).
- `namespace-allowlist`: Optional comma-separated list of namespaces.
- `discovery-timeout`: Default `60s`.
- `api-request-timeout`: Default `10s`.
- `max-resources`: Default `5000`.
- `batch-size`: Default `100`.
- `concurrency-limit`: Default `4`.
- `page-size`: Default `200`.

---

## 6. Partial Discovery & Known Limitations

- **Partial Scans:** If any resource type returns `403 Forbidden` or `404 Not Found`, `KubernetesDiscoveryAdapter` records the error and emits `DiscoveryStatus.PARTIAL` rather than discarding successful observations or falsely reporting `COMPLETE`.
- **Full Inventory Only:** M8.2.2 performs full read-only inventory scans; incremental `watch` / `resourceVersion` checkpointing is not yet implemented.
- **Verification:** Verified deterministically against Fabric8 `KubernetesMockServer` (`6.13.4`); live cluster execution was not run locally.
