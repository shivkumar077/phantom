# PHANTOM Connector Protocol (PCP) v1

`pcp/v1` is the outbound HTTPS + JSON protocol between the customer-side Java connector (`execution/connector/`) and the PHANTOM SaaS control plane.

## Operations

| Operation | Method & Path | Purpose |
| --- | --- | --- |
| Enrollment | `POST /pcp/v1/enroll` | Exchange one-time token + local public key for client certificate |
| Heartbeat | `POST /pcp/v1/heartbeat` | Report identity, version, lifecycle state, capabilities, and health |
| Poll Jobs | `POST /pcp/v1/jobs/poll` | Fetch signed execution manifests |
| Acknowledge Job | `POST /pcp/v1/jobs/{id}/ack` | Accept or reject a polled job |
| Report Job Events | `POST /pcp/v1/jobs/{id}/events` | Stream lifecycle/progress events |
| Submit Results | `POST /pcp/v1/jobs/{id}/results` | Upload sanitized reliability metrics |
| Complete Job | `POST /pcp/v1/jobs/{id}/complete` | Mark job terminal state |
| Telemetry Batch | `POST /pcp/v1/telemetry/batch` | Send batched connector telemetry |
| Renew Certificate | `POST /pcp/v1/certificates/renew` | Rotate mTLS client certificate |

## Common Metadata & Error Handling

Every request carries `PcpRequestMetadata` (`protocolVersion`, `requestId`, `connectorId`, `tenantId`, `environmentId`, `timestamp`, `correlationId`). Failures return `PcpErrorResponse` with `errorCode`, `message`, `correlationId`, and `retryable`.

## Retry & Resilience

`HttpControlPlaneClient` uses `java.net.http.HttpClient` with configurable connect/request timeouts and bounded exponential backoff with jitter on `429`, `5xx`, and `IOException`. Non-retryable `4xx` errors fail immediately.

## Current Limitations

Control-plane `/pcp/v1/*` HTTP endpoints are not yet implemented; Milestone 3 defines the connector-side contracts, transport, and mockable client.
