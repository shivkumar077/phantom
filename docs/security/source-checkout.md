# PHANTOM Trusted Source Checkout Security

- **Trust Boundary:** `execution/checkout-helper/` is trusted customer-side infrastructure, strictly separated from the untrusted runner container. It never executes Maven or customer build scripts.
- **Credential Lifecycle:** Short-lived GitHub installation tokens are obtained via `POST /pcp/v1/jobs/{id}/checkout-token` (requiring mTLS + active job lease + active GitHub installation), held in `ScopedCheckoutCredential` (`char[]`), redacted in `toString()` and errors, and wiped immediately in `close()`. Tokens are never placed in signed manifests, PostgreSQL, or runner containers.
- **Safe Git Invocation:** `ProcessBuilderGitExecutor` passes explicit argument arrays (no shell string concatenation) with `GIT_TERMINAL_PROMPT=0` and verifies `git rev-parse HEAD` matches the exact requested `commitSha`.
- **Workspace Staging (`WorkspaceStager`):** Creates unique `<workspaceRoot>/<jobId>` directories, rejects path traversal (`..`), rejects symbolic links, enforces `maxWorkspaceBytes`, and cleans up on completion or failure.
