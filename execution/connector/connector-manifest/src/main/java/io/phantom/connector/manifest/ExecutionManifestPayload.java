package io.phantom.connector.manifest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Canonical execution manifest payload covered by the control-plane Ed25519 signature.
 * Arbitrary shell commands or executable scripts are intentionally excluded from this contract.
 */
public record ExecutionManifestPayload(
        String protocolVersion,
        UUID jobId,
        UUID tenantId,
        UUID environmentId,
        Instant issuedAt,
        Instant expiresAt,
        String nonce,
        String repositoryId,
        String commitSha,
        String executionProfile,
        String runnerImageDigest,
        ResourceLimits resourceLimits,
        String networkPolicyProfile,
        List<String> permissions
) {
}
