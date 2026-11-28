# PHANTOM Runner Manager Runbook

## Build & Test

```bash
# Run runner-manager unit and Fabric8 mock Kubernetes tests
.\mvnw.cmd -f execution/runner-manager/pom.xml test package
```

## Kubernetes Deployment Assets

Apply manifests in order under `infrastructure/kubernetes/`:

```bash
kubectl apply -f infrastructure/kubernetes/00-namespace.yaml
kubectl apply -f infrastructure/kubernetes/01-rbac.yaml
kubectl apply -f infrastructure/kubernetes/02-resource-quota.yaml
kubectl apply -f infrastructure/kubernetes/03-network-policy.yaml
kubectl apply -f infrastructure/kubernetes/04-runner-manager-deployment.yaml
```

## Cleanup & Idempotency

- `RunnerLifecycleManager` tracks one execution attempt per `jobId`; duplicate requests return the existing `ExecutionRecord`.
- Jobs use `restartPolicy: Never`, `backoffLimit: 0`, `activeDeadlineSeconds`, and `ttlSecondsAfterFinished` (default `300s`).
- `RunnerManagerService.cleanup(jobId)` is idempotent and safe to retry if a Job was already deleted.

## Known Limitations

- Actual GitHub checkout, Maven/Gradle execution, and dependency proxy are deferred to later milestones.
- `RunnerLifecycleManager` currently stores execution records in memory; durable persistence across manager restarts will be backed by PostgreSQL/connector state in a future milestone.
