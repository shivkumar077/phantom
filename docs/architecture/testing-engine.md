# PHANTOM Java Testing Engine

## Supported Scope (Milestone 7)

- **Profile:** `JAVA_UNIT_TEST` only (`JavaUnitTestProfileGuard` explicitly rejects unimplemented profiles).
- **Project Type:** Java 21 + Maven (`pom.xml`). Gradle and other languages are deferred to future milestones.

## End-to-End Workflow

1. GitHub PR (`opened`, `synchronize`, `reopened`) -> `GitHubWebhookService` -> `ExecutionJob` (`QUEUED`) + GitHub Check Run (`queued`).
2. Connector polls `POST /pcp/v1/jobs/poll` -> receives lease + Ed25519-signed manifest.
3. Connector acknowledges (`POST /pcp/v1/jobs/{id}/ack`) -> Check Run updated to `in_progress`.
4. Trusted `execution/checkout-helper/` requests a narrow short-lived token (`POST /pcp/v1/jobs/{id}/checkout-token`), clones & checks out exact `commitSha`, verifies `HEAD`, strips `.git`, stages `<root>/<tenantId>/<jobId>/attempt-<N>`, packages via `WorkspaceArchivePackager`, and uploads over customer-local HTTP (`LocalWorkspaceTransferServer`) with a single-use `WorkspaceTransferToken`.
5. `KubernetesJobSpecBuilder` provisions a disposable Pod (`phantom-job-<id>-a<attempt>`) with a per-job `emptyDir` `/workspace` populated by `workspace-init` (`WorkspaceInitClient` verifying SHA-256 + binding), and mounted `readOnly: true` in the untrusted `runner` container.
6. Isolated `execution/java-runner-images/` runs `phantom-maven-runner.sh` (`mvn -B -ntp -Duser.home=/tmp -Dmaven.repo.local=/tmp/.m2 -Dproject.build.directory=/tmp/target test`) as non-root UID/GID `10001`.
6. `MavenSurefireResultParser` parses `TEST-*.xml` (XXE disabled), `ResultSanitizer` bounds/redacts summaries, and connector submits structured results + completion via PCP v1.
7. `GitHubCheckRunSyncService` updates the GitHub Check Run with final conclusion and test counts.
