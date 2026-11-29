package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.DomainProvisioningService;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AnalysisDirection;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class DependencyIntelligencePostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private DomainProvisioningService provisioningService;

    @Autowired
    private DigitalTwinService digitalTwinService;

    @Autowired
    private BlastRadiusAnalysisService analysisService;

    @Test
    void executesBlastRadiusAndExposureQueriesAgainstPersistedPostgresTopology() {
        Tenant tenant = provisioningService.createTenant("Intel Corp", "intel-corp");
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

        BlastRadiusResponse blast = analysisService.analyzeBlastRadius(
                auth, topology.id(), new BlastRadiusRequest(db.id(), AnalysisDirection.DOWNSTREAM, 5, 200, null, false));
        assertThat(blast.directlyAffected()).hasSize(1);
        assertThat(blast.directlyAffected().get(0).component().id()).isEqualTo(api.id());

        var exposure = analysisService.evaluateComponentExposure(auth, topology.id(), db.id());
        assertThat(exposure.severityLabel()).isIn(SeverityLabel.HIGH, SeverityLabel.CRITICAL);
    }
}
