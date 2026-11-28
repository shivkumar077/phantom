package io.phantom.controlplane.integrations.github.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.github.GitHubInstallation;
import io.phantom.controlplane.domain.github.GitHubInstallationRepository;
import io.phantom.controlplane.domain.github.GitHubPullRequest;
import io.phantom.controlplane.domain.github.GitHubPullRequestRepository;
import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.github.GitHubRepositoryRepository;
import io.phantom.controlplane.domain.github.GitHubWebhookEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobRepository;
import io.phantom.controlplane.domain.job.ExecutionJobService;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GitHubWebhookServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GitHubWebhookEventRepository eventRepository = mock(GitHubWebhookEventRepository.class);
    private final GitHubInstallationRepository installationRepository = mock(GitHubInstallationRepository.class);
    private final GitHubRepositoryRepository repositoryRepository = mock(GitHubRepositoryRepository.class);
    private final GitHubPullRequestRepository prRepository = mock(GitHubPullRequestRepository.class);
    private final ExecutionJobRepository jobRepository = mock(ExecutionJobRepository.class);
    private final ExecutionJobService jobService = new ExecutionJobService(jobRepository);
    private final GitHubWebhookService service = new GitHubWebhookService(
            objectMapper,
            eventRepository,
            installationRepository,
            repositoryRepository,
            prRepository,
            jobService
    );

    private Tenant tenant;
    private GitHubInstallation installation;
    private GitHubRepository repository;

    @BeforeEach
    void setUp() {
        tenant = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        installation = new GitHubInstallation(
                UUID.randomUUID(), tenant, 1001L, "acme", "Organization", "ACTIVE");
        repository = new GitHubRepository(
                UUID.randomUUID(), tenant, installation, 2002L,
                "acme", "payments", "main", "private", "ACTIVE");

        when(jobRepository.save(any(ExecutionJob.class))).thenAnswer(inv -> inv.getArgument(0));
        when(prRepository.save(any(GitHubPullRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void processesPullRequestOpenedAndSynchronizedWithExactHeadSha() {
        when(eventRepository.existsByDeliveryId("deliv-open")).thenReturn(false);
        when(installationRepository.findByGithubInstallationId(1001L)).thenReturn(Optional.of(installation));
        when(repositoryRepository.findByGithubRepositoryId(2002L)).thenReturn(Optional.of(repository));

        String headSha1 = "a".repeat(40);
        String baseSha = "b".repeat(40);
        byte[] openPayload = prPayload("opened", 42, headSha1, baseSha, false);

        var openOutcome = service.processWebhook("deliv-open", "pull_request", openPayload);
        assertThat(openOutcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.PROCESSED);
        assertThat(openOutcome.response().jobId()).isNotNull();

        verify(prRepository).save(any(GitHubPullRequest.class));

        // Synchronize with new head SHA
        String headSha2 = "c".repeat(40);
        when(eventRepository.existsByDeliveryId("deliv-sync")).thenReturn(false);
        byte[] syncPayload = prPayload("synchronize", 42, headSha2, baseSha, false);
        var syncOutcome = service.processWebhook("deliv-sync", "pull_request", syncPayload);
        assertThat(syncOutcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.PROCESSED);
        assertThat(syncOutcome.response().jobId()).isNotNull();
    }

    @Test
    void acknowledgesDuplicateDeliveryWithoutCreatingDuplicateJob() {
        when(eventRepository.existsByDeliveryId("deliv-dup")).thenReturn(true);

        var outcome = service.processWebhook("deliv-dup", "pull_request", "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(outcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.DUPLICATE);
        verify(jobRepository, never()).save(any());
    }

    @Test
    void rejectsUnauthorizedInstallationAndMismatchedRepositoryOwnership() {
        when(eventRepository.existsByDeliveryId("deliv-unauth")).thenReturn(false);
        when(installationRepository.findByGithubInstallationId(9999L)).thenReturn(Optional.empty());

        byte[] payload = prPayloadWithIds(9999L, 2002L, "opened", 10, "a".repeat(40), "b".repeat(40), false);
        var outcome = service.processWebhook("deliv-unauth", "pull_request", payload);
        assertThat(outcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.UNAUTHORIZED);
        verify(jobRepository, never()).save(any());

        // Mismatched installation ownership
        Tenant otherTenant = new Tenant(UUID.randomUUID(), "Other", "other", TenantStatus.ACTIVE);
        GitHubInstallation otherInst = new GitHubInstallation(
                UUID.randomUUID(), otherTenant, 3003L, "other", "Organization", "ACTIVE");
        when(eventRepository.existsByDeliveryId("deliv-mismatch")).thenReturn(false);
        when(installationRepository.findByGithubInstallationId(3003L)).thenReturn(Optional.of(otherInst));
        when(repositoryRepository.findByGithubRepositoryId(2002L)).thenReturn(Optional.of(repository));

        byte[] mismatchPayload = prPayloadWithIds(3003L, 2002L, "opened", 11, "a".repeat(40), "b".repeat(40), false);
        var mismatchOutcome = service.processWebhook("deliv-mismatch", "pull_request", mismatchPayload);
        assertThat(mismatchOutcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.UNAUTHORIZED);
    }

    @Test
    void marksForkPullRequestAsUnprivileged() {
        when(eventRepository.existsByDeliveryId("deliv-fork")).thenReturn(false);
        when(installationRepository.findByGithubInstallationId(1001L)).thenReturn(Optional.of(installation));
        when(repositoryRepository.findByGithubRepositoryId(2002L)).thenReturn(Optional.of(repository));

        ExecutionJob[] captured = new ExecutionJob[1];
        when(jobRepository.save(any(ExecutionJob.class))).thenAnswer(inv -> {
            captured[0] = inv.getArgument(0);
            return captured[0];
        });

        byte[] forkPayload = prPayload("opened", 77, "d".repeat(40), "e".repeat(40), true);
        var outcome = service.processWebhook("deliv-fork", "pull_request", forkPayload);

        assertThat(outcome.disposition()).isEqualTo(GitHubWebhookService.Disposition.PROCESSED);
        assertThat(captured[0].isForkPr()).isTrue();
        assertThat(captured[0].isPrivilegedExecutionAllowed()).isFalse();
    }

    private byte[] prPayload(String action, int prNumber, String headSha, String baseSha, boolean fork) {
        return prPayloadWithIds(1001L, 2002L, action, prNumber, headSha, baseSha, fork);
    }

    private byte[] prPayloadWithIds(
            long instId, long repoId, String action, int prNumber, String headSha, String baseSha, boolean fork) {
        String json = """
                {
                  "action": "%s",
                  "number": %d,
                  "installation": { "id": %d },
                  "repository": { "id": %d },
                  "pull_request": {
                    "number": %d,
                    "head": { "sha": "%s", "ref": "feature/test", "repo": { "id": %d, "fork": %s } },
                    "base": { "sha": "%s", "ref": "main", "repo": { "id": 2002 } }
                  }
                }
                """.formatted(
                action, prNumber, instId, repoId, prNumber,
                headSha, fork ? 9999 : 2002, fork, baseSha);
        return json.getBytes(StandardCharsets.UTF_8);
    }
}
