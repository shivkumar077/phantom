# ADR 0006: Maven Monorepo Build Structure

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

PHANTOM includes multiple JVM components (`control-plane/`, future `execution/connector/`) alongside non-JVM components (`frontend/`, `contracts/`, `infrastructure/`) in a single repository.

## Decision

Adopt a **Maven monorepo** with a root `pom.xml` managing shared compiler, encoding, and Spring Boot dependency versions, accompanied by the Maven Wrapper (`mvnw` / `mvnw.cmd`).

## Consequences

- Consistent dependency and Java version alignment across all JVM modules.
- Reproducible builds without requiring a global Maven installation.
