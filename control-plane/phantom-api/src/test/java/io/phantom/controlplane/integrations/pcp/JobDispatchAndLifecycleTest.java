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
import io.phantom.controlplane.domain.github.GitHubRepository;
import io.phantom.controlplane.domain.job.ExecutionJob;
import io.phantom.controlplane.domain.job.ExecutionJobEventRepository;
import io.phantom.controlplane.domain.job.ExecutionJobRepository;
import io.phantom.controlplane.domain.job.ExecutionJobResult;
import io.phantom.controlplane.domain.job.ExecutionJobResultRepository;
import io.phantom.controlplane.domain.job.ExecutionJobStatus;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.integrations.pcp.config.PcpProperties;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.JobDispatchService;
import io.phantom.controlplane.integrations.pcp.signing.ControlPlaneManifestSigner;
import io.phantom.controlplane.integrations.pcp.signing.ManifestSigningKeyProvider;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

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
import static org.mockito.Mockito.when;

class JobDispatchAndLifecycleTest {

    private ExecutionJobRepository jobRepo;
    private ExecutionJobEventRepository eventRepo;
    private ExecutionJobResultRepository resultRepo;
    private ConnectorRepository connectorRepo;
    private JobDispatchService service;

    private UUID tenantId;
    private UUID envId;
    private UUID connectorId;
    private ConnectorPrincipal principal;
    private ExecutionJob job;

    @BeforeEach
    void setUp() throws Exception {
        jobRepo = mock(ExecutionJobRepository.class);
        eventRepo = mock(ExecutionJobEventRepository.class);
        resultRepo = mock(ExecutionJobResultRepository.class);
        connectorRepo = mock(ConnectorRepository.class);
        ConnectorAuditEventRepository auditRepo = mock(ConnectorAuditEventRepository.class);

        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        ManifestSigningKeyProvider keyProvider = new ManifestSigningKeyProvider() {
            @Override
            public String currentKeyId() {
                return "cp-test-key";
            }

            @Override
            public PrivateKey currentPrivateKey() {
                return kp.getPrivate();
            }
        };

        PcpProperties props = new PcpProperties(
                "cp-test-key", null, Duration.ofMinutes(5), Duration.ofMinutes(15),
                Duration.ofMinutes(2), Duration.ofMinutes(5), 100, 65536, "sha256:" + "a".repeat(64));

        service = new JobDispatchService(
                jobRepo, eventRepo, resultRepo, connectorRepo, auditRepo,
                new ControlPlaneManifestSigner(keyProvider), props, new ObjectMapper());

        tenantId = UUID.randomUUID();
        envId = UUID.randomUUID();
        connectorId = UUID.randomUUID();
        Tenant tenant = new Tenant(tenantId, "Acme", "acme", TenantStatus.ACTIVE);
        Project project = new Project(UUID.randomUUID(), tenant, "Core", "core", null);
        ExecutionEnvironment env = new ExecutionEnvironment(
                envId, tenant, project, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        GitHubInstallation inst = new GitHubInstallation(
                UUID.randomUUID(), tenant, 100L, "acme", "Organization", "ACTIVE");
        GitHubRepository repo = new GitHubRepository(
                UUID.randomUUID(), tenant, inst, 200L, "acme", "core", "main", "private", "ACTIVE");

        Connector connector = new Connector(connectorId, tenant, project, env, ConnectorStatus.ACTIVE);
        when(connectorRepo.findById(connectorId)).thenReturn(Optional.of(connector));

        principal = new ConnectorPrincipal(connectorId, tenantId, envId, "fp-1");
        job = new ExecutionJob(
                UUID.randomUUID(), tenant, project, repo, 12,
                "a".repeat(40), "b".repeat(40), "JAVA_UNIT_TEST", false, "corr-1", "idem-1");
        job.assignEnvironment(env);
    }

    @Test
    void pollsLeasesAcknowledgesIdempotentlyAndEnforcesFencing() {
        when(jobRepo.findEligibleForDispatch(eq(tenantId), eq(envId), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(job));

        var meta = new PcpServerContracts.RequestMetadata(
                "pcp/v1", UUID.randomUUID(), connectorId, tenantId, envId, Instant.now(), "corr-1");
        var pollRes = service.pollAndLease(principal, new PcpServerContracts.PollJobsRequest(meta, 5));

        assertThat(pollRes.signedManifestPayloads()).hasSize(1);
        assertThat(job.getAttemptNumber()).isEqualTo(1);
        assertThat(job.getFencingToken()).isEqualTo(1L);
        assertThat(job.statusEnum()).isEqualTo(ExecutionJobStatus.DISPATCHED);

        when(jobRepo.findByIdForUpdate(job.getId())).thenReturn(Optional.of(job));

        // Stale fencing token rejected
        assertThatThrownBy(() -> service.acknowledgeJob(
                principal, job.getId(), new PcpServerContracts.AckJobRequest(meta, job.getId(), true, null, 999L)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("fencing token");

        // Idempotent ack
        var ack1 = service.acknowledgeJob(
                principal, job.getId(), new PcpServerContracts.AckJobRequest(meta, job.getId(), true, null, 1L));
        var ack2 = service.acknowledgeJob(
                principal, job.getId(), new PcpServerContracts.AckJobRequest(meta, job.getId(), true, null, 1L));
        assertThat(ack1.acknowledged()).isTrue();
        assertThat(ack2.acknowledged()).isTrue();

        // Duplicate result submission & cross-tenant rejection
        when(resultRepo.findByJobIdAndAttemptNumber(job.getId(), 1))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(mock(ExecutionJobResult.class)));

        var resReq = new PcpServerContracts.SubmitResultsRequest(
                meta, job.getId(), "PASSED", Map.of("testsPassed", 10), 0, Instant.now(), Instant.now(), null, 1L, job.getCommitSha());
        assertThat(service.submitResults(principal, job.getId(), resReq).accepted()).isTrue();
        assertThat(service.submitResults(principal, job.getId(), resReq).accepted()).isTrue();

        ConnectorPrincipal otherTenant = new ConnectorPrincipal(connectorId, UUID.randomUUID(), envId, "fp-2");
        assertThatThrownBy(() -> service.submitResults(otherTenant, job.getId(), resReq))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Cross-tenant");

        // Invalid lifecycle transition rejected
        assertThatThrownBy(() -> job.transitionTo(ExecutionJobStatus.QUEUED))
                .isInstanceOf(IllegalStateException.class);
    }
}
