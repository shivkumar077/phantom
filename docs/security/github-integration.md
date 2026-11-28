# PHANTOM GitHub Integration Security

## Implemented Protections (Milestone 5)

- **HMAC-SHA256 Webhook Verification (`GitHubWebhookSignatureVerifier`):** Validates `X-Hub-Signature-256` against raw request bytes using constant-time `MessageDigest.isEqual` prior to JSON parsing.
- **Durable Delivery Idempotency (`github_webhook_events`):** Enforces a unique database constraint on `delivery_id` so duplicate deliveries cannot trigger duplicate jobs.
- **Request Size Limits:** Enforces `maxWebhookPayloadBytes` (default 1 MiB) before deserialization.
- **Tenant & Installation Authorization:** Verifies that `installation` is `ACTIVE`, `repository` is `ACTIVE`, and `repository.installation_id` + `tenant_id` match before processing PR or push events.
- **Exact Commit SHA Binding:** All `ExecutionJob` and `CreateCheckRunRequest` records require an exact commit SHA (never a mutable branch name).
- **Fork PR Restrictions:** Pull Requests from forks (`head.repo.fork == true` or `head.repo.id != base.repo.id`) set `is_fork_pr = true` and `privileged_execution_allowed = false`.
- **Short-Lived Token Handling (`GitHubAppAuthService`):** Caches installation tokens with expiry skew checks (`tokenSkewSeconds`), overrides `toString()` to redact tokens, and never logs private keys or raw webhook payloads.
- **Zero Cloud Source Storage:** No source code or build artifacts are stored in PostgreSQL.

## Remaining Integration Steps

- Register the GitHub App and inject credentials via a production secret manager.
- Implement the scheduler that dispatches queued `ExecutionJob` records to enrolled connectors as signed PCP v1 manifests.
