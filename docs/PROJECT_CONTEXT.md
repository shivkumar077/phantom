# PHANTOM — Project Context & Engineering Handoff

> **Read this file first on every future prompt.** It captures the locked architecture, implemented components, verified commands, and milestone state so you do not need to re-scan the entire repository.

## 1. Product Vision

**PHANTOM** is an Enterprise Reliability Intelligence Platform (*"Break systems before they break you."*). It evaluates whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before affecting customers, using a **hybrid SaaS control plane + customer-side private execution** architecture.

## 2. Locked Technology Choices

- **Backend:** Java 21+ (compiled with `--release 21`), Spring Boot 3.4.5, Maven monorepo (`./mvnw` / `.\mvnw.cmd` wrapper 3.3.2)
- **Frontend:** React 19, TypeScript 5.7, Vite 7, ESLint 9, Prettier 3
- **Primary Database:** PostgreSQL 16 (local Docker Compose)
- **Future Event Transport & Coordination:** Apache Kafka, Redis (not yet provisioned)
- **Future Execution & Observability:** Kubernetes, OpenTelemetry, Prometheus, Grafana

## 3. Repository Structure

- `pom.xml` — Root Maven parent (`io.phantom:phantom-parent:0.1.0-SNAPSHOT`, inherits `spring-boot-starter-parent:3.4.5`)
- `control-plane/pom.xml` — Control plane parent POM (`io.phantom:phantom-control-plane`)
- `control-plane/phantom-api/` — Modular monolith Spring Boot API (`io.phantom:phantom-api`)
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

## 5. Implemented Components (Milestone 1)

- **Backend (`control-plane/phantom-api/`):**
  - `PhantomApiApplication.java` — Main Spring Boot entry point
  - `config/PhantomProperties.java` — `@ConfigurationProperties(prefix = "phantom")`
  - `config/WebConfig.java` — CORS mapping for `/api/**`
  - `health/HealthController.java` — `GET /api/v1/health`
  - `health/HealthService.java` — Delegates to Spring Boot Actuator `HealthEndpoint`
  - `health/HealthResponse.java` — `{ application, status, timestamp }`
  - `resources/application.yml` — Env-driven config (`PHANTOM_APP_NAME`, `PHANTOM_ENV`, `SERVER_PORT`, `PHANTOM_CORS_ALLOWED_ORIGINS`)
  - `test/.../health/HealthControllerTest.java` — MockMvc tests for `/api/v1/health` and `/actuator/health`
- **Frontend (`frontend/`):**
  - Minimal dark engineering shell (`Header.tsx`, `PlatformStatusCard.tsx`, `styles/tokens.css`, `styles/global.css`)
  - Polls `/api/v1/health` when available and displays standby state when offline (no fabricated metrics)
- **Infrastructure & Docs:**
  - `docker-compose.yml` (PostgreSQL 16 with healthcheck & named volume `phantom_postgres_data`)
  - `.env.example`, `README.md`, `docs/architecture/overview.md`, `docs/adr/README.md` + ADRs `0001`–`0006`

## 6. Commands to Run

- **Backend build & test:** `.\mvnw.cmd test package` (or `./mvnw test package`)
- **Backend run:** `.\mvnw.cmd -pl control-plane/phantom-api spring-boot:run`
- **Frontend install & lint & build:** `cd frontend && npm install && npm run lint && npm run build`
- **Frontend dev server:** `cd frontend && npm run dev`
- **Local PostgreSQL:** `docker compose up -d` (validate with `docker compose config --quiet`)

## 7. Verified Checks (Milestone 1)

- `.\mvnw.cmd test package` — **PASSED** (2/2 tests in `HealthControllerTest`, packaged `phantom-api-0.1.0-SNAPSHOT.jar`)
- Live `GET /api/v1/health` — **PASSED** (`{"application":"phantom-api","status":"UP","timestamp":"..."}`)
- `npm run lint` (`eslint .`) — **PASSED**
- `npm run build` (`tsc -b && vite build`) — **PASSED**
- `docker compose config --quiet` — **PASSED**

## 8. Known Limitations

- Global `mvn` is not installed on the local machine; use the included Maven Wrapper (`.\mvnw.cmd` / `./mvnw`).
- Local JDK is Java 24; Maven compiles with `--release 21`.
- PostgreSQL persistence, Flyway migrations, Kafka, Redis, OpenTelemetry, and authentication are intentionally deferred to later milestones.
- `docker compose up -d` was not started persistently during Milestone 1 (only `docker compose config --quiet` was validated).

## 9. Milestone Status

- **Current Milestone:** Milestone 1 — Platform Foundation (**Complete**)
- **Next Milestone:** Milestone 2 — PostgreSQL persistence foundation, Flyway migrations, and initial control-plane domain model.
