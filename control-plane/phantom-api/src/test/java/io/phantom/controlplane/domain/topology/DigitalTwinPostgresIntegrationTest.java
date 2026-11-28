package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class DigitalTwinPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private DomainProvisioningService provisioningService;

    @Autowired
    private DigitalTwinService digitalTwinService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void enforcesDatabaseSnapshotImmutabilityAndConcurrentVersioning() throws Exception {
        Tenant tenant1 = provisioningService.createTenant("Twin Sec 1", "twin-sec-1");
        Tenant tenant2 = provisioningService.createTenant("Twin Sec 2", "twin-sec-2");
        Project project1 = provisioningService.createProject(tenant1.getId(), "Core", "core", null);
        ExecutionEnvironment env1 = provisioningService.createExecutionEnvironment(
                tenant1.getId(), project1.getId(), "prod", EnvironmentType.PRODUCTION);

        AuthorizedTenantContext auth1 = new AuthorizedTenantContext(tenant1.getId(), env1.getId(), UUID.randomUUID());
        AuthorizedTenantContext auth2 = new AuthorizedTenantContext(tenant2.getId(), UUID.randomUUID(), UUID.randomUUID());

        TopologyResponse topology = digitalTwinService.createTopology(
                auth1,
                project1.getId(),
                new CreateTopologyRequest(env1.getId(), "prod-graph", "Production graph", null)
        );

        TopologyNodeResponse api = digitalTwinService.registerComponent(
                auth1,
                topology.id(),
                new RegisterNodeRequest(
                        "k8s://prod/api", "Checkout API", ComponentType.MICROSERVICE,
                        InfrastructureProvider.KUBERNETES, "us-east-1", null,
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                        Map.of("runtime", "java21"), Map.of("team", "checkout"))
        );

        TopologyNodeResponse db = digitalTwinService.registerComponent(
                auth1,
                topology.id(),
                new RegisterNodeRequest(
                        "aws://rds/orders", "Orders DB", ComponentType.DATABASE,
                        InfrastructureProvider.AWS, "us-east-1", "us-east-1a",
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                        Map.of("engine", "postgres16"), Map.of())
        );

        digitalTwinService.createRelationship(
                auth1,
                topology.id(),
                new CreateEdgeRequest(
                        api.id(), db.id(), RelationshipType.READS_FROM,
                        CriticalityLevel.CRITICAL, RelationshipProvenance.MANUAL,
                        new BigDecimal("1.0000"), Map.of())
        );

        digitalTwinService.recordObservation(
                auth1,
                topology.id(),
                new RecordObservationRequest(
                        env1.getId(), "k8s://prod/api", ComponentType.MICROSERVICE,
                        ObservationSource.OPEN_TELEMETRY, ComponentLifecycleState.ACTIVE,
                        new BigDecimal("0.9200"), Instant.now(), "otel-v1", Map.of("span", "ok"))
        );

        SnapshotResponse snap1 = digitalTwinService.createSnapshot(
                auth1, topology.id(), new CreateSnapshotRequest(RelationshipProvenance.MANUAL, Map.of()));
        assertThat(snap1.versionNumber()).isEqualTo(1L);

        // Native SQL attempts to mutate or delete finalized snapshot or its children must fail via V6 triggers
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE topology_snapshots SET component_count = 99 WHERE id = ?", snap1.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM topology_snapshots WHERE id = ?", snap1.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE topology_snapshot_nodes SET display_name = 'tampered' WHERE snapshot_id = ?", snap1.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM topology_snapshot_edges WHERE snapshot_id = ?", snap1.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Concurrent snapshot creation must produce unique monotonic versions (2, 3, 4, 5)
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<SnapshotResponse>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return digitalTwinService.createSnapshot(
                        auth1, topology.id(), new CreateSnapshotRequest(RelationshipProvenance.MANUAL, Map.of()));
            }));
        }
        ready.await();
        start.countDown();
        List<Long> versions = new ArrayList<>();
        for (Future<SnapshotResponse> future : futures) {
            versions.add(future.get().versionNumber());
        }
        pool.shutdown();
        assertThat(Set.copyOf(versions)).containsExactlyInAnyOrder(2L, 3L, 4L, 5L);

        // Cross-tenant retrieval must fail closed
        assertThatThrownBy(() -> digitalTwinService.getTopology(auth2, topology.id()))
                .isInstanceOf(TopologyNotFoundException.class);
    }
}
