package io.phantom.controlplane.integrations.pcp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorAuditEvent;
import io.phantom.controlplane.domain.connector.ConnectorAuditEventRepository;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobEvent;
import io.phantom.controlplane.domain.job.ExecutionJobEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJobRepository;
import io.phantom.controlplane.domain.job.ExecutionJobResult;
import io.phantom.controlplane.domain.job.ExecutionJobResultRepository;
import io.phantom.controlplane.domain.job.ExecutionJobStatus;
import io.phantom.controlplane.integrations.github.auth.GitHubAppAuthService;
import io.phantom.controlplane.integrations.github.auth.GitHubInstallationToken;
import io.phantom.controlplane.integrations.github.service.GitHubCheckRunSyncService;
import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.signing.ControlPlaneManifestSigner;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates atomic PostgreSQL job leasing, signed manifest issuance, fencing-token
 * validation, ordered event ingestion, and idempotent result/completion handling.
 */
@Service
public class JobDispatchService {

    private static final Set<String> PROHIBITED_METRIC_KEYS = Set.of(
            "sourceCode", "privateKey", "token", "secret", "password", "env");

    private final ExecutionJobRepository jobRepository;
    private final ExecutionJobEventRepository eventRepository;
    private final ExecutionJobResultRepository resultRepository;
    private final ConnectorRepository connectorRepository;
    private final ConnectorAuditEventRepository auditRepository;
    private final ControlPlaneManifestSigner manifestSigner;
    private final PcpProperties properties;
    private final ObjectMapper objectMapper;
    private final GitHubAppAuthService gitHubAuthService;
    private final GitHubCheckRunSyncService checkRunSyncService;
    private final Clock clock;

    @Autowired
    public JobDispatchService(
            ExecutionJobRepository jobRepository,
            ExecutionJobEventRepository eventRepository,
            ExecutionJobResultRepository resultRepository,
            ConnectorRepository connectorRepository,
            ConnectorAuditEventRepository auditRepository,
            ControlPlaneManifestSigner manifestSigner,
            PcpProperties properties,
            ObjectMapper objectMapper,
            GitHubAppAuthService gitHubAuthService,
            GitHubCheckRunSyncService checkRunSyncService
    ) {
        this(
                jobRepository, eventRepository, resultRepository, connectorRepository,
                auditRepository, manifestSigner, properties, objectMapper,
                gitHubAuthService, checkRunSyncService, Clock.systemUTC()
        );
    }

    public JobDispatchService(
            ExecutionJobRepository jobRepository,
            ExecutionJobEventRepository eventRepository,
            ExecutionJobResultRepository resultRepository,
            ConnectorRepository connectorRepository,
            ConnectorAuditEventRepository auditRepository,
            ControlPlaneManifestSigner manifestSigner,
            PcpProperties properties,
            ObjectMapper objectMapper
    ) {
        this(
                jobRepository, eventRepository, resultRepository, connectorRepository,
                auditRepository, manifestSigner, properties, objectMapper,
                null, null, Clock.systemUTC()
        );
    }

    JobDispatchService(
            ExecutionJobRepository jobRepository,
            ExecutionJobEventRepository eventRepository,
            ExecutionJobResultRepository resultRepository,
            ConnectorRepository connectorRepository,
            ConnectorAuditEventRepository auditRepository,
            ControlPlaneManifestSigner manifestSigner,
            PcpProperties properties,
            ObjectMapper objectMapper,
            GitHubAppAuthService gitHubAuthService,
            GitHubCheckRunSyncService checkRunSyncService,
            Clock clock
    ) {
        this.jobRepository = jobRepository;
        this.eventRepository = eventRepository;
        this.resultRepository = resultRepository;
        this.connectorRepository = connectorRepository;
        this.auditRepository = auditRepository;
        this.manifestSigner = manifestSigner;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.gitHubAuthService = gitHubAuthService;
        this.checkRunSyncService = checkRunSyncService;
        this.clock = clock;
    }

