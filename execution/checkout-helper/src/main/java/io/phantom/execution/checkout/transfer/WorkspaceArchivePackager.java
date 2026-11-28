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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Hardened workspace archive packager and extractor.
 * Enforces SHA-256 integrity, streaming decompression-bomb limits, duplicate/case-collision
 * rejection, Windows/POSIX path-traversal rejection, entry count & depth caps, and symlink rejection.
 */
public final class WorkspaceArchivePackager {

    public static final int DEFAULT_MAX_ENTRIES = 10_000;
    public static final int DEFAULT_MAX_DEPTH = 32;
    private static final int BUFFER_SIZE = 8192;

    private WorkspaceArchivePackager() {
    }

    public static PackagedArchive packageDirectory(Path sourceDir, long maxBytes) throws IOException {
        if (sourceDir == null || !Files.isDirectory(sourceDir)) {
            throw new IllegalStateException("Source workspace does not exist");
        }
        Path normalizedRoot = sourceDir.toAbsolutePath().normalize();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        AtomicLong uncompressedBytes = new AtomicLong(0);
        AtomicInteger entryCount = new AtomicInteger(0);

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
                    if (entryCount.incrementAndGet() > DEFAULT_MAX_ENTRIES) {
                        throw new IllegalStateException("Workspace exceeds max entry count");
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
        extractVerified(archiveBytes, expectedSha256, targetDir, maxBytes, maxBytes, DEFAULT_MAX_ENTRIES, DEFAULT_MAX_DEPTH);
    }

    public static void extractVerified(
            byte[] archiveBytes,
            String expectedSha256,
            Path targetDir,
            long maxTotalBytes,
            long maxSingleFileBytes,
            int maxEntries,
            int maxDepth
    ) throws IOException {
        if (archiveBytes == null || archiveBytes.length == 0 || archiveBytes.length > maxTotalBytes) {
            throw new IllegalStateException("Archive is empty or exceeds maxBytes");
        }
        verifyEndOfCentralDirectory(archiveBytes);
        String actualSha256 = sha256Hex(archiveBytes);
        if (!MessageDigest.isEqual(
                actualSha256.toLowerCase(Locale.ROOT).getBytes(),
                expectedSha256.toLowerCase(Locale.ROOT).getBytes())) {
            throw new SecurityException("Archive SHA-256 integrity check failed");
        }

        Path normalizedTarget = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(normalizedTarget);

        Set<String> seenCaseInsensitive = new HashSet<>();
        long totalExtracted = 0;
        int entryCount = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(archiveBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    throw new SecurityException("Archive exceeds maxEntries limit of " + maxEntries);
                }

                String name = entry.getName();
                validateEntryName(name, maxDepth);

                String normalizedKey = name.endsWith("/")
                        ? name.substring(0, name.length() - 1).toLowerCase(Locale.ROOT)
                        : name.toLowerCase(Locale.ROOT);
                if (!seenCaseInsensitive.add(normalizedKey)) {
                    throw new SecurityException("Duplicate or case-colliding archive entry: " + name);
                }

                Path outPath = normalizedTarget.resolve(name).normalize();
                if (!outPath.startsWith(normalizedTarget) || outPath.equals(normalizedTarget)) {
                    throw new SecurityException("Zip-slip path escape rejected: " + name);
                }
                if (Files.isSymbolicLink(outPath.getParent())) {
                    throw new SecurityException("Unsafe symlink parent directory rejected");
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(outPath);
                } else {
                    Files.createDirectories(outPath.getParent());
                    long entryBytes = 0;
                    try (var out = Files.newOutputStream(outPath)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            entryBytes += read;
                            totalExtracted += read;
                            if (entryBytes > maxSingleFileBytes) {
                                throw new SecurityException("Single file exceeds maxSingleFileBytes: " + name);
                            }
                            if (totalExtracted > maxTotalBytes) {
                                throw new SecurityException("Extracted workspace exceeds maxTotalBytes (decompression bomb rejected)");
                            }
                            out.write(buffer, 0, read);
                        }
                    }
                }
                zis.closeEntry();
            }
        }

        if (entryCount == 0) {
            throw new IllegalStateException("Archive contains no entries (truncated or empty)");
        }
    }

    private static void verifyEndOfCentralDirectory(byte[] archiveBytes) {
        int minSearch = Math.max(0, archiveBytes.length - 65_557);
        for (int i = archiveBytes.length - 22; i >= minSearch; i--) {
            if (archiveBytes[i] == 0x50
                    && archiveBytes[i + 1] == 0x4B
                    && archiveBytes[i + 2] == 0x05
                    && archiveBytes[i + 3] == 0x06) {
                return;
            }
        }
        throw new SecurityException("Truncated or corrupted ZIP archive: missing End of Central Directory");
    }

    private static void validateEntryName(String name, int maxDepth) {
        if (name == null || name.isBlank() || name.indexOf('\0') >= 0) {
            throw new SecurityException("Invalid or empty archive entry name");
        }
        if (name.contains("\\") || name.startsWith("/") || name.matches("^[A-Za-z]:.*")) {
            throw new SecurityException("Absolute or Windows-style path rejected: " + name);
        }
        String[] segments = name.split("/");
        if (segments.length > maxDepth) {
            throw new SecurityException("Archive entry exceeds max nesting depth of " + maxDepth);
        }
        for (String seg : segments) {
            if ("..".equals(seg) || ".".equals(seg)) {
                throw new SecurityException("Path traversal segment rejected: " + name);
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
