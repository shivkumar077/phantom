# PHANTOM Chaos Experiment Governance & Safety Engine (Milestone 9.2)

## 1. Purpose & Governance-Only Boundary

M9.2 establishes the policy, risk, approval, audit, and execution-contract governance layer required before any future controlled chaos execution can be authorized.

**Strict Safety Boundary (`GOVERNANCE_ONLY`):**
- `EXECUTING` cannot be entered in M9.2 (`ExperimentLifecycleState.canTransitionTo(EXECUTING)` returns `false`).
- `ExperimentExecutionContract` enforces `governance_mode = 'GOVERNANCE_ONLY'` at the database level.
- Zero Pods are deleted, zero Nodes are stopped, zero chaos Kubernetes Jobs or executable manifests are dispatched.

---

## 2. Policy Precedence & Default-Deny

- **Default-Deny:** If no enabled `ExperimentSafetyPolicy` exists for `(tenant_id, environment_id)` or `(tenant_id, NULL)`, `evaluatePolicyAndRisk` returns `DENY`.
- **Conflict Resolution (Strictest-Wins):** When both a tenant-level default policy and an environment-level override exist, the environment override applies with strictest-wins guards on safety limits (`prohibitProduction = t || e`, `min(maxDurationSeconds)`, `min(maxAffectedResources)`, `min(maxBlastRadiusScore)`, `max(minApprovers)`).

---

## 3. Approval Rules, Execution Contract & Auditability

- **Approvals:** Bound to exact `experimentVersion`; self-approval is rejected by default; expired or revoked approvals cannot authorize execution; material parameter edits bump `experimentVersion` and invalidate prior approvals.
- **Execution Contract:** Issued only when `lifecycleState == APPROVED` with `>= minApprovers` valid approvals; records `policyId`/`policyVersion`, `snapshotId`/`snapshotVersion`, `nonce`, `abortConditions`, `recoveryPlan`, and SHA-256 `contractDigest`.
- **Auditability:** `experiment_audit_events` is protected by `@PreUpdate`/`@PreRemove` and PostgreSQL trigger `trg_experiment_audit_events_immutable`.
- **Identity Limitation:** Until end-user OIDC/JWT + RBAC is added, `creatorIdentity` defaults to the authenticated mTLS connector principal while human approver identities are passed in approval requests.
