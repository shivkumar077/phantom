# Customer-Side Controlled Experiment Execution Runtime (M10.2)

## 1. Trust Zones & Architecture

PHANTOM enforces strict separation across three customer-side trust zones:

1. **Trusted Connector / Coordinator (`connector-experiment`)**:
   - Receives signed execution contracts over outbound mTLS PCP v1.
   - Verifies Ed25519 signatures, SHA-256 contract digests, replay nonces, and tenant/environment bindings.
   - Enforces customer-local default-deny policy and kill switches.
   - Manages durable execution state, fencing tokens, result sanitization, and outbound lifecycle/result reporting.
2. **Trusted Local Execution Manager (`execution/runner-manager`)**:
   - Provisions disposable Kubernetes `Job` workloads via `ExperimentWorkloadSpecBuilder` with strict security contexts, CPU/memory limits, and execution deadlines.
   - Never executes arbitrary shell commands in its own process.
3. **Untrusted Experiment Workload**:
   - Runs as non-root UID/GID `10001` with `readOnlyRootFilesystem=true`, `allowPrivilegeEscalation=false`, dropped `ALL` Linux capabilities, `Seccomp: RuntimeDefault`, `automountServiceAccountToken=false`, `phantom-runner-untrusted` ServiceAccount, and `app.kubernetes.io/name: phantom-runner` (default-deny `NetworkPolicy`).
   - Has zero Kubernetes API credentials, zero connector private keys, and zero production credentials.

## 2. Execution Lifecycle State Machine

`AUTHORIZED -> VALIDATING -> POLICY_CHECK -> QUEUED -> PROVISIONING -> READY -> EXECUTING -> COLLECTING_RESULTS -> CLEANING_UP -> COMPLETED`

Failure/cancellation/quarantine states: `REJECTED`, `FAILED`, `TIMED_OUT`, `CANCEL_REQUESTED`, `CANCELLED`, `CLEANUP_FAILED`, `QUARANTINED`.

- `ExperimentExecutionRecord.transitionTo(...)` forbids entering `COMPLETED` unless `cleanupConfirmed == true`.
- If `cleanup(...)` fails or throws, the coordinator records `CLEANUP_FAILED` and transitions to `QUARANTINED` for operator intervention.

## 3. Contract Verification & Customer-Local Policy

- **`ExperimentContractVerifier`**: Validates Ed25519 signature (`TrustedPublicKeyProvider` supporting `keyId` rotation), SHA-256 `contractDigest`, `issuedAt`/`expiresAt`, `ReplayProtectionCache` (`contractId + nonce`), connector-bound `tenantId`/`environmentId`, non-empty `approvalIds`, positive `experimentVersion`, supported `scenarioType`, `DRY_RUN`/`SANDBOX_VALIDATION` profile, bounded `resourceLimits`, immutable `sha256:...` runner image digest, and rejects `PRODUCTION` and arbitrary shell/command parameters.
- **`LocalExperimentPolicyEngine`**: Defaults to **DENY** (`enabled=false`). Enforces non-production environment allowlist, global/environment/experiment kill switches, profile/target/experiment/scenario/network allowlists, duration/CPU/memory caps, and concurrency limits. No bypass flag exists.

## 4. Adapters, Cancellation, Result Filtering & Recovery

- **Adapters**: `DryRunExperimentAdapter` (full verified lifecycle without infrastructure mutation) and `SandboxValidationExperimentAdapter` (explicit non-production sandbox validation via `WorkloadProvisioner`). Arbitrary shell execution and production fault injection are prohibited.
- **Cancellation & Kill Switch**: `activateKillSwitch` immediately blocks new contracts and requests cancellation of active workloads; `CANCELLATION_OBSERVED` is recorded only when observed.
- **Result Sanitization**: `ExperimentResultSanitizer` strips passwords, bearer tokens, private keys, and JWTs, capping output to `20` checks / `256` chars per line / `4096` total chars.
- **Restart Recovery**: `FileBackedExecutionStateStore` atomically persists execution records and fencing tokens. `recoverAfterRestart()` detects non-terminal in-flight workloads after a crash and cleans them up without re-executing or duplicating contracts.

## 5. Kubernetes Isolation & Known Limitations

- Ordinary restricted Kubernetes containers share the host kernel; for multi-tenant untrusted fault injection in future milestones, configure `runtimeClassName` (e.g., **gVisor** `runsc`, **Kata Containers**, or **Firecracker** microVMs) in `RunnerManagerProperties`.
- Containers in the same Pod share a network namespace; `ExperimentWorkloadSpecBuilder` omits init containers so the validation container runs alone under `03-network-policy.yaml` default-deny.
- Future fault-injection adapters remain inactive in M10.2 and require explicit hardware/VM isolation and operator enablement.
