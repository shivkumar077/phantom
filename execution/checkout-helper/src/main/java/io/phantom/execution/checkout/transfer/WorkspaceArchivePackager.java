package io.phantom.execution.checkout.transfer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Packages and extracts isolated workspace archives with SHA-256 verification,
 * zip-slip path traversal protection, symlink rejection, and strict size limits.
 */
public final class WorkspaceArchivePackager {

    private WorkspaceArchivePackager() {
    }

    public static PackagedArchive packageDirectory(Path sourceDir, long maxBytes) throws IOException {
        if (sourceDir == null || !Files.isDirectory(sourceDir)) {
            throw new IllegalStateException("Source workspace does not exist");
        }
        Path normalizedRoot = sourceDir.toAbsolutePath().normalize();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        AtomicLong uncompressedBytes = new AtomicLong(0);

        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            Files.walkFileTree(normalizedRoot, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (Files.isSymbolicLink(dir)) {
                        throw new SecurityException("Symbolic link directory rejected: " + dir.getFileName());
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (Files.isSymbolicLink(file)) {
                        throw new SecurityException("Symbolic link file rejected: " + file.getFileName());
                    }
                    if (uncompressedBytes.addAndGet(attrs.size()) > maxBytes) {
                        throw new IllegalStateException("Workspace exceeds max size of " + maxBytes + " bytes");
                    }
                    String rel = normalizedRoot.relativize(file).toString().replace('\\', '/');
                    zos.putNextEntry(new ZipEntry(rel));
                    Files.copy(file, zos);
                    zos.closeEntry();
                    return FileVisitResult.CONTINUE;
                }
            });
        }

        byte[] archiveBytes = baos.toByteArray();
        if (archiveBytes.length > maxBytes) {
            throw new IllegalStateException("Compressed archive exceeds max size of " + maxBytes + " bytes");
        }
        return new PackagedArchive(archiveBytes, sha256Hex(archiveBytes));
    }

    public static void extractVerified(
            byte[] archiveBytes,
            String expectedSha256,
            Path targetDir,
            long maxBytes
    ) throws IOException {
        if (archiveBytes == null || archiveBytes.length == 0 || archiveBytes.length > maxBytes) {
            throw new IllegalStateException("Archive is empty or exceeds maxBytes");
        }
        String actualSha256 = sha256Hex(archiveBytes);
        if (!actualSha256.equalsIgnoreCase(expectedSha256)) {
            throw new SecurityException("Archive SHA-256 integrity check failed");
        }

        Path normalizedTarget = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(normalizedTarget);
        long totalExtracted = 0;

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
                    throw new SecurityException("Zip-slip path traversal rejected: " + name);
                }
                Path outPath = normalizedTarget.resolve(name).normalize();
                if (!outPath.startsWith(normalizedTarget)) {
                    throw new SecurityException("Zip-slip path escape rejected: " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(outPath);
                } else {
                    Files.createDirectories(outPath.getParent());
                    byte[] data = zis.readAllBytes();
                    totalExtracted += data.length;
                    if (totalExtracted > maxBytes) {
                        throw new IllegalStateException("Extracted workspace exceeds maxBytes");
                    }
                    Files.write(outPath, data);
                }
                zis.closeEntry();
            }
        }
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute SHA-256", ex);
        }
    }

    public record PackagedArchive(byte[] bytes, String sha256Hex) {
    }
}
