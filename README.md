# PHANTOM

**Break systems before they break you.**

PHANTOM is an Enterprise Reliability Intelligence Platform designed to help engineering teams evaluate whether software changes and infrastructure can withstand failures, performance degradation, and unexpected conditions before those problems affect customers.

---

## Architecture Direction

PHANTOM is built around a **hybrid architecture**:

1. **SaaS Control Plane (`control-plane/`)** — Cloud-hosted coordination, orchestration, policy evaluation, and reliability intelligence UI/API. Implemented initially as a **modular monolith** in Java 21 + Spring Boot 3.x.
2. **Customer-Side Java Connector (`execution/connector/`)** — Lightweight, outbound-only agent running inside the customer's environment to bridge control-plane commands and local execution without transferring proprietary source code to PHANTOM's cloud.
3. **Private Execution Environment (`execution/`)** — Isolated, disposable, policy-controlled runners (container/Kubernetes-based in future milestones) that execute tests, fault injections, and simulations inside the customer boundary.
4. **Simulation & Intelligence (`intelligence/`)** — Change-aware analysis, failure modeling, and reliability scoring components.

> **Architectural Boundary:** Customer source code is **not** transferred to PHANTOM's cloud control plane by default. Untrusted customer code will never execute with connector privileges.

See [Architecture Overview](docs/architecture/overview.md) and the [ADR Index](docs/adr/README.md) for detailed design decisions.

---

## Technology Stack

- **Backend Control Plane:** Java 21+, Spring Boot 3.4.x, Maven (monorepo with Maven Wrapper)
- **Frontend:** React 19, TypeScript, Vite, ESLint, Prettier
- **Primary Data Store:** PostgreSQL 16 (via Docker Compose for local development)
- **Future Event Transport & Coordination:** Apache Kafka (when event-driven pipelines are introduced), Redis (short-lived coordination and caching)
- **Future Execution & Observability:** Kubernetes, OpenTelemetry, Prometheus, Grafana

---

## Repository Structure

```text
PHANTOM/
├── control-plane/          # SaaS control plane (Maven parent + phantom-api)
├── execution/              # Customer-side connector & private execution runners
├── intelligence/           # Simulation & reliability intelligence components
├── frontend/               # React + TypeScript + Vite web application
├── contracts/              # OpenAPI, AsyncAPI, and JSON Schema contracts
├── infrastructure/         # Docker, Postgres, Kafka, Redis, Prometheus, Grafana, OTel configs
├── security/               # Threat models and security policies
├── tests/                  # Integration, contract, and security test suites
├── docs/                   # Architecture, ADRs, runbooks, and project context
├── docker-compose.yml      # Local PostgreSQL development stack
├── pom.xml                 # Root Maven parent POM
├── mvnw / mvnw.cmd         # Maven Wrapper scripts
└── .env.example            # Safe example environment variables
```

---

## Prerequisites

- **Java 21+** (JDK 21 or newer)
- **Node.js 20+** and **npm**
- **Docker** and **Docker Compose** (for local PostgreSQL)
- Maven is **not** required globally; use the included `./mvnw` (Linux/macOS) or `.\mvnw.cmd` (Windows).

---

## Local Setup

1. **Clone the repository** and create your local environment file:

   ```bash
   cp .env.example .env
   ```

2. **Start PostgreSQL** via Docker Compose:

   ```bash
   docker compose up -d
   ```

   Verify PostgreSQL is healthy:

   ```bash
   docker compose ps
   ```

   > **Note:** Kafka and Redis are intentionally omitted in Milestone 1. They will be introduced in later milestones when event transport and distributed coordination are implemented.

3. **Run the Backend (`phantom-api`):**

   ```bash
   # Windows
   .\mvnw.cmd -pl control-plane/phantom-api spring-boot:run

   # Linux / macOS
   ./mvnw -pl control-plane/phantom-api spring-boot:run
   ```

   Verify the health endpoint:

   ```bash
   curl http://localhost:8080/api/v1/health
   ```

   Expected response:

   ```json
   {
     "application": "phantom-api",
     "status": "UP",
     "timestamp": "2026-11-28T18:30:00Z"
   }
   ```

   Spring Boot Actuator health is also available at `GET /actuator/health`.

