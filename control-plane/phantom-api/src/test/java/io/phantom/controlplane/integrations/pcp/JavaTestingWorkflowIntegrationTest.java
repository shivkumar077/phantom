package io.phantom.controlplane.integrations.pcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorAuditEventRepository;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.github.GitHubInstallation;
import io.phantom.controlplane.domain.github.GitHubInstallationRepository;
import io.phantom.controlplane.domain.github.GitHubPullRequestRepository;
import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.github.GitHubRepositoryRepository;
import io.phantom.controlplane.domain.github.GitHubWebhookEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJobRepository;
import io.phantom.controlplane.domain.job.ExecutionJobResult;
import io.phantom.controlplane.domain.job.ExecutionJobResultRepository;
import io.phantom.controlplane.domain.job.ExecutionJobService;
import io.phantom.controlplane.domain.job.ExecutionJobStatus;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.integrations.github.auth.GitHubAppAuthService;
import io.phantom.controlplane.integrations.github.auth.GitHubInstallationToken;
import io.phantom.controlplane.integrations.github.client.GitHubApiClient;
import io.phantom.controlplane.integrations.github.client.GitHubCheckRunContracts;
import io.phantom.controlplane.integrations.github.config.GitHubAppProperties;
import io.phantom.controlplane.integrations.github.service.GitHubCheckRunSyncService;
import io.phantom.controlplane.integrations.github.webhook.GitHubWebhookService;
import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.JobDispatchService;
import io.phantom.controlplane.integrations.pcp.signing.ControlPlaneManifestSigner;
import io.phantom.controlplane.integrations.pcp.signing.ManifestSigningKeyProvider;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * End-to-end integration test (with mocked persistence/GitHub API) verifying:
 * GitHub PR -> queued job + Check Run -> PCP poll/lease -> checkout token ->
 * ack (in_progress) -> result submission -> completion -> Check Run updated.
 */
class JavaTestingWorkflowIntegrationTest {