    @Transactional
    public PcpServerContracts.PollJobsResponse pollAndLease(
            ConnectorPrincipal principal,
            PcpServerContracts.PollJobsRequest request
    ) {
        Connector connector = connectorRepository.findById(principal.connectorId())
                .orElseThrow(() -> new IllegalArgumentException("Connector not found"));
        if (connector.getStatus() != ConnectorStatus.ACTIVE) {
            throw new IllegalStateException("Only ACTIVE connectors may poll for jobs");
        }

        Instant now = Instant.now(clock);
        int limit = Math.min(request.maxJobs(), 10);
        List<ExecutionJob> eligible = jobRepository.findEligibleForDispatch(
                principal.tenantId(), principal.environmentId(), now, PageRequest.of(0, limit));

        List<String> signedManifests = new ArrayList<>(eligible.size());
        Instant leaseExpiresAt = now.plus(properties.leaseDuration());
        Instant manifestExpiresAt = now.plus(properties.manifestTtl());

        for (ExecutionJob job : eligible) {
            job.leaseTo(principal.connectorId(), leaseExpiresAt);
            jobRepository.save(job);

            ControlPlaneManifestSigner.ManifestPayloadDto payload =
                    new ControlPlaneManifestSigner.ManifestPayloadDto(
                            PcpServerContracts.VERSION,
                            job.getId(),
                            principal.tenantId(),
                            principal.environmentId(),
                            now,
                            manifestExpiresAt,
                            UUID.randomUUID().toString(),
                            job.getRepository().getId().toString(),
                            job.getCommitSha(),
                            job.getExecutionProfile(),
                            properties.defaultRunnerImageDigest(),
                            new ControlPlaneManifestSigner.ResourceLimitsDto(1000, 1024, 300),
                            "ISOLATED",
                            job.isPrivilegedExecutionAllowed()
                                    ? List.of("READ_REPO_LOCAL")
                                    : List.of("UNPRIVILEGED_FORK")
                    );
            signedManifests.add(manifestSigner.signToJson(payload));

            auditRepository.save(new ConnectorAuditEvent(
                    UUID.randomUUID(),
                    principal.tenantId(),
                    principal.connectorId(),
                    "JOB_DISPATCHED",
                    "Job " + job.getId() + " leased attempt " + job.getAttemptNumber()
                            + " fencingToken " + job.getFencingToken(),
                    now
            ));
        }

        return new PcpServerContracts.PollJobsResponse(PcpServerContracts.VERSION, signedManifests);
    }

    @Transactional
    public PcpServerContracts.AckJobResponse acknowledgeJob(
            ConnectorPrincipal principal,
            UUID jobId,
            PcpServerContracts.AckJobRequest request
    ) {
        ExecutionJob job = loadAndVerifyLease(principal, jobId, request.fencingToken());

        ExecutionJobStatus target = request.accepted()
                ? ExecutionJobStatus.ACCEPTED
                : ExecutionJobStatus.REJECTED;

        // Idempotent acknowledgement if already in target state for this attempt
        if (job.statusEnum() == target) {
            return new PcpServerContracts.AckJobResponse(PcpServerContracts.VERSION, jobId, true);
        }

        job.transitionTo(target);
        jobRepository.save(job);
        if (request.accepted() && checkRunSyncService != null) {
            checkRunSyncService.onJobRunning(job);
        }
        return new PcpServerContracts.AckJobResponse(PcpServerContracts.VERSION, jobId, true);
    }

    @Transactional
    public PcpServerContracts.JobEventsResponse ingestEvents(
            ConnectorPrincipal principal,
            UUID jobId,
            PcpServerContracts.JobEventsRequest request
    ) {
        ExecutionJob job = loadAndVerifyLease(principal, jobId, request.fencingToken());
        long nextSeq = eventRepository.findMaxSequenceNumber(jobId);

        for (PcpServerContracts.JobEventDto dto : request.events()) {
            nextSeq += 1;
            ExecutionJobEvent event = new ExecutionJobEvent(
                    UUID.randomUUID(),
                    job,
                    job.getTenant(),
                    nextSeq,
                    job.getAttemptNumber(),
                    dto.eventType(),
                    dto.message(),
                    dto.timestamp()
            );
            eventRepository.save(event);
        }
        return new PcpServerContracts.JobEventsResponse(
                PcpServerContracts.VERSION, jobId, request.events().size());
    }

