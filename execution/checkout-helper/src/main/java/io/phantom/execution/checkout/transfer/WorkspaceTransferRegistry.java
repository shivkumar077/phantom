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
 * Thread-safe, atomic registry for single-use workspace transfer tokens and staged archives.
 */
public final class WorkspaceTransferRegistry {

    public enum TransferState {
        TOKEN_ISSUED,
        STAGED,
        CONSUMED,
        FAILED,
        CLEANED_UP
    }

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

    public long maxArchiveBytes() {
        return maxArchiveBytes;
    }

    public WorkspaceTransferToken issueSingleUseToken(
            WorkspaceTransferBinding binding,
            Duration ttl
    ) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String tokenStr = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant expiresAt = Instant.now(clock).plus(ttl);
        tokens.put(sha256(tokenStr), new TokenRecord(binding, expiresAt));
        return new WorkspaceTransferToken(tokenStr, expiresAt);
    }

    public void stageArchive(
            String rawToken,
            WorkspaceTransferBinding claimedBinding,
            byte[] archiveBytes
    ) {
        if (archiveBytes == null || archiveBytes.length == 0 || archiveBytes.length > maxArchiveBytes) {
            throw new IllegalStateException("Archive is empty or exceeds maximum allowed bytes");
        }
        TokenRecord record = consumeTokenAtomically(rawToken, claimedBinding);
        String actualSha = WorkspaceArchivePackager.sha256Hex(archiveBytes);
        if (!actualSha.equalsIgnoreCase(record.binding.archiveSha256())
                || archiveBytes.length != record.binding.archiveSizeBytes()) {
            staged.put(stageKey(record.binding),
                    new StagedEntry(record.binding, new byte[0], TransferState.FAILED));
            throw new SecurityException("Archive digest or size does not match authorized binding");
        }
        staged.put(stageKey(record.binding),
                new StagedEntry(record.binding, archiveBytes, TransferState.STAGED));
    }

    public StagedEntry consumeStagedArchive(
            String rawToken,
            UUID tenantId,
            UUID jobId,
            int attemptNumber,
            String repositoryId,
            String commitSha
    ) {
        String key = tenantId + ":" + jobId + ":" + attemptNumber;
        StagedEntry current = staged.get(key);
        if (current == null || current.state() != TransferState.STAGED) {
            throw new SecurityException("No STAGED workspace available for tenant/job/attempt");
        }
        WorkspaceTransferBinding expected = new WorkspaceTransferBinding(
                tenantId, jobId, attemptNumber, repositoryId, commitSha,
                current.binding().archiveSha256(),
                current.binding().archiveSizeBytes()
        );
        consumeTokenAtomically(rawToken, expected);

        StagedEntry removed = staged.remove(key);
        if (removed == null || removed.state() != TransferState.STAGED) {
            throw new SecurityException("Workspace already consumed or unavailable");
        }
        return new StagedEntry(removed.binding(), removed.archiveBytes(), TransferState.CONSUMED);
    }

    public void cleanup(UUID tenantId, UUID jobId, int attemptNumber) {
        staged.remove(tenantId + ":" + jobId + ":" + attemptNumber);
    }

    public boolean hasStagedArchive(UUID tenantId, UUID jobId, int attemptNumber) {
        StagedEntry entry = staged.get(tenantId + ":" + jobId + ":" + attemptNumber);
        return entry != null && entry.state() == TransferState.STAGED;
    }

    private TokenRecord consumeTokenAtomically(String rawToken, WorkspaceTransferBinding claimed) {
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

        TokenRecord(WorkspaceTransferBinding binding, Instant expiresAt) {
            this.binding = binding;
            this.expiresAt = expiresAt;
        }
    }

    public record StagedEntry(WorkspaceTransferBinding binding, byte[] archiveBytes, TransferState state) {
    }
}
