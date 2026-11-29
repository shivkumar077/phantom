package io.phantom.controlplane.integrations.github.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.github.GitHubInstallation;
import io.phantom.controlplane.domain.github.GitHubInstallationRepository;
import io.phantom.controlplane.domain.github.GitHubPullRequest;
import io.phantom.controlplane.domain.github.GitHubPullRequestRepository;
import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.github.GitHubRepositoryRepository;
import io.phantom.controlplane.domain.github.GitHubWebhookEvent;
import io.phantom.controlplane.domain.github.GitHubWebhookEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Transactionally deduplicates and processes verified GitHub App webhook deliveries.
 */
@Service
public class GitHubWebhookService {

    private static final String ZERO_SHA = "0".repeat(40);
    private static final String DEFAULT_EXECUTION_PROFILE = "JAVA_UNIT_TEST";
    private static final Set<String> PR_TRIGGER_ACTIONS = Set.of("opened", "synchronize", "reopened");

    private final ObjectMapper objectMapper;
    private final GitHubWebhookEventRepository webhookEventRepository;
    private final GitHubInstallationRepository installationRepository;
    private final GitHubRepositoryRepository repositoryRepository;
    private final GitHubPullRequestRepository pullRequestRepository;
    private final ExecutionJobService executionJobService;
    private final Clock clock;

    @Autowired
    public GitHubWebhookService(
            ObjectMapper objectMapper,
            GitHubWebhookEventRepository webhookEventRepository,
            GitHubInstallationRepository installationRepository,
            GitHubRepositoryRepository repositoryRepository,
            GitHubPullRequestRepository pullRequestRepository,
            ExecutionJobService executionJobService
    ) {
        this(
                objectMapper,
                webhookEventRepository,
                installationRepository,
                repositoryRepository,
                pullRequestRepository,
                executionJobService,
                Clock.systemUTC()
        );
    }

    GitHubWebhookService(
            ObjectMapper objectMapper,
            GitHubWebhookEventRepository webhookEventRepository,
            GitHubInstallationRepository installationRepository,
            GitHubRepositoryRepository repositoryRepository,
            GitHubPullRequestRepository pullRequestRepository,
            ExecutionJobService executionJobService,
            Clock clock
    ) {
        this.objectMapper = objectMapper;
        this.webhookEventRepository = webhookEventRepository;
        this.installationRepository = installationRepository;
        this.repositoryRepository = repositoryRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.executionJobService = executionJobService;
        this.clock = clock;
    }

    public enum Disposition {
        PROCESSED,
        DUPLICATE,
        IGNORED,
        UNAUTHORIZED,
        MALFORMED
    }

    public record ProcessingOutcome(Disposition disposition, GitHubWebhookResponse response) {
    }

    @Transactional
    public ProcessingOutcome processWebhook(String deliveryId, String eventType, byte[] rawPayload) {
        if (webhookEventRepository.existsByDeliveryId(deliveryId)) {
            return new ProcessingOutcome(
                    Disposition.DUPLICATE,
                    new GitHubWebhookResponse(deliveryId, eventType, "DUPLICATE", null)
            );
        }

        final JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (IOException ex) {
            return new ProcessingOutcome(
                    Disposition.MALFORMED,
                    new GitHubWebhookResponse(deliveryId, eventType, "MALFORMED_JSON", null)
            );
        }

        Long installationId = root.has("installation") && root.get("installation").has("id")
                ? root.get("installation").get("id").asLong()
                : null;
        Long repositoryId = root.has("repository") && root.get("repository").has("id")
                ? root.get("repository").get("id").asLong()
                : null;

        Instant now = Instant.now(clock);
        GitHubWebhookEvent event = new GitHubWebhookEvent(
                UUID.randomUUID(), deliveryId, eventType, installationId, repositoryId, now);
        try {
            webhookEventRepository.saveAndFlush(event);
        } catch (DataIntegrityViolationException ex) {
            return new ProcessingOutcome(
                    Disposition.DUPLICATE,
                    new GitHubWebhookResponse(deliveryId, eventType, "DUPLICATE", null)
            );
        }

        return switch (eventType) {
            case "installation" -> handleInstallation(event, root, installationId, now);
            case "installation_repositories" -> handleInstallationRepositories(event, root, installationId, now);
            case "pull_request" -> handlePullRequest(event, root, installationId, repositoryId, now);
            case "push" -> handlePush(event, root, installationId, repositoryId, now);
            case "check_suite", "check_run" -> {
                event.markProcessed(now);
                yield new ProcessingOutcome(
                        Disposition.PROCESSED,
                        new GitHubWebhookResponse(deliveryId, eventType, "PROCESSED", null)
                );
            }
            default -> {
                event.markIgnored(now, "UNSUPPORTED_EVENT");
                yield new ProcessingOutcome(
                        Disposition.IGNORED,
                        new GitHubWebhookResponse(deliveryId, eventType, "IGNORED", null)
                );
            }
        };
    }

