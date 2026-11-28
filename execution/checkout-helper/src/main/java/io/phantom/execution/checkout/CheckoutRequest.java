package io.phantom.execution.checkout;

import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/**
 * Validated request to check out a repository at an exact commit SHA into an isolated workspace.
 */
public record CheckoutRequest(
        UUID jobId,
        String repositoryHttpsUrl,
        String commitSha,
        Path workspaceRoot,
        long maxWorkspaceBytes
) {
    public CheckoutRequest {
        Objects.requireNonNull(jobId, "jobId must not be null");
        if (repositoryHttpsUrl == null || repositoryHttpsUrl.isBlank()) {
            throw new IllegalArgumentException("repositoryHttpsUrl must not be blank");
        }
        if (commitSha == null || !commitSha.matches("^[0-9a-f]{40}([0-9a-f]{24})?$")) {
            throw new IllegalArgumentException("commitSha must be a full 40 or 64 char hex SHA");
        }
        Objects.requireNonNull(workspaceRoot, "workspaceRoot must not be null");
        if (maxWorkspaceBytes <= 0) {
            throw new IllegalArgumentException("maxWorkspaceBytes must be positive");
        }
    }
}
