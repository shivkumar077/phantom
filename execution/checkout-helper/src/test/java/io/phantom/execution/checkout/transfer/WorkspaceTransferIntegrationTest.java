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
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real-file, real-HTTP component integration tests for private customer workspace transfer.
 */
class WorkspaceTransferIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void transfersRealJavaMavenProjectAndRejectsReplayAndMismatches() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        String repoId = "acme/payments";
        String commitSha = "a".repeat(40);

        Path sourceDir = Files.createDirectory(tempDir.resolve("checked-out"));
        Files.writeString(sourceDir.resolve("pom.xml"), "<project><modelVersion>4.0.0</modelVersion></project>");
        Path testSrc = Files.createDirectories(sourceDir.resolve("src/test/java"));
        Files.writeString(testSrc.resolve("AppTest.java"), "class AppTest {}");

        var packaged = WorkspaceArchivePackager.packageDirectory(sourceDir, 1_000_000L);
        WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                tenantId, jobId, 1, repoId, commitSha, packaged.sha256Hex(), packaged.bytes().length);

        WorkspaceTransferRegistry registry = new WorkspaceTransferRegistry(Clock.systemUTC(), 1_000_000L);
        WorkspaceTransferToken uploadToken = registry.issueSingleUseToken(binding, Duration.ofMinutes(2));
        WorkspaceTransferToken downloadToken = registry.issueSingleUseToken(binding, Duration.ofMinutes(2));
        assertThat(uploadToken.toString()).doesNotContain(uploadToken.rawToken());

        try (LocalWorkspaceTransferServer server = new LocalWorkspaceTransferServer(registry, 0, null, false)) {
            server.start();
            WorkspaceInitClient client = new WorkspaceInitClient(new WorkspaceStager());

            // 1. Real HTTP upload
            client.uploadWorkspace(server.baseUri(), uploadToken, binding, packaged.bytes());
            assertThat(registry.hasStagedArchive(tenantId, jobId, 1)).isTrue();

            // 2. Replay upload token rejected
            assertThatThrownBy(() -> client.uploadWorkspace(
                    server.baseUri(), uploadToken, binding, packaged.bytes()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("403");

            // 3. Cross-tenant / wrong-job / wrong-attempt download rejected
            Path wrongTarget = tempDir.resolve("wrong-ws");
            assertThatThrownBy(() -> client.downloadAndStageWorkspace(
                    server.baseUri(), downloadToken, UUID.randomUUID(), jobId, 1,
                    repoId, commitSha, packaged.sha256Hex(), wrongTarget, 1_000_000L))
                    .isInstanceOf(SecurityException.class);
            assertThat(Files.exists(wrongTarget)).isFalse();

            // 4. Valid download & extraction
            Path runnerWorkspace = tempDir.resolve("runner-workspace");
            client.downloadAndStageWorkspace(
                    server.baseUri(), downloadToken, tenantId, jobId, 1,
                    repoId, commitSha, packaged.sha256Hex(), runnerWorkspace, 1_000_000L);

            assertThat(Files.exists(runnerWorkspace.resolve("pom.xml"))).isTrue();
            assertThat(Files.exists(runnerWorkspace.resolve("src/test/java/AppTest.java"))).isTrue();
            assertThat(registry.hasStagedArchive(tenantId, jobId, 1)).isFalse();

            // 5. Replay download token rejected
            Path replayTarget = tempDir.resolve("replay-ws");
            assertThatThrownBy(() -> client.downloadAndStageWorkspace(
                    server.baseUri(), downloadToken, tenantId, jobId, 1,
                    repoId, commitSha, packaged.sha256Hex(), replayTarget, 1_000_000L))
                    .isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void rejectsExpiredTokenOversizedArchiveCorruptedDigestAndZipSlip() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        String commitSha = "b".repeat(40);
        Instant now = Instant.parse("2026-11-29T01:15:00Z");

        // Expired token rejected
        WorkspaceTransferRegistry expiredRegistry = new WorkspaceTransferRegistry(
                Clock.fixed(now, ZoneOffset.UTC), 10_000L);
        WorkspaceTransferBinding binding = new WorkspaceTransferBinding(
                tenantId, jobId, 1, "acme/repo", commitSha, "c".repeat(64), 10);
        WorkspaceTransferToken expired = expiredRegistry.issueSingleUseToken(binding, Duration.ofSeconds(-5));

        assertThatThrownBy(() -> expiredRegistry.stageArchive(expired.rawToken(), binding, new byte[10]))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("expired");

        // Corrupted / interrupted SHA-256 rejected without leaving partial workspace
        Path partialTarget = tempDir.resolve("partial-ws");
        byte[] dummyZip = createZipWithEntry("pom.xml", "<project/>");
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                dummyZip, "0".repeat(64), partialTarget, 10_000L))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("SHA-256");
        assertThat(Files.exists(partialTarget)).isFalse();

        // Zip-slip path traversal rejected
        byte[] zipSlip = createZipWithEntry("../../etc/evil", "pwned");
        String zipSlipSha = WorkspaceArchivePackager.sha256Hex(zipSlip);
        Path slipTarget = tempDir.resolve("slip-ws");
        assertThatThrownBy(() -> WorkspaceArchivePackager.extractVerified(
                zipSlip, zipSlipSha, slipTarget, 10_000L))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("traversal");
        assertThat(Files.exists(slipTarget.resolve("../../etc/evil").normalize())).isFalse();

        // Oversized archive rejected
        Path bigDir = Files.createDirectory(tempDir.resolve("big-src"));
        Files.write(bigDir.resolve("large.bin"), new byte[2048]);
        assertThatThrownBy(() -> WorkspaceArchivePackager.packageDirectory(bigDir, 512L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds max size");

        // Cleanup removes staged archive
        WorkspaceTransferRegistry cleanupReg = new WorkspaceTransferRegistry(Clock.systemUTC(), 10_000L);
        byte[] okBytes = "hello".getBytes(StandardCharsets.UTF_8);
        WorkspaceTransferBinding okBinding = new WorkspaceTransferBinding(
                tenantId, jobId, 2, "acme/repo", commitSha,
                WorkspaceArchivePackager.sha256Hex(okBytes), okBytes.length);
        WorkspaceTransferToken okToken = cleanupReg.issueSingleUseToken(okBinding, Duration.ofMinutes(1));
        cleanupReg.stageArchive(okToken.rawToken(), okBinding, okBytes);
        assertThat(cleanupReg.hasStagedArchive(tenantId, jobId, 2)).isTrue();
        cleanupReg.cleanup(tenantId, jobId, 2);
        assertThat(cleanupReg.hasStagedArchive(tenantId, jobId, 2)).isFalse();
    }

    private byte[] createZipWithEntry(String name, String content) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry(name));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }
}
