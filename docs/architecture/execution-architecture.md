# PHANTOM Isolated Execution Architecture

## Trust Boundaries

1. **Trusted Java Connector (`execution/connector/`)** — Validates signed cloud manifests (`ManifestVerifier`) and forwards approved requests across the trust boundary.
2. **Trusted Runner Manager (`execution/runner-manager/`)** — Validates `ExecutionRequest` against local allowlists (`ExecutionPolicyValidator`), tracks idempotent job lifecycle (`RunnerLifecycleManager`), and provisions disposable Kubernetes Jobs (`KubernetesJobSpecBuilder` + `KubernetesJobProvisioner`).
3. **Untrusted Runner Pod (`execution/java-runner-images/`)** — Runs in `phantom-execution` with zero Kubernetes API credentials, zero connector credentials, `readOnlyRootFilesystem: true`, and default-deny `NetworkPolicy`.

## Provisioning Flow

`ExecutionRequest` -> `ExecutionPolicyValidator` -> `RunnerLifecycleManager.registerIfNew(jobId)` -> `KubernetesJobSpecBuilder` (hardened `batch/v1/Job`) -> `KubernetesJobProvisioner.submit` -> status observation (`ExecutionResult`) -> `cleanup` (`delete()` + `ttlSecondsAfterFinished`).

## Result Collection Boundary

`ExecutionResult` exposes only `jobId`, `status`, `startedAt`, `completedAt`, `exitCode`, `cpuUsageMillicores`, `memoryUsageMb`, `failureCode`, and `failureSummary`. Source code, environment secrets, and unrestricted logs are never collected or uploaded.