4. **Run the Frontend:**

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

   Open `http://localhost:5173` in your browser.

---

## Environment Configuration

All runtime settings are externalized via environment variables (see `.env.example`):

| Variable | Default | Description |
| --- | --- | --- |
| `PHANTOM_APP_NAME` | `phantom-api` | Control-plane application identifier |
| `PHANTOM_ENV` | `local` | Runtime environment label |
| `SERVER_PORT` | `8080` | Control-plane HTTP port |
| `PHANTOM_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Allowed CORS origins for `/api/**` |
| `PHANTOM_DB_URL` | `jdbc:postgresql://localhost:5432/phantom` | PostgreSQL JDBC URL for `phantom-api` |
| `PHANTOM_DB_USERNAME` | `phantom` | Database username for `phantom-api` |
| `PHANTOM_DB_PASSWORD` | `phantom_local_dev` | Database password for `phantom-api` |
| `POSTGRES_DB` | `phantom` | Local PostgreSQL database name |
| `POSTGRES_USER` | `phantom` | Local PostgreSQL username |
| `POSTGRES_PASSWORD` | `phantom_local_dev` | Local PostgreSQL password |
| `POSTGRES_PORT` | `5432` | Host port mapped to PostgreSQL |
| `VITE_API_BASE_URL` | `http://localhost:8080` | Backend API base URL for Vite proxy/client |

---

## Database & Migrations

- **Schema Ownership:** Flyway owns all schema changes (`control-plane/phantom-api/src/main/resources/db/migration/`). Hibernate runs with `ddl-auto=validate` and never creates or alters tables.
- **Initial Schema (`V1__create_initial_domain_tables.sql`):**
  - `tenants` — Organization accounts (`id`, `name`, `slug`, `status`, timestamps).
  - `projects` — Tenant-scoped software projects with unique `(tenant_id, slug)`.
  - `execution_environments` — Project-scoped customer environments (`DEVELOPMENT`, `STAGING`, `PRODUCTION`) with a composite foreign key `(project_id, tenant_id)` referencing `projects(id, tenant_id)` to prevent cross-tenant references.
- **Running Migrations:** Migrations execute automatically when `phantom-api` starts against a running PostgreSQL instance.
- **Running Backend Tests:**
  ```bash
  # Windows (runs unit tests + Testcontainers PostgreSQL tests when Docker is running)
  .\mvnw.cmd test
  ```

---

## Current Implementation Status

- **Milestone 1 (Platform Foundation):** Complete
  - Maven monorepo and `control-plane/phantom-api` Spring Boot 3.4.x service with `GET /api/v1/health` and Actuator health integration.
  - React + TypeScript + Vite minimal dark-mode shell in `frontend/`.
  - Docker Compose configuration for local PostgreSQL.
  - Initial architecture overview, ADRs, and engineering context handoff (`docs/PROJECT_CONTEXT.md`).
- **Milestone 2 (PostgreSQL Persistence Foundation):** Complete (Testcontainers integration suite requires Docker daemon)
  - Spring Data JPA, PostgreSQL JDBC driver, Flyway migrations (`V1__create_initial_domain_tables.sql`), and Hibernate `ddl-auto=validate`.
  - Initial domain model (`Tenant`, `Project`, `ExecutionEnvironment`), repositories, and transactional `DomainProvisioningService`.
  - Actuator liveness/readiness probe separation (`db` included in readiness).

## Planned Development Milestones

- **Milestone 3:** Customer-side Java connector protocol, registration, and outbound heartbeat channel.
- **Milestone 4:** Isolated private execution runner, policy enforcement, and Kafka event transport.
- **Milestone 5:** OpenTelemetry, Prometheus/Grafana observability, and reliability intelligence scoring.
