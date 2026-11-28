# PHANTOM Connector Onboarding Runbook

## Prerequisites

1. A provisioned `Tenant` and `ExecutionEnvironment` in PostgreSQL.
2. A configured `ConnectorCertificateAuthority` bean (default `FailClosedCertificateAuthority` refuses to issue fake certificates).
3. An externalized Ed25519 manifest signing key (`PHANTOM_PCP_SIGNING_KEY_ID`, `PHANTOM_PCP_SIGNING_PRIVATE_KEY_BASE64`).

## Enrollment Flow

1. Control plane issues a short-lived one-time enrollment token and stores only its **SHA-256 hash** in `connector_enrollment_tokens`.
2. Customer-side connector generates an Ed25519 key pair locally (`LocalKeyPairGenerator`) — private keys never leave the customer perimeter.
3. Connector calls `POST /pcp/v1/enroll` with the one-time token and public key.
4. Control plane marks the token used, issues a client certificate via `ConnectorCertificateAuthority`, registers the certificate's SHA-256 fingerprint in `connectors`, and records a `CONNECTOR_ENROLLED` audit event.

## Known Limitations

- Production PKI/CA integration (`ConnectorCertificateAuthority`) is not wired to an external CA in this milestone.
- mTLS termination at the ingress/Tomcat layer must be configured with client certificate forwarding (`jakarta.servlet.request.X509Certificate`) for production deployments.