    private ProcessingOutcome handleInstallation(
            GitHubWebhookEvent event, JsonNode root, Long installationId, Instant now) {
        String action = root.path("action").asText("");
        if (installationId == null) {
            event.markFailed(now, "MISSING_INSTALLATION_ID");
            return new ProcessingOutcome(Disposition.MALFORMED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "MALFORMED", null));
        }
        Optional<GitHubInstallation> existing = installationRepository.findByGithubInstallationId(installationId);
        if (existing.isEmpty()) {
            event.markIgnored(now, "UNLINKED_INSTALLATION");
            return new ProcessingOutcome(Disposition.IGNORED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "UNLINKED_INSTALLATION", null));
        }
        GitHubInstallation installation = existing.get();
        if ("deleted".equals(action)) {
            installation.updateStatus("DELETED");
        } else if ("suspend".equals(action)) {
            installation.updateStatus("SUSPENDED");
        } else if ("unsuspend".equals(action) || "created".equals(action)) {
            installation.updateStatus("ACTIVE");
        }
        event.markProcessed(now);
        return new ProcessingOutcome(Disposition.PROCESSED,
                new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "PROCESSED", null));
    }

    private ProcessingOutcome handleInstallationRepositories(
            GitHubWebhookEvent event, JsonNode root, Long installationId, Instant now) {
        if (installationId == null) {
            event.markFailed(now, "MISSING_INSTALLATION_ID");
            return new ProcessingOutcome(Disposition.MALFORMED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "MALFORMED", null));
        }
        Optional<GitHubInstallation> instOpt = installationRepository.findByGithubInstallationId(installationId);
        if (instOpt.isEmpty() || !"ACTIVE".equals(instOpt.get().getStatus())) {
            event.markFailed(now, "UNAUTHORIZED_INSTALLATION");
            return new ProcessingOutcome(Disposition.UNAUTHORIZED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "UNAUTHORIZED", null));
        }
        GitHubInstallation installation = instOpt.get();
        for (JsonNode repoNode : root.path("repositories_removed")) {
            long ghRepoId = repoNode.path("id").asLong();
            repositoryRepository.findByGithubRepositoryId(ghRepoId)
                    .filter(r -> r.getInstallation().getId().equals(installation.getId()))
                    .ifPresent(r -> r.updateStatus("REMOVED"));
        }
        for (JsonNode repoNode : root.path("repositories_added")) {
            long ghRepoId = repoNode.path("id").asLong();
            repositoryRepository.findByGithubRepositoryId(ghRepoId).ifPresent(r -> {
                if (r.getInstallation().getId().equals(installation.getId())) {
                    r.updateStatus("ACTIVE");
                }
            });
        }
        event.markProcessed(now);
        return new ProcessingOutcome(Disposition.PROCESSED,
                new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "PROCESSED", null));
    }

    private ProcessingOutcome handlePullRequest(
            GitHubWebhookEvent event,
            JsonNode root,
            Long installationId,
            Long repositoryId,
            Instant now
    ) {
        if (installationId == null || repositoryId == null) {
            event.markFailed(now, "MISSING_CONTEXT");
            return new ProcessingOutcome(Disposition.MALFORMED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "MALFORMED", null));
        }

        Optional<GitHubRepository> repoOpt = authorizeRepository(installationId, repositoryId);
        if (repoOpt.isEmpty()) {
            event.markFailed(now, "UNAUTHORIZED_REPOSITORY_OR_INSTALLATION");
            return new ProcessingOutcome(Disposition.UNAUTHORIZED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "UNAUTHORIZED", null));
        }
        GitHubRepository repository = repoOpt.get();

        String action = root.path("action").asText("");
        JsonNode prNode = root.path("pull_request");
        int prNumber = root.path("number").asInt(prNode.path("number").asInt(0));
        String headSha = prNode.path("head").path("sha").asText("");
        String baseSha = prNode.path("base").path("sha").asText("");
        String sourceBranch = prNode.path("head").path("ref").asText("");
        String targetBranch = prNode.path("base").path("ref").asText("");
        String prState = "closed".equals(action) ? "CLOSED" : "OPEN";

        if (prNumber <= 0 || headSha.isBlank() || baseSha.isBlank()) {
            event.markFailed(now, "INVALID_PR_PAYLOAD");
            return new ProcessingOutcome(Disposition.MALFORMED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "MALFORMED", null));
        }

        GitHubPullRequest pr = pullRequestRepository
                .findByRepositoryIdAndGithubPrNumber(repository.getId(), prNumber)
                .map(existing -> {
                    existing.updateHeadAndState(headSha, baseSha, prState);
                    return existing;
                })
                .orElseGet(() -> new GitHubPullRequest(
                        UUID.randomUUID(),
                        repository.getTenant(),
                        repository,
                        prNumber,
                        headSha,
                        baseSha,
                        sourceBranch,
                        targetBranch,
                        prState
                ));
        pullRequestRepository.save(pr);

        UUID jobId = null;
        if (PR_TRIGGER_ACTIONS.contains(action)) {
            boolean isForkPr = isForkPullRequest(prNode);
            ExecutionJob job = executionJobService.enqueueIfAbsent(
                    repository,
                    null,
                    prNumber,
                    headSha,
                    baseSha,
                    DEFAULT_EXECUTION_PROFILE,
                    isForkPr,
                    event.getDeliveryId()
            );
            jobId = job.getId();
        }

        event.markProcessed(now);
        return new ProcessingOutcome(Disposition.PROCESSED,
                new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "PROCESSED", jobId));
    }

    private ProcessingOutcome handlePush(
            GitHubWebhookEvent event,
            JsonNode root,
            Long installationId,
            Long repositoryId,
            Instant now
    ) {
        if (installationId == null || repositoryId == null) {
            event.markFailed(now, "MISSING_CONTEXT");
            return new ProcessingOutcome(Disposition.MALFORMED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "MALFORMED", null));
        }
        Optional<GitHubRepository> repoOpt = authorizeRepository(installationId, repositoryId);
        if (repoOpt.isEmpty()) {
            event.markFailed(now, "UNAUTHORIZED_REPOSITORY_OR_INSTALLATION");
            return new ProcessingOutcome(Disposition.UNAUTHORIZED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "UNAUTHORIZED", null));
        }
        String commitSha = root.path("after").asText("");
        if (commitSha.isBlank() || ZERO_SHA.equals(commitSha)) {
            event.markIgnored(now, "BRANCH_DELETE_OR_EMPTY_PUSH");
            return new ProcessingOutcome(Disposition.IGNORED,
                    new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "IGNORED", null));
        }
        String baseSha = root.path("before").asText(null);
        ExecutionJob job = executionJobService.enqueueIfAbsent(
                repoOpt.get(),
                null,
                null,
                commitSha,
                baseSha,
                DEFAULT_EXECUTION_PROFILE,
                false,
                event.getDeliveryId()
        );
        event.markProcessed(now);
        return new ProcessingOutcome(Disposition.PROCESSED,
                new GitHubWebhookResponse(event.getDeliveryId(), event.getEventType(), "PROCESSED", job.getId()));
    }

    private Optional<GitHubRepository> authorizeRepository(long installationId, long repositoryId) {
        Optional<GitHubInstallation> instOpt = installationRepository.findByGithubInstallationId(installationId);
        if (instOpt.isEmpty() || !"ACTIVE".equals(instOpt.get().getStatus())) {
            return Optional.empty();
        }
        GitHubInstallation installation = instOpt.get();
        return repositoryRepository.findByGithubRepositoryId(repositoryId)
                .filter(repo -> "ACTIVE".equals(repo.getStatus()))
                .filter(repo -> repo.getInstallation().getId().equals(installation.getId()))
                .filter(repo -> repo.getTenant().getId().equals(installation.getTenant().getId()));
    }

    private boolean isForkPullRequest(JsonNode prNode) {
        JsonNode headRepo = prNode.path("head").path("repo");
        JsonNode baseRepo = prNode.path("base").path("repo");
        if (headRepo.path("fork").asBoolean(false)) {
            return true;
        }
        long headRepoId = headRepo.path("id").asLong(-1);
        long baseRepoId = baseRepo.path("id").asLong(-1);
        return headRepoId > 0 && baseRepoId > 0 && headRepoId != baseRepoId;
    }
}
