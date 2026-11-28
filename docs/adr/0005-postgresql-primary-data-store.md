# ADR 0005: PostgreSQL as Primary Relational Data Store

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

The control plane requires a reliable, ACID-compliant relational database for configuration, policies, execution metadata, and audit trails.

## Decision

Use **PostgreSQL** (PostgreSQL 16 in local Docker Compose) as the primary relational data store.

## Consequences

- Strong transactional integrity, JSONB support for flexible metadata, and broad operational maturity.
- Local development uses a containerized PostgreSQL instance configured via environment variables.
