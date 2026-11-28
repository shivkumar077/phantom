# PHANTOM GitHub App Integration

## Overview

PHANTOM integrates with GitHub via a **GitHub App** (never personal access tokens) to receive repository and Pull Request lifecycle events, bind execution jobs to exact commit SHAs, and publish Check Run results.

## Minimal Required Permissions

- **Metadata (Read):** Required to identify repositories and installation context.
- **Contents (Read):** Required by future customer-side execution boundaries to resolve commit metadata (source code is not stored in PHANTOM's cloud).
- **Pull requests (Read):** Required to extract PR numbers, head/base SHAs, and fork status.
- **Checks (Write):** Required to create and update GitHub Check Runs bound to exact commit SHAs.

**Subscribed Webhook Events:** `pull_request`, `push`, `installation`, `installation_repositories`, `check_suite`, `check_run`.

## Webhook Endpoint & Flow

`POST /api/v1/integrations/github/webhooks`

1. Enforces payload size limit (`phantom.github.max-webhook-payload-bytes`, default 1 MiB) and required headers (`X-GitHub-Delivery`, `X-GitHub-Event`, `X-Hub-Signature-256`).
2. Verifies HMAC-SHA256 signature over raw request bytes using constant-time `MessageDigest.isEqual` **before** JSON deserialization.
3. Deduplicates delivery IDs transactionally in PostgreSQL (`github_webhook_events.delivery_id` unique constraint).
4. Validates installation and repository ownership against the authorized PHANTOM tenant.
5. Persists Pull Request state and enqueues a durable `ExecutionJob` (`QUEUED`) bound to the exact `headSha` with `idempotency_key`.
6. Future scheduler converts queued `ExecutionJob` records into signed `pcp/v1` manifests for the customer-side connector.

## Environment Variables

- `PHANTOM_GITHUB_APP_ID` — GitHub App numeric ID
- `PHANTOM_GITHUB_PRIVATE_KEY_PEM` — PKCS#8 RSA private key PEM (never commit)
- `PHANTOM_GITHUB_WEBHOOK_SECRET` — Webhook HMAC-SHA256 secret (never commit)
- `PHANTOM_GITHUB_API_BASE_URL` — Defaults to `https://api.github.com`

## Registration Checklist (Manual Setup)

1. Create a GitHub App in your GitHub Organization settings.
2. Set Webhook URL to `https://<control-plane-host>/api/v1/integrations/github/webhooks` and generate a strong webhook secret.
3. Grant only Metadata (Read), Contents (Read), Pull requests (Read), and Checks (Write).
4. Subscribe to `pull_request`, `push`, `installation`, `installation_repositories`, `check_suite`, `check_run`.
5. Generate an RSA private key and inject `PHANTOM_GITHUB_APP_ID`, `PHANTOM_GITHUB_PRIVATE_KEY_PEM`, and `PHANTOM_GITHUB_WEBHOOK_SECRET` via secret manager / `.env` (untracked).
