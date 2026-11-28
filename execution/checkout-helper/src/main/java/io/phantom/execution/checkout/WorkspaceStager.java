package io.phantom.execution.checkout;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Manages per-tenant, per-job, per-attempt isolated source workspaces,
 * preventing path traversal, symlinks, and unbounded disk usage.
 */
public final class WorkspaceStager {

    public Path createAttemptWorkspace(
            Path workspaceRoot,
            UUID tenantId,
            UUID jobId,
            int attemptNumber
    ) throws IOException {
        Path normalizedRoot = workspaceRoot.toAbsolutePath().normalize();
        Files.createDirectories(normalizedRoot);
        Path attemptDir = normalizedRoot
                .resolve(tenantId.toString())
                .resolve(jobId.toString())
                .resolve("attempt-" + attemptNumber)
                .normalize();
        if (!attemptDir.startsWith(normalizedRoot) || attemptDir.equals(normalizedRoot)) {
            throw new SecurityException("Invalid workspace path");
        }
        if (Files.exists(attemptDir)) {
            throw new IllegalStateException(
                    "Workspace already exists for job " + jobId + " attempt " + attemptNumber);
        }
        return Files.createDirectories(attemptDir);
    }

    public Path resolveSafeChild(Path jobWorkspace, String relativePath) {
        Path normalizedBase = jobWorkspace.toAbsolutePath().normalize();
        Path resolved = normalizedBase.resolve(relativePath).normalize();
        if (!resolved.startsWith(normalizedBase)) {
            throw new SecurityException("Path traversal detected: " + relativePath);
        }
        if (Files.isSymbolicLink(resolved)) {
            throw new SecurityException("Unsafe symbolic link rejected: " + relativePath);
        }
        return resolved;
    }

    public long verifySizeAndNoSymlinks(Path jobWorkspace, long maxBytes) throws IOException {
        if (jobWorkspace == null || !Files.isDirectory(jobWorkspace)) {
            throw new IllegalStateException("Workspace directory does not exist");
        }
        AtomicLong totalBytes = new AtomicLong(0);
        Files.walkFileTree(jobWorkspace, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (Files.isSymbolicLink(dir)) {
                    throw new SecurityException("Symbolic link directory rejected: " + dir.getFileName());
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (Files.isSymbolicLink(file)) {
                    throw new SecurityException("Symbolic link file rejected: " + file.getFileName());
                }
                if (totalBytes.addAndGet(attrs.size()) > maxBytes) {
                    throw new IllegalStateException("Workspace exceeds maximum size limit of " + maxBytes + " bytes");
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return totalBytes.get();
    }

    public void cleanup(Path jobWorkspace) throws IOException {
        if (jobWorkspace == null || !Files.exists(jobWorkspace)) {
            return;
        }
        try (var stream = Files.walk(jobWorkspace)) {
            stream.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ex) {
                            throw new IllegalStateException("Failed to clean up workspace path: " + path.getFileName(), ex);
                        }
                    });
        }
    }
}
