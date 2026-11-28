package io.phantom.execution.checkout.transfer;

import io.phantom.execution.checkout.WorkspaceStager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceTransferHardeningTest {

    @TempDir
    Path tempDir;

    @Test
    void concurrentSingleUseTokenAllowsExactlyOneConsumer() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        byte[] data = createZip(List.of(new Entry("pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8))));
        WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                tenantId, jobId, 1, "acme/repo", "a".repeat(40),
                WorkspaceArchivePackager.sha256Hex(data), data.length);

        WorkspaceTransferRegistry registry = new WorkspaceTransferRegistry(Clock.systemUTC(), 100_000L);
        WorkspaceTransferToken token = registry.issueSingleUseToken(binding, Duration.ofMinutes(1));

        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger failures = new AtomicInteger(0);

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        registry.stageArchive(token.rawToken(), binding, data);
                        successes.incrementAndGet();
                    } catch (SecurityException ex) {
                        failures.incrementAndGet();
                    }
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        assertThat(successes.get()).isEqualTo(1);
        assertThat(failures.get()).isEqualTo(threads - 1);
    }

    @Test
    void rejectsDecompressionBombDuplicatesAbsoluteWindowsPathsAndExcessiveDepth() throws Exception {
        // 1. Decompression bomb: highly compressible 64KB of zeros -> limit 4KB
        byte[] zeros = new byte[65_536];
        byte[] bombZip = createZip(List.of(new Entry("big.txt", zeros)));
        assertThat(bombZip.length).isLessThan(1024);
        String bombSha = WorkspaceArchivePackager.sha256Hex(bombZip);
        Path bombDir = tempDir.resolve("bomb");
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                bombZip, bombSha, bombDir, 4096L, 8192L, 100, 10))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("decompression bomb");

        // 2. Duplicate / case-colliding entries
        byte[] dupZip = createZip(List.of(
                new Entry("pom.xml", "a".getBytes(StandardCharsets.UTF_8)),
                new Entry("Pom.xml", "b".getBytes(StandardCharsets.UTF_8))));
        String dupSha = WorkspaceArchivePackager.sha256Hex(dupZip);
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                dupZip, dupSha, tempDir.resolve("dup"), 10_000L))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Duplicate or case-colliding");

        // 3. Absolute POSIX path & Windows drive path
        byte[] absZip = createZip(List.of(new Entry("/etc/passwd", "x".getBytes(StandardCharsets.UTF_8))));
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                absZip, WorkspaceArchivePackager.sha256Hex(absZip), tempDir.resolve("abs"), 10_000L))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Absolute or Windows-style");

        byte[] winZip = createZip(List.of(new Entry("C:\\Windows\\win.ini", "x".getBytes(StandardCharsets.UTF_8))));
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                winZip, WorkspaceArchivePackager.sha256Hex(winZip), tempDir.resolve("win"), 10_000L))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Absolute or Windows-style");

        // 4. Excessive nesting depth
        byte[] deepZip = createZip(List.of(new Entry("a/b/c/d/e/f.txt", "x".getBytes(StandardCharsets.UTF_8))));
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                deepZip, WorkspaceArchivePackager.sha256Hex(deepZip), tempDir.resolve("deep"), 10_000L, 10_000L, 100, 3))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("nesting depth");

        // 5. Excessive entry count
        byte[] manyZip = createZip(List.of(
                new Entry("f1.txt", "1".getBytes(StandardCharsets.UTF_8)),
                new Entry("f2.txt", "2".getBytes(StandardCharsets.UTF_8)),
                new Entry("f3.txt", "3".getBytes(StandardCharsets.UTF_8))));
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                manyZip, WorkspaceArchivePackager.sha256Hex(manyZip), tempDir.resolve("many"), 10_000L, 10_000L, 2, 10))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("maxEntries");

        // 6. Truncated/corrupted archive
        byte[] validZip = createZip(List.of(new Entry("pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8))));
        byte[] truncated = new byte[validZip.length / 2];
        System.arraycopy(validZip, 0, truncated, 0, truncated.length);
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                truncated, WorkspaceArchivePackager.sha256Hex(truncated), tempDir.resolve("trunc"), 10_000L))
                .isInstanceOf(Exception.class);
    }

    @Test
    void rejectsOversizedHttpUploadWith413AndUnauthenticatedDownloadWith403() throws Exception {
        WorkspaceTransferRegistry registry = new WorkspaceTransferRegistry(Clock.systemUTC(), 128L);
        try (LocalWorkspaceTransferServer server = new LocalWorkspaceTransferServer(registry, 0, null, false)) {
            server.start();
            WorkspaceInitClient client = new WorkspaceInitClient(new WorkspaceStager());

            UUID tenantId = UUID.randomUUID();
            UUID jobId = UUID.randomUUID();
            byte[] oversized = new byte[512];
            WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                    tenantId, jobId, 1, "acme/repo", "a".repeat(40),
                    WorkspaceArchivePackager.sha256Hex(oversized), oversized.length);
            WorkspaceTransferToken token = registry.issueSingleUseToken(binding, Duration.ofMinutes(1));

            assertThatThrownBy(() -> client.uploadWorkspace(server.baseUri(), token, binding, oversized))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("413");

            // Unauthenticated / invalid token download rejected with 403
            WorkspaceTransferToken fakeToken = new WorkspaceTransferToken("invalid-token", token.expiresAt());
            Path target = tempDir.resolve("unauth-ws");
            assertThatThrownBy(() -> client.downloadAndStageWorkspace(
                    server.baseUri(), fakeToken, tenantId, jobId, 1,
                    "acme/repo", "a".repeat(40), "0".repeat(64), target, 128L))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("403");
            assertThat(Files.exists(target)).isFalse();
        }
    }

    private record Entry(String name, byte[] data) {
    }

    private byte[] createZip(List<Entry> entries) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Entry e : entries) {
                zos.putNextEntry(new ZipEntry(e.name()));
                zos.write(e.data());
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }
}