    @Transactional
    public PcpServerContracts.SubmitResultsResponse submitResults(
            ConnectorPrincipal principal,
            UUID jobId,
            PcpServerContracts.SubmitResultsRequest request
    ) {
        ExecutionJob job = loadAndVerifyLease(principal, jobId, request.fencingToken());
        if (request.commitSha() != null && !job.getCommitSha().equalsIgnoreCase(request.commitSha())) {
            throw new IllegalArgumentException("Result commitSha does not match leased job commitSha");
        }

        for (String key : request.summaryMetrics().keySet()) {
            if (PROHIBITED_METRIC_KEYS.contains(key)) {
                throw new IllegalArgumentException("Prohibited result metric key: " + key);
            }
        }

        String metricsJson;
        try {
            metricsJson = objectMapper.writeValueAsString(request.summaryMetrics());
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid summaryMetrics payload");
        }
        if (metricsJson.getBytes(StandardCharsets.UTF_8).length > properties.maxResultsPayloadBytes()) {
            throw new IllegalArgumentException("Result payload exceeds maximum allowed size");
        }

        var existing = resultRepository.findByJobIdAndAttemptNumber(jobId, job.getAttemptNumber());
        if (existing.isPresent()) {
            return new PcpServerContracts.SubmitResultsResponse(PcpServerContracts.VERSION, jobId, true);
        }

        ExecutionJobResult result = new ExecutionJobResult(
                UUID.randomUUID(),
                job,
                job.getTenant(),
                job.getAttemptNumber(),
                request.outcome(),
                request.exitCode(),
                request.startedAt(),
                request.finishedAt(),
                request.failureCategory(),
                metricsJson,
                Instant.now(clock)
        );
        resultRepository.save(result);

        if (job.statusEnum() == ExecutionJobStatus.ACCEPTED) {
            job.transitionTo(ExecutionJobStatus.RUNNING);
        }
        if (job.statusEnum() == ExecutionJobStatus.RUNNING) {
            job.transitionTo(ExecutionJobStatus.COLLECTING_RESULTS);
            jobRepository.save(job);
        }
        return new PcpServerContracts.SubmitResultsResponse(PcpServerContracts.VERSION, jobId, true);
    }

    @Transactional
    public PcpServerContracts.CompleteJobResponse completeJob(
            ConnectorPrincipal principal,
            UUID jobId,
            PcpServerContracts.CompleteJobRequest request
    ) {
        ExecutionJob job = loadAndVerifyLease(principal, jobId, request.fencingToken());
        ExecutionJobStatus finalStatus = ExecutionJobStatus.valueOf(request.finalStatus());
        if (!finalStatus.isTerminal()) {
            throw new IllegalArgumentException("finalStatus must be terminal: " + finalStatus);
        }

        if (job.statusEnum() == finalStatus) {
            return new PcpServerContracts.CompleteJobResponse(PcpServerContracts.VERSION, jobId, true);
        }

        job.transitionTo(finalStatus);
        jobRepository.save(job);
        if (checkRunSyncService != null) {
            ExecutionJobResult result = resultRepository
                    .findByJobIdAndAttemptNumber(jobId, job.getAttemptNumber())
                    .orElse(null);
            checkRunSyncService.onJobCompleted(job, result);
        }
        return new PcpServerContracts.CompleteJobResponse(PcpServerContracts.VERSION, jobId, true);
    }

    @Transactional(readOnly = true)
    public PcpServerContracts.CheckoutTokenResponse issueCheckoutToken(
            ConnectorPrincipal principal,
            UUID jobId,
            PcpServerContracts.CheckoutTokenRequest request
    ) {
        if (gitHubAuthService == null) {
            throw new IllegalStateException("GitHub App authentication is not configured");
        }
        ExecutionJob job = loadAndVerifyLease(principal, jobId, request.fencingToken());
        var repo = job.getRepository();
        var inst = repo.getInstallation();
        if (!"ACTIVE".equals(inst.getStatus()) || !"ACTIVE".equals(repo.getStatus())) {
            throw new SecurityException("GitHub installation or repository is not active");
        }
        GitHubInstallationToken token = gitHubAuthService.getInstallationToken(inst.getGithubInstallationId());
        String repoUrl = "https://github.com/" + repo.getOwnerLogin() + "/" + repo.getRepositoryName() + ".git";
        return new PcpServerContracts.CheckoutTokenResponse(
                PcpServerContracts.VERSION,
                job.getId(),
                repoUrl,
                job.getCommitSha(),
                token.token(),
                token.expiresAt()
        );
    }

    private ExecutionJob loadAndVerifyLease(
            ConnectorPrincipal principal,
            UUID jobId,
            Long fencingToken
    ) {
        ExecutionJob job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Job not found: " + jobId));

        if (!job.getTenant().getId().equals(principal.tenantId())) {
            throw new SecurityException("Cross-tenant job access denied");
        }
        if (!principal.connectorId().equals(job.getLeasedByConnectorId())) {
            throw new SecurityException("Job is not leased to this connector");
        }
        Instant now = Instant.now(clock);
        if (job.getLeaseExpiresAt() == null || !job.getLeaseExpiresAt().isAfter(now)) {
            throw new IllegalStateException("Job lease has expired");
        }
        if (fencingToken != null && fencingToken != job.getFencingToken()) {
            throw new IllegalStateException("Stale fencing token");
        }
        return job;
    }
}
