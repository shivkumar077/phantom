# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend, Connector, Checkout Helper & Runner Manager:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven Wrapper 3.3.2
- **Kubernetes Client:** Fabric8 Kubernetes Client `6.13.4` (+ `kubernetes-server-mock`)
- **Persistence:** Spring Data JPA, Hibernate (`ddl-auto=validate`), Flyway (`V1`–`V11`), PostgreSQL 16
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3

## 3. Repository Structure

- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`):
  - `domain/{tenant,project,environment,github,job,connector,topology,governance,identity}/`
  - `integrations/github/` — GitHub App JWT auth, webhook HMAC-SHA256 verification, `GitHubCheckRunSyncService` (queued/in_progress/completed Check Run loop)
  - `integrations/pcp/` — `PcpController` (PCP v1 endpoints + `/pcp/v1/jobs/{id}/checkout-token` + `/pcp/v1/discovery/observations`), `ConnectorAuthenticationService`, `ControlPlaneManifestSigner`, `JobDispatchService`, `DiscoveryIngestionService`
  - `src/main/resources/db/migration/` — `V1`–`V11__create_human_identity_and_rbac_tables.sql`
- `execution/connector/` — 9-module Maven Java connector (`connector-discovery` added in M8.2.1)
- `execution/checkout-helper/` — Independent Maven module (`io.phantom.execution:phantom-checkout-helper`, `TrustedCheckoutService`, `ScopedCheckoutCredential`, `ProcessBuilderGitExecutor`, `WorkspaceStager`, and `transfer/` with `WorkspaceArchivePackager`, `WorkspaceTransferRegistry`, `LocalWorkspaceTransferServer`, `WorkspaceInitClient`)
- `execution/runner-manager/` — Independent Maven module (`io.phantom.execution:phantom-runner-manager`, Fabric8 K8s Job provisioner, `MavenSurefireResultParser`, `ResultSanitizer`, `JavaUnitTestProfileGuard`)
- `execution/java-runner-images/` — Non-root Java 21 + Maven runner `Dockerfile` + `phantom-maven-runner.sh`
- `infrastructure/kubernetes/` — `00-namespace.yaml`–`04-runner-manager-deployment.yaml`
- `docs/` — `architecture/`, `adr/`, `protocol/`, `security/`, `runbooks/`, `integrations/`, `PROJECT_CONTEXT.md`

## 4. Commands to Run

- **Checkout helper tests:** `.\mvnw.cmd -f execution/checkout-helper/pom.xml test`
- **Runner manager tests:** `.\mvnw.cmd -f execution/runner-manager/pom.xml test`
- **Connector install & test:** `.\mvnw.cmd -f execution/connector/pom.xml install`
- **Control-plane build & test:** `.\mvnw.cmd test package`

## 5. Known Limitations

- Docker Desktop daemon was not running during verification, so `PostgresPersistenceIntegrationTest` remains skipped locally, and live runner container / Kubernetes cluster tests were not run.
- GitHub App registration (`PHANTOM_GITHUB_*`) and production CA (`ConnectorCertificateAuthority`) are external deployment prerequisites.
- Only `JAVA_UNIT_TEST` (Java + Maven) is supported in Milestone 7.

## 6. Milestone Status

- **Milestones 1–7.4:** Platform Foundation, PostgreSQL Persistence, Secure Java Connector, Isolated Execution + RBAC, GitHub App Integration, PCP v1 Dispatch, Java Testing Engine + Check Run Loop, Private Execution Hardening, Isolated Workspace Handoff, Private Workspace Transfer & Security Audit — **Complete**
- **Milestone 8.1 & 8.1.1:** Digital Twin Infrastructure Domain Model, `V5`–`V6` Flyway Migrations, Fail-Closed mTLS Tenant/Environment Authorization, Snapshot Immutability Triggers & Pessimistic Locking — **Complete**
- **Milestone 8.2.1 & 8.2.2:** Customer-Side Infrastructure Ingestion Framework (`connector-discovery`, `ObservationMetadataFilter`, `DiscoveryScheduler`, PCP `/pcp/v1/discovery/observations`, `V7` Migration) & Read-Only Kubernetes Discovery Adapter (Fabric8 `6.13.4`, `05-discovery-rbac.yaml`) — **Complete**
- **Milestone 8.2.3:** Topology Reconciliation Engine (`TopologyReconciliationService`, `ReconciliationRun`, `V8` Migration, Safe Stale Handling, Snapshot Integration) — **Complete**
- **Milestone 8.3:** Dependency Intelligence & Blast-Radius Analysis Engine (`BlastRadiusAnalysisService`, `TopologyGraphProjection`, `RelationshipTraversalPolicy`, `DependencyIntelligenceController`) — **Complete**
- **Milestone 9.1:** Reliability Scenario Simulation Engine (`ReliabilitySimulationService`, `ScenarioParameterValidator`, `ReliabilitySimulationController`, `V9` Migration, `SIMULATION_ONLY`) — **Complete**
- **Milestone 9.2:** Chaos Experiment Governance & Safety Engine (`ChaosGovernanceService`, `ChaosGovernanceController`, `V10` Migration, Default-Deny Policies, Approvals, `GOVERNANCE_ONLY` Contracts) — **Complete**
- **Milestone 9.3:** Human Identity, OIDC Authentication & Enterprise RBAC (`SecurityConfiguration`, `HumanIdentityService`, `IdentityRbacController`, `V11` Migration, `(issuer, subject)` Mapping, Tenant-Scoped Roles/Permissions, Governance Principal Integration) — **Complete**
- **Milestone 9.4:** Unified Human API Access & Authorization Hardening (Hybrid Human OIDC + Connector mTLS on Digital Twin/Analysis/Simulation, Deny-by-Default Filter Chain, Frontend OIDC PKCE Foundation, `human-api-access.md`) — **Complete**
- **Milestone 10.1:** Enterprise Reliability Command Center (`frontend/` dark-first UI shell, Digital Twin interactive SVG explorer, Dependency Intelligence, Blast Radius, Non-Destructive Simulations, Experiment Governance & Approvals, Isolated Demo Mode, Vitest suite, `frontend-command-center.md`) — **Complete**
- **Milestone 10.2:** Customer-Side Controlled Experiment Execution Runtime (`connector-experiment` module, `ExperimentContractVerifier`, `LocalExperimentPolicyEngine` default-deny + kill switches, `ExperimentExecutionCoordinator` + `FileBackedExecutionStateStore`, `DryRunExperimentAdapter`, `SandboxValidationExperimentAdapter`, `ExperimentResultSanitizer`, `ExperimentWorkloadSpecBuilder`, `PcpExperimentController`, `customer-execution-runtime.md`) — **Complete**
- **Milestone 10.3:** End-to-End Integration, Security Verification & Deployment Readiness (`docker-compose.integration.yml`, `.env.integration.example`, `WorkspaceCatalogController`, `GET /api/v1/{projects,environments,connectors,rbac/audit-events}`, `GET /topologies/{id}/experiments`, `CorrelationIdFilter`, `M10.3-verification-plan.md`, `M10.3-security-verification.md`, `deployment-readiness.md`, `M10.3-final-report.md`) — **Complete (Docker/K8s live runs pending Docker-enabled CI/staging)**
- **Milestone 10.4:** Automated CI, Ephemeral Staging & Integration Verification (`.github/workflows/{ci-pr-and-main,security-checks,staging-github-app}.yml`, `FileBackedReplayProtectionCache`, Playwright `e2e/command-center.spec.ts`, `M10.4-ci-staging-verification.md`) — **Complete**
- **Next Milestone:** CI Runner Execution & Production Staging Sign-Off.
