# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend, Connector & Runner Manager:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven Wrapper 3.3.2
- **Kubernetes Client:** Fabric8 Kubernetes Client `6.13.4` (+ `kubernetes-server-mock` for unit/mock tests)
- **Persistence:** Spring Data JPA, Hibernate (`ddl-auto=validate`), Flyway (`flyway-core`, `flyway-database-postgresql`), PostgreSQL 16
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3
- **Future Event Transport & Coordination:** Apache Kafka, Redis (not yet provisioned)
- **Future Observability:** OpenTelemetry, Prometheus, Grafana

## 3. Repository Structure

- `pom.xml` — Root Maven parent (`io.phantom:phantom-parent:0.1.0-SNAPSHOT`)
- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`):
  - `config/`, `health/`, `domain/{tenant,project,environment,github,job}/`
  - `integrations/github/` — `config/`, `auth/` (RS256 JWT + short-lived installation token service), `client/` (`GitHubApiClient`, `HttpGitHubApiClient`, Check Run DTOs), `webhook/` (`GitHubWebhookController`, `GitHubWebhookSignatureVerifier`, `GitHubWebhookService`)
  - `src/main/resources/db/migration/` — `V1__create_initial_domain_tables.sql`, `V2__create_github_integration_and_jobs.sql`
- `execution/connector/` — Independent Maven multi-module Java connector (8 modules)
- `execution/runner-manager/` — Independent Maven module (`io.phantom.execution:phantom-runner-manager`, Fabric8 K8s Job provisioner, `serviceAccountName: phantom-runner-untrusted`)
- `execution/java-runner-images/` — Minimal non-root `Dockerfile` (`eclipse-temurin:21-jre-alpine`, UID/GID `10001`)
- `infrastructure/kubernetes/` — `00-namespace.yaml`, `01-rbac.yaml`, `02-resource-quota.yaml`, `03-network-policy.yaml`, `04-runner-manager-deployment.yaml`
- `contracts/json-schema/pcp/v1/` — PCP v1 JSON schemas
- `frontend/` — React + TypeScript + Vite web shell
- `docs/` — `architecture/`, `adr/`, `protocol/`, `security/`, `runbooks/`, `integrations/github-app.md`, `PROJECT_CONTEXT.md`

## 4. Non-Negotiable Architecture Boundaries

1. PHANTOM's cloud control plane must **not** receive proprietary source code by default.
2. Customer-side execution must remain separate from the SaaS control plane.
3. The Java connector, runner manager, and untrusted runner container are separate trust boundaries; untrusted code must never execute with connector or Kubernetes API privileges.
4. Runner Pods enforce `serviceAccountName: phantom-runner-untrusted`, `automountServiceAccountToken: false`, `runAsNonRoot`, fixed UID/GID `10001`, `allowPrivilegeEscalation: false`, `readOnlyRootFilesystem: true`, `capabilities.drop: ["ALL"]`, `seccompProfile: RuntimeDefault`, no `hostPath`/Docker socket, and default-deny `NetworkPolicy`.
5. GitHub webhooks verify HMAC-SHA256 over raw bytes before parsing, deduplicate `delivery_id` in PostgreSQL, bind jobs to exact commit SHAs, and mark fork PRs unprivileged.
6. Never commit secrets, `.env`, private keys, tokens, or customer credentials.

## 5. Commands to Run

- **Control-plane build & test:** `.\mvnw.cmd test package`
- **Connector build & test:** `.\mvnw.cmd -f execution/connector/pom.xml test package`
- **Runner manager build & test:** `.\mvnw.cmd -f execution/runner-manager/pom.xml test package`
- **Start local PostgreSQL:** `docker compose up -d`
- **Frontend install & lint & build:** `cd frontend && npm install && npm run lint && npm run build`

## 6. Verified Checks (Milestone 5)

- `.\mvnw.cmd test package` — Control-plane unit & MockMvc tests (including GitHub webhook, auth, Checks, domain provisioning, health)
- `.\mvnw.cmd -f execution/connector/pom.xml test` — Connector regression suite
- `.\mvnw.cmd -f execution/runner-manager/pom.xml test` — Runner-manager regression suite

## 7. Known Limitations

- Global `mvn` is not installed on the local machine; use `.\mvnw.cmd` / `./mvnw`.
- Docker Desktop daemon was not running during verification, so `PostgresPersistenceIntegrationTest` remains skipped locally and live Kubernetes cluster verification has not been run.
- GitHub App is not registered yet; real API calls require configuring `PHANTOM_GITHUB_APP_ID`, `PHANTOM_GITHUB_PRIVATE_KEY_PEM`, and `PHANTOM_GITHUB_WEBHOOK_SECRET`.
- Control-plane PCP v1 dispatch scheduler and isolated build/test execution inside the runner container belong to future milestones.

## 8. Milestone Status

- **Milestone 1:** Platform Foundation — **Complete**
- **Milestone 2:** PostgreSQL Persistence Foundation — **Implementation Complete** (Testcontainers pending Docker daemon)
- **Milestone 3:** Secure Java Connector Foundation — **Complete**
- **Milestone 4 & 4.1:** Isolated Execution Foundation & RBAC/Isolation Verification — **Complete**
- **Milestone 5:** GitHub App Integration Foundation — **Complete**
- **Next Milestone:** Milestone 6 — Control-plane PCP v1 endpoints & connector job dispatch.
