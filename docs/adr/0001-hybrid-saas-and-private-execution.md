# ADR 0001: Hybrid SaaS Control Plane and Private Execution

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Enterprise engineering teams require reliability testing, failure simulation, and change-aware verification, but security and compliance policies prohibit uploading proprietary source code or exposing internal infrastructure directly to a third-party SaaS cloud.

## Decision

PHANTOM adopts a hybrid architecture:
- A cloud-hosted SaaS control plane manages orchestration, policy, and reliability intelligence.
- A customer-side connector and isolated private execution environment run inside the customer's perimeter.
- Customer source code is not transferred to PHANTOM's cloud by default.

## Consequences

- Strong data-residency and IP protection guarantees.
- Requires explicit protocol contracts (`contracts/`) between control plane and connector.
- Connector and untrusted code execution must remain separate trust boundaries.
