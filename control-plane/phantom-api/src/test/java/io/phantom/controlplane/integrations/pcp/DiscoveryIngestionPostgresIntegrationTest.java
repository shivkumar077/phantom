package io.phantom.controlplane.integrations.pcp;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorRepository;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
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
import org.springframework.jdbc.core.JdbcTemplate;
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
class DiscoveryIngestionPostgresIntegrationTest {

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
    private JdbcTemplate jdbcTemplate;

    @Test
    void persistsIdempotentDiscoveryBatchesAndDeduplicatesObservations() {
        Tenant tenant = provisioningService.createTenant("Ingest Corp", "ingest-corp");
        Project project = provisioningService.createProject(tenant.getId(), "Core", "core", null);
        ExecutionEnvironment env = provisioningService.createExecutionEnvironment(
                tenant.getId(), project.getId(), "prod", EnvironmentType.PRODUCTION);
        Connector connector = connectorRepository.save(
                new Connector(UUID.randomUUID(), tenant, project, env, ConnectorStatus.ACTIVE));

        ConnectorPrincipal principal = new ConnectorPrincipal(
                connector.getId(), tenant.getId(), env.getId(), "fp-ingest");
        UUID discoveryId = UUID.randomUUID();
        String idempotencyKey = discoveryId + ":batch:0";

        IngestObservationsBatchRequest req = new IngestObservationsBatchRequest(
                new RequestMetadata("pcp/v1", UUID.randomUUID(), connector.getId(), tenant.getId(), env.getId(),
                        Instant.now(), "corr-ingest-1"),
                discoveryId,
                idempotencyKey,
                "KUBERNETES",
                "FULL",
                List.of(new ObservationItemDto(
                        "k8s://prod/orders", "MICROSERVICE", "Orders", "KUBERNETES",
                        "us-east-1", null, "ACTIVE", Map.of("app", "orders"), Map.of("replicas", "3"),
                        Instant.now(), "rv:10", "DIRECTLY_OBSERVED", new BigDecimal("0.9800"), discoveryId))
        );

        IngestObservationsBatchResponse first = ingestionService.ingestBatch(principal, req);
        assertThat(first.idempotentReplay()).isFalse();
        assertThat(first.acceptedCount()).isEqualTo(1);

        IngestObservationsBatchResponse replay = ingestionService.ingestBatch(principal, req);
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.batchId()).isEqualTo(first.batchId());

        Integer obsCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM topology_observations WHERE tenant_id = ?",
                Integer.class, tenant.getId());
        assertThat(obsCount).isEqualTo(1);
    }
}
