# PHANTOM Connector Security Model

## Trust Boundaries

1. **PHANTOM Cloud Control Plane** — Untrusted for direct code execution; issues signed manifests.
2. **Customer-Side Java Connector (`execution/connector/`)** — Trusted local control agent; holds mTLS credentials and verifies signatures.
3. **Trusted Local Execution Helpers** — Future isolated job-dispatch adapters.
4. **Untrusted Customer Code & Build Scripts** — Executed only in isolated, disposable runners (future milestone), never with connector privileges.

## Implemented Protections (Milestone 3)

- **Strict TLS / mTLS Context (`TlsContextFactory`):** Enforces X.509 truststore validation; never disables certificate or hostname verification.
- **Local Key Generation (`LocalKeyPairGenerator`):** Generates Ed25519 key pairs locally; private keys never leave the customer environment.
- **Ed25519 Manifest Verification (`ManifestVerifier`):** Verifies canonical JSON bytes (`CanonicalJsonSerializer`) against `TrustedPublicKeyProvider` before any runner dispatch.
- **Replay Protection (`InMemoryReplayProtectionCache`):** Tracks `(jobId, nonce)` until manifest `expiresAt`.
- **Execution Profile Allowlist & Policy (`ConservativeManifestPolicyValidator`):** Rejects arbitrary commands, unsupported profiles, excessive CPU/memory/duration, and unapproved network policies or image digests.
- **Credential Redaction (`CredentialRedactor`):** Redacts PEM private keys and bearer tokens from log strings.
- **Outbound-Only Runtime (`spring.main.web-application-type: none`):** No inbound HTTP server or remote admin endpoint.

## Future Work

- Production OS/KMS-backed `CredentialStore` (current `DevelopmentInMemoryCredentialStore` is dev-only).
- Control-plane enrollment & certificate issuance endpoints.
- Isolated Kubernetes/container runner execution.
