# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven monorepo (`./mvnw` / `.\mvnw.cmd` wrapper 3.3.2)
- **Persistence:** Spring Data JPA, Hibernate (`ddl-auto=validate`), Flyway (`flyway-core`, `flyway-database-postgresql`), PostgreSQL 16
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3
- **Primary Database:** PostgreSQL 16 (local Docker Compose)
- **Future Event Transport & Coordination:** Apache Kafka, Redis (not yet provisioned)
- **Future Execution & Observability:** Kubernetes, OpenTelemetry, Prometheus, Grafana

## 3. Repository Structure

- `pom.xml` — Root Maven parent (`io.phantom:phantom-parent:0.1.0-SNAPSHOT`, inherits `spring-boot-starter-parent:3.4.5`)
- `control-plane/pom.xml` — Control plane parent POM (`io.phantom:phantom-control-plane`)
- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`)
  - `src/main/java/io/phantom/controlplane/config/` — `PhantomProperties`, `WebConfig`
  - `src/main/java/io/phantom/controlplane/health/` — `HealthController`, `HealthService`, `HealthResponse`
  - `src/main/java/io/phantom/controlplane/domain/` — `tenant/`, `project/`, `environment/`, `DomainProvisioningService`
  - `src/main/resources/db/migration/` — Flyway SQL migrations (`V1__create_initial_domain_tables.sql`)
- `frontend/` — React + TypeScript + Vite web shell
- `execution/connector/` — Future customer-side Java connector (`.gitkeep`)
- `intelligence/` — Future simulation & reliability intelligence (`.gitkeep`)
- `contracts/` — Future `openapi/`, `asyncapi/`, `json-schema/` (`.gitkeep`)
- `infrastructure/` — Future `docker/`, `postgres/`, `kafka/`, `redis/`, `prometheus/`, `grafana/`, `opentelemetry/` (`.gitkeep`)
- `security/` — Future `threat-model/`, `policies/` (`.gitkeep`)
- `tests/` — Future `integration/`, `contract/`, `security/` (`.gitkeep`)
- `docs/` — `architecture/overview.md`, `adr/`, `PROJECT_CONTEXT.md`, and future subdirs
- `docker-compose.yml` — Local PostgreSQL 16 service
- `.env.example` — Safe local environment variable template

## 4. Non-Negotiable Architecture Boundaries

1. PHANTOM's cloud control plane must **not** receive proprietary source code by default.
2. Customer-side execution must remain separate from the SaaS control plane.
3. The Java connector and untrusted code runner must be separate trust boundaries; untrusted code must never execute with connector privileges.
4. Future execution jobs must be isolated, disposable, and policy-controlled.
5. No arbitrary shell execution from the cloud control plane.
6. No automatic production chaos experiments.
7. Never commit secrets, `.env`, private keys, tokens, or customer credentials.

## 5. Implemented Components

### Milestone 1 (Platform Foundation)
- `PhantomApiApplication`, `PhantomProperties`, `WebConfig`
- `HealthController` (`GET /api/v1/health`), `HealthService`, `HealthResponse`
- React + TypeScript + Vite minimal dark-mode shell (`frontend/`)
- `docker-compose.yml`, `.env.example`, `README.md`, `docs/architecture/overview.md`, ADRs `0001`–`0006`

### Milestone 2 (PostgreSQL Persistence Foundation)
- **Database Config (`application.yml`):** `PHANTOM_DB_URL`, `PHANTOM_DB_USERNAME`, `PHANTOM_DB_PASSWORD`, HikariCP pool defaults, `spring.jpa.hibernate.ddl-auto=validate`, `spring.jpa.open-in-view=false`, Flyway enabled, Actuator liveness/readiness probe groups (`readiness` includes `db`, `show-details: when_authorized`).
- **Flyway Migration (`V1__create_initial_domain_tables.sql`):**
  - `tenants` (`id`, `name`, `slug` unique, `status` in `ACTIVE`/`SUSPENDED`, `created_at`, `updated_at`)
  - `projects` (`id`, `tenant_id`, `name`, `slug`, `description`, `created_at`, `updated_at`; unique `(tenant_id, slug)`, unique `(id, tenant_id)`, index on `tenant_id`)
  - `execution_environments` (`id`, `tenant_id`, `project_id`, `name`, `environment_type` in `DEVELOPMENT`/`STAGING`/`PRODUCTION`, `status` in `ACTIVE`/`DISABLED`, `created_at`, `updated_at`; composite FK `(project_id, tenant_id) REFERENCES projects(id, tenant_id)` preventing cross-tenant references; unique `(project_id, name)`; indexes on `tenant_id` and `project_id`)
- **Domain & Service Layer:**
  - `Tenant`, `TenantStatus`, `TenantRepository`
  - `Project`, `ProjectRepository`
  - `ExecutionEnvironment`, `EnvironmentType`, `EnvironmentStatus`, `ExecutionEnvironmentRepository`
  - `DomainProvisioningService` (transactional internal provisioning with parent & slug validation; no public unauthenticated CRUD endpoints)
- **Health (`HealthController`):** Returns `200 OK` when `UP`, `503 Service Unavailable` when `DOWN`, without exposing DB credentials or JDBC URLs.

## 6. Commands to Run

- **Start local PostgreSQL:** `docker compose up -d`
- **Backend build & test:** `.\mvnw.cmd test package` (or `./mvnw test package`)
- **Backend run (runs Flyway migrations on startup):** `.\mvnw.cmd -pl control-plane/phantom-api spring-boot:run`
- **Frontend install & lint & build:** `cd frontend && npm install && npm run lint && npm run build`
- **Frontend dev server:** `cd frontend && npm run dev`

## 7. Verified Checks (Milestone 2)

- `.\mvnw.cmd test package` — **PASSED** (`BUILD SUCCESS`)
  - `DomainProvisioningServiceTest`: 4/4 passed
  - `HealthControllerTest`: 2/2 passed
  - `PostgresPersistenceIntegrationTest`: 4/4 **SKIPPED** (`@Testcontainers(disabledWithoutDocker = true)` because Docker Desktop daemon was not running on the host)

## 8. Known Limitations

- Global `mvn` is not installed on the local machine; use `.\mvnw.cmd` / `./mvnw`.
- Docker Desktop daemon was not running during Milestone 2 verification, so Testcontainers PostgreSQL integration tests (`PostgresPersistenceIntegrationTest`) were skipped and live Flyway execution against PostgreSQL remains to be verified in a Docker-enabled environment.
- Authentication/authorization, public CRUD APIs, Kafka, Redis, and OpenTelemetry are intentionally deferred to later milestones.

## 9. Milestone Status

- **Current Milestone:** Milestone 2 — PostgreSQL Persistence Foundation (**Implemented; Testcontainers suite pending Docker daemon**)
- **Next Milestone:** Milestone 3 — Customer-side Java connector protocol, registration, and outbound heartbeat channel.
