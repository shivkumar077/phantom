# PHANTOM Connector Protocol (PCP) v1

`pcp/v1` is the outbound HTTPS + JSON protocol between the customer-side Java connector (`execution/connector/`) and the PHANTOM SaaS control plane (`control-plane/phantom-api/`).

## Operations

| Operation | Method & Path | Purpose |
| --- | --- | --- |
| Enrollment | `POST /pcp/v1/enroll` | Exchange one-time token (SHA-256 hashed) + local public key for client certificate |
| Heartbeat | `POST /pcp/v1/heartbeat` | Report identity, version, lifecycle state, capabilities, and health |
| Poll Jobs | `POST /pcp/v1/jobs/poll` | Atomically lease eligible jobs and issue Ed25519-signed manifests |
| Acknowledge Job | `POST /pcp/v1/jobs/{id}/ack` | Idempotently accept or reject a leased job (fencing-token checked) |
| Report Job Events | `POST /pcp/v1/jobs/{id}/events` | Stream ordered job events (DB-allocated `sequence_number`) |
| Submit Results | `POST /pcp/v1/jobs/{id}/results` | Upload sanitized reliability metrics (idempotent per attempt) |
| Complete Job | `POST /pcp/v1/jobs/{id}/complete` | Mark job terminal state (`COMPLETED`, `FAILED`, `TIMED_OUT`, etc.) |
| Telemetry Batch | `POST /pcp/v1/telemetry/batch` | Send bounded connector telemetry batches |
| Renew Certificate | `POST /pcp/v1/certificates/renew` | Rotate mTLS client certificate |

## Security, Leasing & Fencing

- **mTLS Authentication:** All post-enrollment `/pcp/v1/*` endpoints require a valid X.509 client certificate whose SHA-256 fingerprint matches an `ACTIVE` connector in PostgreSQL. Claimed `connectorId`/`tenantId`/`environmentId` in request metadata must match the certificate's registered identity.
- **Job Leasing & Fencing Tokens:** `poll` acquires a `PESSIMISTIC_WRITE` lock, sets `lease_expires_at`, and increments `attempt_number` and `fencing_token`. Stale attempts or expired leases are rejected.
- **Ed25519 Manifest Signing:** `ControlPlaneManifestSigner` signs canonical UTF-8 JSON bytes compatible with `connector-manifest`'s `ManifestVerifier`.
- **Fail-Closed CA Boundary:** `FailClosedCertificateAuthority` refuses to issue fake production certificates when no PKI/CA provider is configured.
