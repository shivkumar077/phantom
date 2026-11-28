# ADR 0002: Modular Monolith for Initial Control Plane

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Early-stage platforms often suffer from premature microservice decomposition, introducing distributed-system overhead, network latency, and operational complexity before domain boundaries stabilize.

## Decision

The PHANTOM SaaS control plane (`control-plane/phantom-api`) starts as a **modular monolith** with clear internal package boundaries.

## Consequences

- Rapid, cohesive development and refactoring with a single deployable artifact.
- Clear module boundaries allow future extraction of independent services if scale or team ownership demands it.
