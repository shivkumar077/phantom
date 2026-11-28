# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend & Connector:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven Wrapper 3.3.2
- **Persistence:** Spring Data JPA, Hibernate (`ddl-auto=validate`), Flyway (`flyway-core`, `flyway-database-postgresql`), PostgreSQL 16
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3
- **Primary Database:** PostgreSQL 16 (local Docker Compose)
- **Future Event Transport & Coordination:** Apache Kafka, Redis (not yet provisioned)
- **Future Execution & Observability:** Kubernetes, OpenTelemetry, Prometheus, Grafana

## 3. Repository Structure

- `pom.xml` — Root Maven parent (`io.phantom:phantom-parent:0.1.0-SNAPSHOT`)
- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`)
- `execution/connector/` — Independent Maven multi-module Java connector (`io.phantom.connector:phantom-connector-parent:0.1.0-SNAPSHOT`):
  - `connector-security` — Canonical JSON, Ed25519 verification, `TrustedPublicKeyProvider`, `TlsContextFactory`, `CredentialRedactor`
  - `connector-identity` — `ConnectorIdentity`, `LocalKeyPairGenerator`, `CredentialStore`, `DevelopmentInMemoryCredentialStore`
  - `connector-protocol` — PCP v1 DTOs (9 operations), `PcpTransport`, `JavaHttpPcpTransport`, bounded-retry `HttpControlPlaneClient`
  - `connector-manifest` — `ExecutionProfile` allowlist, `SignedExecutionManifest`, `ManifestVerifier`, `ConservativeManifestPolicyValidator`, `InMemoryReplayProtectionCache`
  - `connector-telemetry` — `HeartbeatPayloadBuilder`, `HeartbeatScheduler`
  - `connector-runner-client` — Trust-boundary `RunnerClient` interface (no execution implementation yet)
  - `connector-orchestration` — 16-state `ConnectorLifecycleManager`, `JobCoordinator`
  - `connector-bootstrap` — Non-web Spring Boot app (`PhantomConnectorApplication`, `spring.main.web-application-type: none`)
- `contracts/json-schema/pcp/v1/` — `heartbeat-request.schema.json`, `signed-execution-manifest.schema.json`
- `frontend/` — React + TypeScript + Vite web shell
- `docs/` — `architecture/` (`overview.md`, `connector-architecture.md`), `adr/`, `protocol/pcp-v1.md`, `security/connector-security.md`, `PROJECT_CONTEXT.md`
- `docker-compose.yml` — Local PostgreSQL 16 service
- `.env.example` — Safe local environment variable template

## 4. Non-Negotiable Architecture Boundaries

1. PHANTOM's cloud control plane must **not** receive proprietary source code by default.
2. Customer-side execution must remain separate from the SaaS control plane.
3. The Java connector and untrusted code runner must be separate trust boundaries; untrusted code must never execute with connector privileges.
4. Future execution jobs must be isolated, disposable, and policy-controlled.
5. No arbitrary shell execution from the cloud control plane; no inbound admin endpoint on the connector.
6. No automatic production chaos experiments.
7. Never commit secrets, `.env`, private keys, tokens, or customer credentials.

## 5. Commands to Run

- **Control-plane build & test:** `.\mvnw.cmd test package`
- **Connector build & test:** `.\mvnw.cmd -f execution/connector/pom.xml test package`
- **Start local PostgreSQL:** `docker compose up -d`
- **Frontend install & lint & build:** `cd frontend && npm install && npm run lint && npm run build`

## 6. Verified Checks (Milestone 3)

- `.\mvnw.cmd -f execution/connector/pom.xml test package` — **PASSED** (`BUILD SUCCESS`, all 9 reactor modules, 11/11 connector tests passed)
- `.\mvnw.cmd test` — **PASSED** (`BUILD SUCCESS`, 6/6 unit/MockMvc control-plane tests passed; 4/4 `PostgresPersistenceIntegrationTest` skipped because Docker Desktop daemon was not running)

## 7. Known Limitations

- Global `mvn` is not installed on the local machine; use `.\mvnw.cmd` / `./mvnw`.
- Docker Desktop daemon was not running during verification, so `PostgresPersistenceIntegrationTest` remains skipped locally.
- Control-plane `/pcp/v1/*` endpoints, production OS/KMS `CredentialStore`, and isolated runner execution are deferred to later milestones.

## 8. Milestone Status

- **Milestone 1:** Platform Foundation — **Complete**
- **Milestone 2:** PostgreSQL Persistence Foundation — **Implementation Complete** (Testcontainers pending Docker daemon)
- **Milestone 3:** Secure Java Connector Foundation — **Complete**
- **Next Milestone:** Milestone 4 — Control-plane PCP v1 endpoints & connector enrollment/heartbeat integration.
