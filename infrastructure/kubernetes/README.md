# PHANTOM Kubernetes Execution Assets

Declarative manifests for the isolated customer-side execution namespace (`phantom-execution`):

- `00-namespace.yaml` — `phantom-execution` namespace enforcing Pod Security Standards `restricted`.
- `01-rbac.yaml` — Separate `phantom-runner-manager` (least-privilege `batch/jobs` + `pods` read) and `phantom-runner-untrusted` (`automountServiceAccountToken: false`, zero permissions).
- `02-resource-quota.yaml` — Namespace `ResourceQuota` and `LimitRange`.
- `03-network-policy.yaml` — Default-deny ingress and egress for all `phantom-runner` Pods.
- `04-runner-manager-deployment.yaml` — Hardened deployment template for `phantom-runner-manager`.

## Sandbox Runtimes (gVisor / Kata Containers)

Standard Kubernetes Pods share the host Linux kernel even with `restricted` Pod Security Standards, seccomp, and dropped capabilities. For stronger kernel-level isolation, configure `phantom.runner-manager.runtime-class-name` (e.g., `gvisor` or `kata-qemu`) when a cluster provides the corresponding `RuntimeClass`. When unset, standard container isolation is used and stronger sandboxing is not claimed.

## Future Controlled Egress Proxy

Future dependency resolution (Maven/Gradle) will route through an explicit customer-side HTTP/TLS egress proxy with domain allowlists rather than opening broad DNS or internet egress on runner Pods.