    @Test
    void fullPullRequestToCheckRunLoopPreservesExactShaAndFencing() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();
        UUID connectorId = UUID.randomUUID();
        String headSha = "f".repeat(40);

        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Payments", "payments", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                envId, tenant, project, "ci", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        GitHubInstallation inst = new GitHubInstallation(
                UUID.randomUUID(), tenant, 1001L, "acme", "Organization", "ACTIVE");
        GitHubRepository repo = new GitHubRepository(
                UUID.randomUUID(), tenant, inst, 2002L, "acme", "payments", "main", "private", "ACTIVE");
        Connector connector = new Connector(connectorId, tenant, project, env, ConnectorStatus.ACTIVE);

        GitHubAppProperties ghProps = new GitHubAppProperties(
                "12345", "dummy-pem", "sec", URI.create("https://api.github.com"), 1_048_576, 60);
        GitHubAppAuthService ghAuth = mock(GitHubAppAuthService.class);
        when(ghAuth.getInstallationToken(1001L))
                .thenReturn(new GitHubInstallationToken("ghs_short_lived", Instant.now().plusSeconds(300)));

        GitHubApiClient ghApi = mock(GitHubApiClient.class);
        when(ghApi.createCheckRun(any(), eq("acme"), eq("payments"), any()))
                .thenReturn(new GitHubCheckRunContracts.CheckRunResponse(
                        777L, GitHubCheckRunSyncService.CHECK_NAME, headSha, "queued", null, null));

        GitHubCheckRunSyncService checkSync = new GitHubCheckRunSyncService(
                ghProps, ghAuth, ghApi, objectMapper);

        ExecutionJobRepository jobRepo = mock(ExecutionJobRepository.class);
        ExecutionJob[] storedJob = new ExecutionJob[1];
        when(jobRepo.save(any(ExecutionJob.class))).thenAnswer(inv -> {
            storedJob[0] = inv.getArgument(0);
            storedJob[0].assignEnvironment(env);
            return storedJob[0];
        });

        ExecutionJobService jobService = new ExecutionJobService(jobRepo, checkSync);

        GitHubWebhookEventRepository eventRepo = mock(GitHubWebhookEventRepository.class);
        GitHubInstallationRepository instRepo = mock(GitHubInstallationRepository.class);
        GitHubRepositoryRepository repoRepo = mock(GitHubRepositoryRepository.class);
        GitHubPullRequestRepository prRepo = mock(GitHubPullRequestRepository.class);
        when(instRepo.findByGithubInstallationId(1001L)).thenReturn(Optional.of(inst));
        when(repoRepo.findByGithubRepositoryId(2002L)).thenReturn(Optional.of(repo));

        GitHubWebhookService webhookService = new GitHubWebhookService(
                objectMapper, eventRepo, instRepo, repoRepo, prRepo, jobService);

        byte[] prPayload = """
                {
                  "action": "opened",
                  "number": 99,
                  "installation": { "id": 1001 },
                  "repository": { "id": 2002 },
                  "pull_request": {
                    "number": 99,
                    "head": { "sha": "%s", "ref": "feat/unit-tests", "repo": { "id": 2002, "fork": false } },
                    "base": { "sha": "%s", "ref": "main", "repo": { "id": 2002 } }
                  }
                }
                """.formatted(headSha, "e".repeat(40)).getBytes(StandardCharsets.UTF_8);

        var webhookOutcome = webhookService.processWebhook("deliv-e2e-1", "pull_request", prPayload);
        assertThat(webhookOutcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.PROCESSED);
        assertThat(storedJob[0].getGithubCheckRunId()).isEqualTo(777L);
        assertThat(storedJob[0].getCommitSha()).isEqualTo(headSha);

        // Now dispatch via PCP v1
        ConnectorRepository connectorRepo = mock(ConnectorRepository.class);
        when(connectorRepo.findById(connectorId)).thenReturn(Optional.of(connector));
        when(jobRepo.findEligibleForDispatch(eq(tenantId), eq(envId), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(storedJob[0]));
        when(jobRepo.findByIdForUpdate(storedJob[0].getId())).thenReturn(Optional.of(storedJob[0]));

        ExecutionJobResultRepository resultRepo = mock(ExecutionJobResultRepository.class);
        ExecutionJobResult[] storedResult = new ExecutionJobResult[1];
        when(resultRepo.save(any(ExecutionJobResult.class))).thenAnswer(inv -> {
            storedResult[0] = inv.getArgument(0);
            return storedResult[0];
        });

        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        ControlPlaneManifestSigner signer = new ControlPlaneManifestSigner(new ManifestSigningKeyProvider() {
            @Override public String currentKeyId() { return "k1"; }
            @Override public PrivateKey currentPrivateKey() { return kp.getPrivate(); }
        });
        PcpProperties pcpProps = new PcpProperties(
                "k1", null, Duration.ofMinutes(5), Duration.ofMinutes(15),
                Duration.ofMinutes(2), Duration.ofMinutes(5), 100, 65536, "sha256:" + "a".repeat(64));

        JobDispatchService dispatch = new JobDispatchService(
                jobRepo, mock(ExecutionJobEventRepository.class), resultRepo, connectorRepo,
                mock(ConnectorAuditEventRepository.class), signer, pcpProps, objectMapper, ghAuth, checkSync);

        ConnectorPrincipal principal = new ConnectorPrincipal(connectorId, tenantId, envId, "fp-1");
        var meta = new PcpServerContracts.RequestMetadata(
                "pcp/v1", UUID.randomUUID(), connectorId, tenantId, envId, Instant.now(), "corr-e2e");

        var pollRes = dispatch.pollAndLease(principal, new PcpServerContracts.PollJobsRequest(meta, 1));
        assertThat(pollRes.signedManifestPayloads()).hasSize(1);
        assertThat(pollRes.signedManifestPayloads().getFirst()).doesNotContain("ghs_short_lived");

        // Checkout token issued only to leased connector
        var tokenRes = dispatch.issueCheckoutToken(
                principal, storedJob[0].getId(),
                new PcpServerContracts.CheckoutTokenRequest(meta, storedJob[0].getId(), 1L));
        assertThat(tokenRes.commitSha()).isEqualTo(headSha);
        assertThat(tokenRes.toString()).doesNotContain("ghs_short_lived");

        // Ack -> Check Run in_progress
        dispatch.acknowledgeJob(principal, storedJob[0].getId(),
                new PcpServerContracts.AckJobRequest(meta, storedJob[0].getId(), true, null, 1L));
        verify(ghApi).updateCheckRun(any(), eq("acme"), eq("payments"), eq(777L), any());

        // Stale fencing token rejected
        assertThatThrownBy(() -> dispatch.submitResults(principal, storedJob[0].getId(),
                new PcpServerContracts.SubmitResultsRequest(
                        meta, storedJob[0].getId(), "COMPLETED", Map.of("totalTests", 5),
                        0, Instant.now(), Instant.now(), null, 999L, headSha)))
                .isInstanceOf(IllegalStateException.class);

        // Mismatched commit SHA rejected
        assertThatThrownBy(() -> dispatch.submitResults(principal, storedJob[0].getId(),
                new PcpServerContracts.SubmitResultsRequest(
                        meta, storedJob[0].getId(), "COMPLETED", Map.of("totalTests", 5),
                        0, Instant.now(), Instant.now(), null, 1L, "0".repeat(40))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("commitSha");

        // Submit results + complete -> Check Run completed
        when(resultRepo.findByJobIdAndAttemptNumber(storedJob[0].getId(), 1))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.ofNullable(storedResult[0]));

        dispatch.submitResults(principal, storedJob[0].getId(),
                new PcpServerContracts.SubmitResultsRequest(
                        meta, storedJob[0].getId(), "COMPLETED",
                        Map.of("totalTests", 5, "passedTests", 5, "failedTests", 0, "skippedTests", 0),
                        0, Instant.now(), Instant.now(), null, 1L, headSha));

        when(resultRepo.findByJobIdAndAttemptNumber(storedJob[0].getId(), 1))
                .thenReturn(Optional.of(storedResult[0]));

        dispatch.completeJob(principal, storedJob[0].getId(),
                new PcpServerContracts.CompleteJobRequest(meta, storedJob[0].getId(), "COMPLETED", Instant.now(), 1L));
        assertThat(storedJob[0].statusEnum()).isEqualTo(ExecutionJobStatus.COMPLETED);
    }
}
