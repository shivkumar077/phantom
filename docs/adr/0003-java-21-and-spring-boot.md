# ADR 0003: Java 21+ and Spring Boot 3.x for Backend Services

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

PHANTOM requires a mature, strongly typed, enterprise-grade backend ecosystem with long-term support, strong observability primitives, and shared tooling between the control plane and the customer-side Java connector.

## Decision

Standardize backend development on **Java 21+** and **Spring Boot 3.x** (starting with Spring Boot 3.4.5).

## Consequences

- Access to modern Java language features (records, pattern matching, virtual threads).
- Mature production features via Spring Boot Actuator, externalized configuration, and OpenTelemetry ecosystem support.
