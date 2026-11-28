package io.phantom.execution.checkout.transfer;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Customer-side registry for single-use, short-lived workspace transfer authorizations
 * and staged archives. Enforces tenant, job, attempt, repository, and commit bindings.
 */
public final class WorkspaceTransferRegistry {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, TokenRecord> tokens = new ConcurrentHashMap<>();
    private final Map<String, StagedEntry> staged = new ConcurrentHashMap<>();
    private final Clock clock;
    private final long maxArchiveBytes;

    public WorkspaceTransferRegistry(Clock clock, long maxArchiveBytes) {
        this.clock = Objects.requireNonNull(clock);
        if (maxArchiveBytes <= 0) {
            throw new IllegalArgumentException("maxArchiveBytes must be positive");
        }
        this.maxArchiveBytes = maxArchiveBytes;
    }

    public WorkspaceTransferToken issueSingleUseToken(
            WorkspaceTransferBinding binding,
            Duration ttl
    ) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String tokenStr = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant expiresAt = Instant.now(clock).plus(ttl);
        tokens.put(sha256(tokenStr), new TokenRecord(binding, expiresAt, false));
        return new WorkspaceTransferToken(tokenStr, expiresAt);
    }

    public void stageArchive(
            String rawToken,
            WorkspaceTransferBinding claimedBinding,
            byte[] archiveBytes
    ) {
        TokenRecord record = consumeToken(rawToken, claimedBinding);
        if (archiveBytes == null || archiveBytes.length == 0 || archiveBytes.length > maxArchiveBytes) {
            throw new IllegalStateException("Archive is empty or exceeds maximum allowed bytes");
        }
        String actualSha = WorkspaceArchivePackager.sha256Hex(archiveBytes);
        if (!actualSha.equalsIgnoreCase(record.binding.archiveSha256())
                || archiveBytes.length != record.binding.archiveSizeBytes()) {
            throw new SecurityException("Archive digest or size does not match authorized binding");
        }
        staged.put(stageKey(record.binding), new StagedEntry(record.binding, archiveBytes));
    }

    public StagedEntry consumeStagedArchive(
            String rawToken,
            UUID tenantId,
            UUID jobId,
            int attemptNumber,
            String repositoryId,
            String commitSha
    ) {
        WorkspaceTransferBinding expected = new WorkspaceTransferBinding(
                tenantId, jobId, attemptNumber, repositoryId, commitSha,
                findExpectedSha(tenantId, jobId, attemptNumber),
                findExpectedSize(tenantId, jobId, attemptNumber)
        );
        consumeToken(rawToken, expected);
        StagedEntry entry = staged.remove(stageKey(expected));
        if (entry == null) {
            throw new IllegalStateException("No staged workspace found for job/attempt");
        }
        return entry;
    }

    public void cleanup(UUID tenantId, UUID jobId, int attemptNumber) {
        String key = tenantId + ":" + jobId + ":" + attemptNumber;
        staged.remove(key);
    }

    public boolean hasStagedArchive(UUID tenantId, UUID jobId, int attemptNumber) {
        return staged.containsKey(tenantId + ":" + jobId + ":" + attemptNumber);
    }

    private TokenRecord consumeToken(String rawToken, WorkspaceTransferBinding claimed) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new SecurityException("Missing transfer token");
        }
        String hash = sha256(rawToken);
        TokenRecord existing = tokens.get(hash);
        if (existing == null) {
            throw new SecurityException("Invalid transfer token");
        }
        synchronized (existing) {
            if (existing.used) {
                throw new SecurityException("Transfer token has already been used (replay rejected)");
            }
            if (!existing.expiresAt.isAfter(Instant.now(clock))) {
                throw new SecurityException("Transfer token has expired");
            }
            if (!existing.binding.equals(claimed)) {
                throw new SecurityException("Transfer binding mismatch (tenant/job/attempt/repo/commit)");
            }
            existing.used = true;
            return existing;
        }
    }

    private String findExpectedSha(UUID tenantId, UUID jobId, int attemptNumber) {
        StagedEntry entry = staged.get(tenantId + ":" + jobId + ":" + attemptNumber);
        if (entry == null) {
            throw new SecurityException("No authorized workspace staged for tenant/job/attempt");
        }
        return entry.binding().archiveSha256();
    }

    private long findExpectedSize(UUID tenantId, UUID jobId, int attemptNumber) {
        StagedEntry entry = staged.get(tenantId + ":" + jobId + ":" + attemptNumber);
        if (entry == null) {
            throw new SecurityException("No authorized workspace staged for tenant/job/attempt");
        }
        return entry.binding().archiveSizeBytes();
    }

    private static String stageKey(WorkspaceTransferBinding b) {
        return b.tenantId() + ":" + b.jobId() + ":" + b.attemptNumber();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to hash transfer token", ex);
        }
    }

    private static final class TokenRecord {
        final WorkspaceTransferBinding binding;
        final Instant expiresAt;
        boolean used;

        TokenRecord(WorkspaceTransferBinding binding, Instant expiresAt, boolean used) {
            this.binding = binding;
            this.expiresAt = expiresAt;
            this.used = used;
        }
    }

    public record StagedEntry(WorkspaceTransferBinding binding, byte[] archiveBytes) {
    }
}
