# PHANTOM Connector Architecture

## Overview

The PHANTOM Java Connector (`execution/connector/`) is an independent Maven multi-module project targeting Java 21 and Spring Boot 3.4.5. It runs inside the customer's perimeter with outbound-only HTTPS communication to the PHANTOM SaaS control plane.

## Modules

- `connector-security`: Canonical JSON serialization, Ed25519 signature verification, trusted public-key provider, strict TLS/mTLS `SSLContext`, credential redaction.
- `connector-identity`: `ConnectorIdentity`, local Ed25519 key-pair generation, `CredentialStore` abstraction (with dev-only in-memory implementation).
- `connector-protocol`: PCP v1 DTOs for all 9 operations, mockable `PcpTransport`, `JavaHttpPcpTransport`, and bounded-retry `HttpControlPlaneClient`.
- `connector-manifest`: `ExecutionProfile` allowlist, `SignedExecutionManifest`, `ManifestVerifier`, `ConservativeManifestPolicyValidator`, and `ReplayProtectionCache`.
- `connector-telemetry`: `HeartbeatPayloadBuilder` and `HeartbeatScheduler`.
- `connector-runner-client`: Trust-boundary `RunnerClient` interface (no runner implementation yet).
- `connector-orchestration`: 16-state `ConnectorLifecycleManager` and `JobCoordinator` (enforces manifest verification before `RunnerClient`).
- `connector-bootstrap`: Non-web Spring Boot application (`PhantomConnectorApplication`) and externalized `ConnectorProperties`.

## Lifecycle States

`UNREGISTERED` -> `REGISTRATION_PENDING` -> `AUTHENTICATED` -> `CONNECTED` -> `IDLE`, with explicit transitions to `DEGRADED`, `DISCONNECTED`, `QUARANTINED`, and `REVOKED`. Invalid transitions throw `IllegalStateException`.
