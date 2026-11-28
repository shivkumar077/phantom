package io.phantom.controlplane.domain.job;

import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.integrations.github.service.GitHubCheckRunSyncService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/**
 * Creates durable, idempotent execution jobs bound to an exact commit SHA.
 */
@Service
public class ExecutionJobService {

    private final ExecutionJobRepository jobRepository;
    private final GitHubCheckRunSyncService checkRunSyncService;

    public ExecutionJobService(ExecutionJobRepository jobRepository) {
        this(jobRepository, null);
    }

    @Autowired
    public ExecutionJobService(
            ExecutionJobRepository jobRepository,
            GitHubCheckRunSyncService checkRunSyncService
    ) {
        this.jobRepository = jobRepository;
        this.checkRunSyncService = checkRunSyncService;
    }

    @Transactional
    public ExecutionJob enqueueIfAbsent(
            GitHubRepository repository,
            Project project,
            Integer pullRequestNumber,
            String commitSha,
            String baseSha,
            String executionProfile,
            boolean forkPr,
            String correlationId
    ) {
        String idempotencyKey = buildIdempotencyKey(
                repository.getId(), pullRequestNumber, commitSha, executionProfile);

        Optional<ExecutionJob> existing = jobRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        ExecutionJob job = new ExecutionJob(
                UUID.randomUUID(),
                repository.getTenant(),
                project,
                repository,
                pullRequestNumber,
                commitSha,
                baseSha,
                executionProfile,
                forkPr,
                correlationId,
                idempotencyKey
        );
        ExecutionJob saved = jobRepository.save(job);
        if (checkRunSyncService != null) {
            checkRunSyncService.onJobQueued(saved);
            saved = jobRepository.save(saved);
        }
        return saved;
    }

    public static String buildIdempotencyKey(
            UUID repositoryId,
            Integer pullRequestNumber,
            String commitSha,
            String executionProfile
    ) {
        return repositoryId + ":" + (pullRequestNumber != null ? pullRequestNumber : "push")
                + ":" + commitSha + ":" + executionProfile;
    }
}
