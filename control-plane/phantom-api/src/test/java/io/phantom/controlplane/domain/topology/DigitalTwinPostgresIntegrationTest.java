package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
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
import java.util.Map;
import java.util.UUID;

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
    void flywayAppliesDigitalTwinTablesAndEnforcesTenantAndGraphInvariants() {
        Integer dtTables = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name IN "
                        + "('topologies','topology_nodes','topology_edges','topology_snapshots',"
                        + "'topology_snapshot_nodes','topology_snapshot_edges','topology_observations')",
                Integer.class
        );
        assertThat(dtTables).isEqualTo(7);

        Tenant tenant1 = provisioningService.createTenant("Twin Tenant 1", "twin-tenant-1");
        Tenant tenant2 = provisioningService.createTenant("Twin Tenant 2", "twin-tenant-2");
        Project project1 = provisioningService.createProject(tenant1.getId(), "Core", "core", null);
        ExecutionEnvironment env1 = provisioningService.createExecutionEnvironment(
                tenant1.getId(), project1.getId(), "prod", EnvironmentType.PRODUCTION);

        TopologyResponse topology = digitalTwinService.createTopology(
                tenant1.getId(),
                project1.getId(),
                new CreateTopologyRequest(env1.getId(), "prod-graph", "Production graph", null)
        );

        TopologyNodeResponse api = digitalTwinService.registerComponent(
                tenant1.getId(),
                topology.id(),
                new RegisterNodeRequest(
                        "k8s://prod/api", "Checkout API", ComponentType.MICROSERVICE,
                        InfrastructureProvider.KUBERNETES, "us-east-1", null,
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                        Map.of("runtime", "java21"), Map.of("team", "checkout"))
        );

        TopologyNodeResponse db = digitalTwinService.registerComponent(
                tenant1.getId(),
                topology.id(),
                new RegisterNodeRequest(
                        "aws://rds/orders", "Orders DB", ComponentType.DATABASE,
                        InfrastructureProvider.AWS, "us-east-1", "us-east-1a",
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                        Map.of("engine", "postgres16"), Map.of())
        );

        digitalTwinService.createRelationship(
                tenant1.getId(),
                topology.id(),
                new CreateEdgeRequest(
                        api.id(), db.id(), RelationshipType.READS_FROM,
                        CriticalityLevel.CRITICAL, RelationshipProvenance.MANUAL,
                        new BigDecimal("1.0000"), Map.of())
        );

        digitalTwinService.recordObservation(
                tenant1.getId(),
                topology.id(),
                new RecordObservationRequest(
                        env1.getId(), "k8s://prod/api", ComponentType.MICROSERVICE,
                        ObservationSource.OPEN_TELEMETRY, ComponentLifecycleState.ACTIVE,
                        new BigDecimal("0.9200"), Instant.now(), "otel-v1", Map.of("span", "ok"))
        );

        SnapshotResponse snap1 = digitalTwinService.createSnapshot(
                tenant1.getId(), topology.id(), new CreateSnapshotRequest(RelationshipProvenance.MANUAL, Map.of()));
        assertThat(snap1.versionNumber()).isEqualTo(1L);
        assertThat(snap1.componentCount()).isEqualTo(2);
        assertThat(snap1.relationshipCount()).isEqualTo(1);

        // Cross-tenant retrieval must fail closed
        assertThatThrownBy(() -> digitalTwinService.getTopology(tenant2.getId(), topology.id()))
                .isInstanceOf(TopologyNotFoundException.class);

        // Database-level self-loop constraint check
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO topology_edges (id, tenant_id, topology_id, source_node_id, target_node_id, "
                        + "relationship_type, criticality, provenance, metadata_json, version, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'CALLS', 'HIGH', 'MANUAL', '{}'::jsonb, 0, NOW(), NOW())",
                UUID.randomUUID(), tenant1.getId(), topology.id(), api.id(), api.id()
        )).isInstanceOf(DataIntegrityViolationException.class);
    }
}
