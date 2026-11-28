package io.phantom.controlplane.integrations.github.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobResult;
import io.phantom.controlplane.domain.job.ExecutionJobStatus;
import io.phantom.controlplane.integrations.github.auth.GitHubAppAuthService;
import io.phantom.controlplane.integrations.github.auth.GitHubInstallationToken;
import io.phantom.controlplane.integrations.github.client.GitHubApiClient;
import io.phantom.controlplane.integrations.github.client.GitHubCheckRunContracts;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Synchronizes durable {@link ExecutionJob} lifecycle transitions with GitHub Check Runs
 * bound to the exact head commit SHA. Never fabricates Check Run IDs when unconfigured.
 */
@Service
public class GitHubCheckRunSyncService {

    public static final String CHECK_NAME = "PHANTOM / JAVA_UNIT_TEST";

    private final GitHubAppProperties properties;
    private final GitHubAppAuthService authService;
    private final GitHubApiClient gitHubApiClient;
    private final ObjectMapper objectMapper;

    public GitHubCheckRunSyncService(
            GitHubAppProperties properties,
            GitHubAppAuthService authService,
            GitHubApiClient gitHubApiClient,
            ObjectMapper objectMapper
    ) {
        this.properties = properties;
        this.authService = authService;
        this.gitHubApiClient = gitHubApiClient;
        this.objectMapper = objectMapper;
    }

    public void onJobQueued(ExecutionJob job) {
        if (!isConfigured() || job.getGithubCheckRunId() != null) {
            return;
        }
        var repo = job.getRepository();
        GitHubInstallationToken token = authService.getInstallationToken(
                repo.getInstallation().getGithubInstallationId());
        var req = new GitHubCheckRunContracts.CreateCheckRunRequest(
                CHECK_NAME,
                job.getCommitSha(),
                "queued",
                job.getId().toString(),
                job.getCreatedAt(),
                new GitHubCheckRunContracts.CheckRunOutput(
                        "Queued for private execution",
                        "PHANTOM queued JAVA_UNIT_TEST for commit " + job.getCommitSha(),
                        null
                )
        );
        var response = gitHubApiClient.createCheckRun(
                token, repo.getOwnerLogin(), repo.getRepositoryName(), req);
        job.assignGithubCheckRunId(response.id());
    }

    public void onJobRunning(ExecutionJob job) {
        if (!isConfigured() || job.getGithubCheckRunId() == null) {
            return;
        }
        var repo = job.getRepository();
        GitHubInstallationToken token = authService.getInstallationToken(
                repo.getInstallation().getGithubInstallationId());
        gitHubApiClient.updateCheckRun(
                token,
                repo.getOwnerLogin(),
                repo.getRepositoryName(),
                job.getGithubCheckRunId(),
                new GitHubCheckRunContracts.UpdateCheckRunRequest(
                        "in_progress",
                        null,
                        null,
                        new GitHubCheckRunContracts.CheckRunOutput(
                                "Running isolated Maven unit tests",
                                "Executing in customer-side private runner",
                                null
                        )
                )
        );
    }

    public void onJobCompleted(ExecutionJob job, ExecutionJobResult result) {
        if (!isConfigured() || job.getGithubCheckRunId() == null) {
            return;
        }
        var repo = job.getRepository();
        GitHubInstallationToken token = authService.getInstallationToken(
                repo.getInstallation().getGithubInstallationId());

        String conclusion = switch (job.statusEnum()) {
            case COMPLETED -> "success";
            case TIMED_OUT -> "timed_out";
            case CANCELLED -> "cancelled";
            default -> "failure";
        };
        String summary = formatResultSummary(job.statusEnum(), result);

        gitHubApiClient.updateCheckRun(
                token,
                repo.getOwnerLogin(),
                repo.getRepositoryName(),
                job.getGithubCheckRunId(),
                new GitHubCheckRunContracts.UpdateCheckRunRequest(
                        "completed",
                        conclusion,
                        Instant.now(),
                        new GitHubCheckRunContracts.CheckRunOutput(
                                "PHANTOM " + conclusion.toUpperCase(),
                                summary,
                                null
                        )
                )
        );
    }

    private String formatResultSummary(ExecutionJobStatus status, ExecutionJobResult result) {
        if (result == null) {
            return "Job finished with status " + status;
        }
        try {
            JsonNode metrics = objectMapper.readTree(result.getSummaryMetrics());
            int total = metrics.path("totalTests").asInt(0);
            int passed = metrics.path("passedTests").asInt(0);
            int failed = metrics.path("failedTests").asInt(0);
            int skipped = metrics.path("skippedTests").asInt(0);
            String category = result.getFailureCategory() != null ? result.getFailureCategory() : "NONE";
            return String.format(
                    "Status: %s | Total: %d | Passed: %d | Failed: %d | Skipped: %d | Failure: %s",
                    status, total, passed, failed, skipped, category);
        } catch (Exception ex) {
            return "Job finished with status " + status;
        }
    }

    private boolean isConfigured() {
        return properties.appId() != null && !properties.appId().isBlank()
                && properties.privateKeyPem() != null && !properties.privateKeyPem().isBlank();
    }
}
