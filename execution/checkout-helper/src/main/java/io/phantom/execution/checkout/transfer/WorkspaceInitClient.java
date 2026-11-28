package io.phantom.execution.checkout.transfer;

import io.phantom.execution.checkout.WorkspaceStager;

import javax.net.ssl.SSLContext;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

/**
 * Client used by the trusted checkout helper (upload) and workspace-init initContainer (download).
 * Supports TLS/mTLS {@link SSLContext} and cleans up target workspace if verification fails.
 */
public final class WorkspaceInitClient {

    private final HttpClient httpClient;
    private final WorkspaceStager workspaceStager;

    public WorkspaceInitClient(WorkspaceStager workspaceStager) {
        this(workspaceStager, null);
    }

    public WorkspaceInitClient(WorkspaceStager workspaceStager, SSLContext sslContext) {
        this.workspaceStager = workspaceStager;
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER);
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        this.httpClient = builder.build();
    }

    public void uploadWorkspace(
            URI baseUri,
            WorkspaceTransferToken token,
            WorkspaceTransferBinding binding,
            byte[] archiveBytes
    ) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/transfer/v1/upload"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token.rawToken())
                .header("X-Phantom-Tenant-Id", binding.tenantId().toString())
                .header("X-Phantom-Job-Id", binding.jobId().toString())
                .header("X-Phantom-Attempt-Number", String.valueOf(binding.attemptNumber()))
                .header("X-Phantom-Repository-Id", binding.repositoryId())
                .header("X-Phantom-Commit-Sha", binding.commitSha())
                .header("X-Phantom-Archive-Sha256", binding.archiveSha256())
                .POST(HttpRequest.BodyPublishers.ofByteArray(archiveBytes))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 201) {
            throw new SecurityException("Workspace upload rejected: HTTP " + response.statusCode());
        }
    }

    public void downloadAndStageWorkspace(
            URI baseUri,
            WorkspaceTransferToken token,
            UUID tenantId,
            UUID jobId,
            int attemptNumber,
            String repositoryId,
            String commitSha,
            String expectedArchiveSha256,
            Path targetWorkspaceDir,
            long maxBytes
    ) throws IOException, InterruptedException {
        Path stagingTemp = targetWorkspaceDir.resolveSibling(
                targetWorkspaceDir.getFileName() + ".staging-" + UUID.randomUUID());
        try {
            HttpRequest request = HttpRequest.newBuilder(baseUri.resolve("/transfer/v1/download"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + token.rawToken())
                    .header("X-Phantom-Tenant-Id", tenantId.toString())
                    .header("X-Phantom-Job-Id", jobId.toString())
                    .header("X-Phantom-Attempt-Number", String.valueOf(attemptNumber))
                    .header("X-Phantom-Repository-Id", repositoryId)
                    .header("X-Phantom-Commit-Sha", commitSha)
                    .GET()
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new SecurityException("Workspace download rejected: HTTP " + response.statusCode());
            }

            WorkspaceArchivePackager.extractVerified(
                    response.body(), expectedArchiveSha256, stagingTemp, maxBytes);
            workspaceStager.verifySizeAndNoSymlinks(stagingTemp, maxBytes);

            Files.createDirectories(targetWorkspaceDir.getParent());
            Files.move(stagingTemp, targetWorkspaceDir);
        } catch (RuntimeException | IOException | InterruptedException ex) {
            workspaceStager.cleanup(stagingTemp);
            workspaceStager.cleanup(targetWorkspaceDir);
            throw ex;
        }
    }
}
