# PHANTOM Architecture Overview

## 1. Purpose & Design Philosophy

PHANTOM is an Enterprise Reliability Intelligence Platform built on a **hybrid SaaS + private execution** model. Enterprise teams need deep, change-aware failure testing and infrastructure simulation without exfiltrating proprietary source code, internal topologies, or production credentials to a third-party cloud.

To satisfy both operational convenience and strict security boundaries, PHANTOM separates **control and intelligence** from **code access and execution**.

---

## 2. Core System Components

### 2.1 SaaS Control Plane (`control-plane/`)
- **Role:** Central coordination, experiment scheduling, policy management, reliability scoring, and web UI APIs.
- **Initial Shape:** Modular monolith (`phantom-api`) built on Java 21 and Spring Boot 3.x.
- **Data Store:** PostgreSQL for durable system-of-record state.
- **Boundary:** Never receives customer source code by default and never executes arbitrary shell commands against customer infrastructure.

### 2.2 Customer-Side Java Connector (`execution/connector/`)
- **Role:** Outbound-only agent deployed inside the customer's private network or CI/CD perimeter.
- **Responsibilities:** Authenticates to the SaaS control plane, pulls signed execution directives, dispatches isolated jobs to the private execution environment, and streams sanitized telemetry/results back to the control plane.
- **Boundary:** Operates with minimal control-plane communication privileges. It **does not** execute untrusted customer code inside its own process.

### 2.3 Private Execution Environment (`execution/`)
- **Role:** Ephemeral, isolated, policy-controlled runtime (future Kubernetes jobs / sandboxed containers) where customer builds, tests, and controlled fault simulations run.
- **Boundary:** Strictly separated from the connector trust boundary. Jobs are disposable, resource-bounded, and governed by explicit safety policies (no automatic production chaos experiments).

### 2.4 Simulation & Intelligence (`intelligence/`)
- **Role:** Change-aware impact analysis, failure-mode modeling, and reliability telemetry aggregation.
- **Integration:** Consumes structured metadata and sanitized execution telemetry—not raw proprietary source code—to surface actionable reliability risks.

---

## 3. Non-Negotiable Architectural Boundaries

1. **No Default Source Code Upload:** Customer source code remains inside the customer boundary.
2. **Trust Boundary Separation:** The Java connector and untrusted code runner are distinct trust boundaries; untrusted code never runs with connector privileges.
3. **Ephemeral & Policy-Controlled Execution:** Execution jobs must be isolated, disposable, and explicitly authorized by policy.
4. **No Arbitrary Cloud Shell Execution:** The SaaS control plane never invokes arbitrary shell commands.
5. **No Automatic Production Chaos:** Production environments are never targeted automatically.
6. **Zero Committed Secrets:** Credentials, tokens, and private keys are never committed to source control.

---

## 4. Planned Infrastructure Evolution

- **Milestone 1 (Current):** Local PostgreSQL via Docker Compose; `phantom-api` modular monolith with health endpoints; React + TypeScript shell.
- **Future Milestones:**
  - **Kafka:** Introduced when asynchronous event transport between control plane, telemetry ingestion, and intelligence pipelines is required.
  - **Redis:** Introduced for short-lived coordination, rate limiting, and distributed caching.
  - **OpenTelemetry / Prometheus / Grafana:** Introduced for end-to-end tracing and platform observability.
