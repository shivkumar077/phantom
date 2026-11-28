# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend, Connector & Runner Manager:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven Wrapper 3.3.2
- **Kubernetes Client:** Fabric8 Kubernetes Client `6.13.4` (+ `kubernetes-server-mock` for unit/mock tests)
- **Persistence:** Spring Data JPA, Hibernate (`ddl-auto=validate`), Flyway (`flyway-core`, `flyway-database-postgresql`), PostgreSQL 16
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3

## 3. Repository Structure

- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`):
  - `domain/{tenant,project,environment,github,job,connector}/`
  - `integrations/github/` — GitHub App JWT auth, webhook HMAC-SHA256 verification, idempotent PR/push -> `ExecutionJob` (`QUEUED`), Check Run client
  - `integrations/pcp/` — `PcpController` (9 `/pcp/v1/*` endpoints), `ConnectorAuthenticationService` (mTLS X.509 fingerprint), `FailClosedCertificateAuthority`, `ControlPlaneManifestSigner` (Ed25519), `ConnectorEnrollmentService`, `ConnectorHeartbeatService`, `JobDispatchService` (pessimistic locking, leasing, fencing tokens, ordered `execution_job_events`)
  - `src/main/resources/db/migration/` — `V1`, `V2`, `V3__create_connector_and_dispatch_tables.sql`
- `execution/connector/` — Independent 8-module Maven Java connector (`pcp/v1` client, Ed25519 `ManifestVerifier`, 16-state lifecycle)
- `execution/runner-manager/` — Independent Maven module (Fabric8 K8s Job provisioner, `serviceAccountName: phantom-runner-untrusted`)
- `execution/java-runner-images/` — Minimal non-root `Dockerfile` (`eclipse-temurin:21-jre-alpine`, UID/GID `10001`)
- `infrastructure/kubernetes/` — `00-namespace.yaml`, `01-rbac.yaml`, `02-resource-quota.yaml`, `03-network-policy.yaml`, `04-runner-manager-deployment.yaml`
- `frontend/` — React + TypeScript + Vite web shell
- `docs/` — `architecture/`, `adr/`, `protocol/pcp-v1.md`, `security/`, `runbooks/`, `integrations/github-app.md`, `PROJECT_CONTEXT.md`

## 4. Commands to Run

- **Connector install & test (required before control-plane cross-module manifest test):** `.\mvnw.cmd -f execution/connector/pom.xml install`
- **Control-plane build & test:** `.\mvnw.cmd test package`
- **Runner manager build & test:** `.\mvnw.cmd -f execution/runner-manager/pom.xml test package`

## 5. Known Limitations

- Global `mvn` is not installed; use `.\mvnw.cmd` / `./mvnw`.
- Docker Desktop daemon was not running during verification, so `PostgresPersistenceIntegrationTest` remains skipped locally and live Kubernetes cluster verification has not been run.
- Production CA (`ConnectorCertificateAuthority`), GitHub App registration, and isolated build/test execution inside the runner container belong to future milestones.

## 6. Milestone Status

- **Milestones 1–6:** Platform Foundation, PostgreSQL Persistence, Secure Java Connector, Isolated Execution + RBAC Verification, GitHub App Integration, Control Plane <-> Connector PCP v1 Dispatch — **Complete**
- **Next Milestone:** Milestone 7 — Controlled code testing engine & GitHub Check Run lifecycle.
