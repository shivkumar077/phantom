package io.phantom.execution.checkout.transfer;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable identity and integrity binding for a single workspace transfer.
 */
public record WorkspaceTransferBinding(
        UUID tenantId,
        UUID jobId,
        int attemptNumber,
        String repositoryId,
        String commitSha,
        String archiveSha256,
        long archiveSizeBytes
) {
    public WorkspaceTransferBinding {
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(jobId, "jobId must not be null");
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }
        if (repositoryId == null || repositoryId.isBlank()) {
            throw new IllegalArgumentException("repositoryId must not be blank");
        }
        if (commitSha == null || !commitSha.matches("^[0-9a-f]{40}([0-9a-f]{24})?$")) {
            throw new IllegalArgumentException("commitSha must be a valid hex SHA");
        }
        if (archiveSha256 == null || !archiveSha256.matches("^[0-9a-f]{64}$")) {
            throw new IllegalArgumentException("archiveSha256 must be a 64-char hex SHA-256");
        }
        if (archiveSizeBytes <= 0) {
            throw new IllegalArgumentException("archiveSizeBytes must be positive");
        }
    }
}
