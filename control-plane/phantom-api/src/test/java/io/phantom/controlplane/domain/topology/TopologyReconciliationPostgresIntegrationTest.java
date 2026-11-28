package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconcileTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconciliationRunResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.integrations.pcp.security.ConnectorPrincipal;
import io.phantom.controlplane.integrations.pcp.service.DiscoveryIngestionService;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchRequest;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.IngestObservationsBatchResponse;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.ObservationItemDto;
import io.phantom.controlplane.integrations.pcp.web.PcpServerContracts.RequestMetadata;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class TopologyReconciliationPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private DomainProvisioningService provisioningService;

    @Autowired
    private ConnectorRepository connectorRepository;

    @Autowired
    private DiscoveryIngestionService ingestionService;

    @Autowired
    private DigitalTwinService digitalTwinService;

    @Autowired
    private TopologyReconciliationService reconciliationService;

    @Test
    void reconcilesIngestedObservationsIntoCanonicalTopologyAndSnapshots() {
        Tenant tenant = provisioningService.createTenant("Recon Corp", "recon-corp");
        Project project = provisioningService.createProject(tenant.getId(), "Core", "core", null);
        ExecutionEnvironment env = provisioningService.createExecutionEnvironment(
                tenant.getId(), project.getId(), "prod", EnvironmentType.PRODUCTION);
        Connector connector = connectorRepository.save(
                new Connector(UUID.randomUUID(), tenant, project, env, ConnectorStatus.ACTIVE));

        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenant.getId(), env.getId(), connector.getId());
        TopologyResponse topology = digitalTwinService.createTopology(
                auth, project.getId(), new CreateTopologyRequest(env.getId(), "k8s-prod", null, null));

        UUID discoveryId = UUID.randomUUID();
        ConnectorPrincipal principal = new ConnectorPrincipal(
                connector.getId(), tenant.getId(), env.getId(), "fp-recon");
        IngestObservationsBatchResponse ingested = ingestionService.ingestBatch(
                principal,
                new IngestObservationsBatchRequest(
                        new RequestMetadata("pcp/v1", UUID.randomUUID(), connector.getId(),
                                tenant.getId(), env.getId(), Instant.now(), "corr-recon"),
                        discoveryId,
                        discoveryId + ":batch:0",
                        "KUBERNETES",
                        "FULL",
                        List.of(
                                new ObservationItemDto(
                                        "k8s://c1/core/Node/n1", "KUBERNETES_NODE", "n1", "KUBERNETES",
                                        "us-east-1", "us-east-1a", "ACTIVE", Map.of(), Map.of(),
                                        Instant.now(), "n1:1", "DIRECTLY_OBSERVED", BigDecimal.ONE, discoveryId),
                                new ObservationItemDto(
                                        "k8s://c1/core/Pod/ns/p1", "CONTAINER", "p1", "KUBERNETES",
                                        null, null, "ACTIVE", Map.of(), Map.of(),
                                        Instant.now(), "p1:1", "DIRECTLY_OBSERVED", BigDecimal.ONE, discoveryId),
                                new ObservationItemDto(
                                        "k8s://c1/core/Pod/ns/p1->HOSTED_ON->k8s://c1/core/Node/n1",
                                        "UNKNOWN", "HOSTED_ON", "KUBERNETES", null, null, "ACTIVE",
                                        Map.of(), Map.of(
                                                "rel.type", "HOSTED_ON",
                                                "rel.source", "k8s://c1/core/Pod/ns/p1",
                                                "rel.target", "k8s://c1/core/Node/n1"),
                                        Instant.now(), "p1:1", "EXPLICIT_CONFIG_RELATIONSHIP",
                                        new BigDecimal("0.9800"), discoveryId)
                        )
                )
        );

        ReconciliationRunResponse run = reconciliationService.reconcileBatch(
                auth, topology.id(), new ReconcileTopologyRequest(ingested.batchId(), "recon-1", true));

        assertThat(run.status()).isEqualTo(ReconciliationRunStatus.COMPLETED);
        assertThat(run.nodesCreated()).isEqualTo(2);
        assertThat(run.edgesCreated()).isEqualTo(1);
        assertThat(run.snapshotId()).isNotNull();

        ReconciliationRunResponse replay = reconciliationService.reconcileBatch(
                auth, topology.id(), new ReconcileTopologyRequest(ingested.batchId(), "recon-1", true));
        assertThat(replay.idempotentReplay()).isTrue();
    }
}
