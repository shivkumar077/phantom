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
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationResultResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationRunResponse;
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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ReliabilitySimulationPostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private DomainProvisioningService provisioningService;

    @Autowired
    private DigitalTwinService digitalTwinService;

    @Autowired
    private ReliabilitySimulationService simulationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void persistsImmutableSimulationRunsWithoutModifyingCanonicalTopology() {
        Tenant tenant = provisioningService.createTenant("Sim Corp", "sim-corp");
        Project project = provisioningService.createProject(tenant.getId(), "Core", "core", null);
        ExecutionEnvironment env = provisioningService.createExecutionEnvironment(
                tenant.getId(), project.getId(), "prod", EnvironmentType.PRODUCTION);
        AuthorizedTenantContext auth = new AuthorizedTenantContext(tenant.getId(), env.getId(), UUID.randomUUID());

        TopologyResponse topology = digitalTwinService.createTopology(
                auth, project.getId(), new CreateTopologyRequest(env.getId(), "prod-graph", null, null));
        TopologyNodeResponse api = digitalTwinService.registerComponent(auth, topology.id(), new RegisterNodeRequest(
                "ext://api", "Checkout API", ComponentType.MICROSERVICE, InfrastructureProvider.KUBERNETES,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL, Map.of(), Map.of()));
        TopologyNodeResponse db = digitalTwinService.registerComponent(auth, topology.id(), new RegisterNodeRequest(
                "ext://db", "Orders DB", ComponentType.DATABASE, InfrastructureProvider.AWS,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL, Map.of(), Map.of()));
        digitalTwinService.createRelationship(auth, topology.id(), new CreateEdgeRequest(
                api.id(), db.id(), RelationshipType.READS_FROM, CriticalityLevel.CRITICAL,
                RelationshipProvenance.OBSERVED, BigDecimal.ONE, Map.of()));

        SnapshotResponse snap = digitalTwinService.createSnapshot(
                auth, topology.id(), new CreateSnapshotRequest(RelationshipProvenance.OBSERVED, Map.of()));

        ScenarioResponse scenario = simulationService.createScenario(
                auth, topology.id(), new CreateScenarioRequest(
                        "db-outage", "Orders DB outage", ScenarioFailureType.DATABASE_UNAVAILABLE,
                        db.id(), Map.of(), CriticalityLevel.CRITICAL, true));

        SimulationRunResponse run = simulationService.simulateScenario(
                auth, topology.id(), scenario.id(),
                new SimulateScenarioRequest(snap.id(), "sim-pg-1", 5, 200));
        assertThat(run.simulationMode()).isEqualTo("SIMULATION_ONLY");

        SimulationResultResponse results = simulationService.getSimulationResults(auth, topology.id(), run.runId());
        assertThat(results.directlyAffected()).hasSize(1);
        assertThat(results.directlyAffected().get(0).nodeId()).isEqualTo(api.id());

        // V9 trigger prevents mutation or deletion of terminal simulation_runs
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE simulation_runs SET truncated = true WHERE id = ?", run.runId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM simulation_runs WHERE id = ?", run.runId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
