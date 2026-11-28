package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ObservationResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyEdgeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.UpdateNodeRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DigitalTwinServiceTest {

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ExecutionEnvironmentRepository environmentRepository;
    @Mock
    private TopologyRepository topologyRepository;
    @Mock
    private TopologyNodeRepository nodeRepository;
    @Mock
    private TopologyEdgeRepository edgeRepository;
    @Mock
    private TopologySnapshotRepository snapshotRepository;
    @Mock
    private TopologySnapshotNodeRepository snapshotNodeRepository;
    @Mock
    private TopologySnapshotEdgeRepository snapshotEdgeRepository;
    @Mock
    private TopologyObservationRepository observationRepository;

    private DigitalTwinService service;

    private Tenant tenantA;
    private Tenant tenantB;
    private Project projectA;
    private Project otherProjectA;
    private ExecutionEnvironment envA;
    private ExecutionEnvironment envOtherProject;
    private Topology topologyA;
    private AuthorizedTenantContext authA;
    private AuthorizedTenantContext authB;

    @BeforeEach
    void setUp() {
        service = new DigitalTwinService(
                tenantRepository,
                projectRepository,
                environmentRepository,
                topologyRepository,
                nodeRepository,
                edgeRepository,
                snapshotRepository,
                snapshotNodeRepository,
                snapshotEdgeRepository,
                observationRepository
        );

        tenantA = new Tenant(UUID.randomUUID(), "Acme Corp", "acme-corp", TenantStatus.ACTIVE);
        tenantB = new Tenant(UUID.randomUUID(), "Globex Corp", "globex-corp", TenantStatus.ACTIVE);
        projectA = new Project(UUID.randomUUID(), tenantA, "Payments", "payments", "Payments core");
        otherProjectA = new Project(UUID.randomUUID(), tenantA, "Billing", "billing", "Billing core");
        envA = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projectA, "prod-us-east",
                EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        envOtherProject = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, otherProjectA, "prod-billing",
                EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        topologyA = new Topology(
                UUID.randomUUID(), tenantA, projectA, envA,
                "payments-primary", "Primary payments topology", TopologyLifecycleStatus.ACTIVE);
        authA = new AuthorizedTenantContext(tenantA.getId(), envA.getId(), UUID.randomUUID());
        authB = new AuthorizedTenantContext(tenantB.getId(), UUID.randomUUID(), UUID.randomUUID());
    }

    @Test
    void createsTopologyWithinAuthorizedTenantProjectEnvironment() {
        when(tenantRepository.findById(tenantA.getId())).thenReturn(Optional.of(tenantA));
        when(projectRepository.findByIdAndTenantId(projectA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(projectA));
        when(environmentRepository.findByIdAndTenantId(envA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(envA));
        when(topologyRepository.existsByEnvironmentIdAndName(envA.getId(), "payments-primary"))
                .thenReturn(false);
        when(topologyRepository.save(any(Topology.class))).thenAnswer(inv -> inv.getArgument(0));

        TopologyResponse response = service.createTopology(
                authA,
                projectA.getId(),
                new CreateTopologyRequest(envA.getId(), "payments-primary", "Main graph", null)
        );

        assertThat(response.tenantId()).isEqualTo(tenantA.getId());
        assertThat(response.projectId()).isEqualTo(projectA.getId());
        assertThat(response.environmentId()).isEqualTo(envA.getId());
        assertThat(response.currentVersion()).isEqualTo(1L);
    }

    @Test
    void rejectsCrossEnvironmentAndCrossProjectTopologyAccess() {
        AuthorizedTenantContext authOtherEnv =
                new AuthorizedTenantContext(tenantA.getId(), envOtherProject.getId(), UUID.randomUUID());

        // Cross-environment creation rejected
        assertThatThrownBy(() -> service.createTopology(
                authA,
                projectA.getId(),
                new CreateTopologyRequest(envOtherProject.getId(), "cross-env", null, null)
        )).isInstanceOf(SecurityException.class)
                .hasMessageContaining("not authorized for environment");

        // Cross-project creation with matching environment rejected
        when(tenantRepository.findById(tenantA.getId())).thenReturn(Optional.of(tenantA));
        when(projectRepository.findByIdAndTenantId(projectA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(projectA));
        when(environmentRepository.findByIdAndTenantId(envOtherProject.getId(), tenantA.getId()))
                .thenReturn(Optional.of(envOtherProject));

        assertThatThrownBy(() -> service.createTopology(
                authOtherEnv,
                projectA.getId(),
                new CreateTopologyRequest(envOtherProject.getId(), "cross-proj", null, null)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not belong to project");
    }

    @Test
    void rejectsCrossTenantTopologyAndNodeAccess() {
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantB.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getTopology(authB, topologyA.getId()))
                .isInstanceOf(TopologyNotFoundException.class);

        UUID nodeId = UUID.randomUUID();
        assertThatThrownBy(() -> service.updateComponent(
                authB, topologyA.getId(), nodeId,
                new UpdateNodeRequest("hijacked", null, null, null, null, null, null, null, null)))
                .isInstanceOf(TopologyNotFoundException.class);
    }

    @Test
    void rejectsDuplicateExternalResourceIdAndSecretsInMetadata() {
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(nodeRepository.existsByTopologyIdAndExternalResourceId(topologyA.getId(), "arn:aws:rds:db-1"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.registerComponent(
                authA,
                topologyA.getId(),
                new RegisterNodeRequest(
                        "arn:aws:rds:db-1", "Orders DB", ComponentType.DATABASE,
                        InfrastructureProvider.AWS, "us-east-1", "us-east-1a",
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                        Map.of("engine", "postgres-16"), Map.of("tier", "data")
                )
        )).isInstanceOf(TopologyConflictException.class);

        when(nodeRepository.existsByTopologyIdAndExternalResourceId(topologyA.getId(), "arn:aws:rds:db-2"))
                .thenReturn(false);

        assertThatThrownBy(() -> service.registerComponent(
                authA,
                topologyA.getId(),
                new RegisterNodeRequest(
                        "arn:aws:rds:db-2", "Orders DB 2", ComponentType.DATABASE,
                        InfrastructureProvider.AWS, "us-east-1", null,
                        ComponentLifecycleState.ACTIVE, CriticalityLevel.HIGH,
                        Map.of("jdbc_url", "jdbc:postgresql://secret-host:5432/prod"), Map.of()
                )
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("secret-hygiene");
    }

    @Test
    void rejectsSelfReferentialAndForeignRelationships() {
        TopologyNode apiNode = new TopologyNode(
                UUID.randomUUID(), topologyA, "svc-api", "Checkout API",
                ComponentType.MICROSERVICE, InfrastructureProvider.KUBERNETES,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                Map.of(), Map.of());
        TopologyNode dbNode = new TopologyNode(
                UUID.randomUUID(), topologyA, "db-orders", "Orders DB",
                ComponentType.DATABASE, InfrastructureProvider.AWS,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                Map.of(), Map.of());

        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));

        assertThatThrownBy(() -> service.createRelationship(
                authA,
                topologyA.getId(),
                new CreateEdgeRequest(
                        apiNode.getId(), apiNode.getId(), RelationshipType.CALLS,
                        CriticalityLevel.HIGH, RelationshipProvenance.MANUAL, BigDecimal.ONE, Map.of())
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Self-referential");

        UUID foreignNodeId = UUID.randomUUID();
        when(nodeRepository.findByIdAndTopologyIdAndTenantId(apiNode.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(apiNode));
        when(nodeRepository.findByIdAndTopologyIdAndTenantId(foreignNodeId, topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createRelationship(
                authA,
                topologyA.getId(),
                new CreateEdgeRequest(
                        apiNode.getId(), foreignNodeId, RelationshipType.READS_FROM,
                        CriticalityLevel.HIGH, RelationshipProvenance.MANUAL, BigDecimal.ONE, Map.of())
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not exist in topology");

        when(nodeRepository.findByIdAndTopologyIdAndTenantId(dbNode.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(dbNode));
        when(edgeRepository.save(any(TopologyEdge.class))).thenAnswer(inv -> inv.getArgument(0));

        TopologyEdgeResponse edge = service.createRelationship(
                authA,
                topologyA.getId(),
                new CreateEdgeRequest(
                        apiNode.getId(), dbNode.getId(), RelationshipType.READS_FROM,
                        CriticalityLevel.CRITICAL, RelationshipProvenance.MANUAL, new BigDecimal("0.9500"), Map.of())
        );
        assertThat(edge.sourceNodeId()).isEqualTo(apiNode.getId());
    }

    @Test
    void recordsObservationAndValidatesConfidence() {
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(environmentRepository.findByIdAndTenantId(envA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(envA));
        when(observationRepository.save(any(TopologyObservation.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.recordObservation(
                authA,
                topologyA.getId(),
                new RecordObservationRequest(
                        envA.getId(), "k8s://prod/payments-api", ComponentType.MICROSERVICE,
                        ObservationSource.KUBERNETES, ComponentLifecycleState.DEGRADED,
                        new BigDecimal("1.5000"), Instant.now(), "sha256:abc", Map.of())
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("confidence");

        ObservationResponse obs = service.recordObservation(
                authA,
                topologyA.getId(),
                new RecordObservationRequest(
                        envA.getId(), "k8s://prod/payments-api", ComponentType.MICROSERVICE,
                        ObservationSource.KUBERNETES, ComponentLifecycleState.DEGRADED,
                        new BigDecimal("0.8750"), Instant.now(), "sha256:abc", Map.of("namespace", "payments"))
        );
        assertThat(obs.observationSource()).isEqualTo(ObservationSource.KUBERNETES);
    }

    @Test
    void locksTopologyForSnapshotAndEnforcesEntityImmutabilityGuards() {
        TopologyNode node1 = new TopologyNode(
                UUID.randomUUID(), topologyA, "svc-1", "Service 1",
                ComponentType.MICROSERVICE, InfrastructureProvider.KUBERNETES,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.HIGH,
                Map.of("runtime", "java21"), Map.of());
        TopologyNode node2 = new TopologyNode(
                UUID.randomUUID(), topologyA, "db-1", "DB 1",
                ComponentType.DATABASE, InfrastructureProvider.AWS,
                "us-east-1", null, ComponentLifecycleState.ACTIVE, CriticalityLevel.CRITICAL,
                Map.of(), Map.of());
        TopologyEdge edge = new TopologyEdge(
                UUID.randomUUID(), topologyA, node1, node2, RelationshipType.READS_FROM,
                CriticalityLevel.CRITICAL, RelationshipProvenance.MANUAL, BigDecimal.ONE, Map.of());

        TopologySnapshot previous = new TopologySnapshot(
                UUID.randomUUID(), topologyA, 1L, RelationshipProvenance.MANUAL, Map.of(), 1, 0);
        previous.finalizeSnapshot();

        when(topologyRepository.findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(nodeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of(node1));
        when(edgeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of());
        when(snapshotRepository.findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(previous));
        when(snapshotRepository.save(any(TopologySnapshot.class))).thenAnswer(inv -> inv.getArgument(0));
        when(snapshotNodeRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(snapshotEdgeRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(topologyRepository.save(any(Topology.class))).thenAnswer(inv -> inv.getArgument(0));

        SnapshotResponse snapshot = service.createSnapshot(
                authA, topologyA.getId(), new CreateSnapshotRequest(RelationshipProvenance.MANUAL, Map.of()));

        assertThat(snapshot.versionNumber()).isEqualTo(2L);
        assertThat(snapshot.snapshotStatus()).isEqualTo(SnapshotStatus.FINALIZED);
        verify(topologyRepository).findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId());

        // JPA lifecycle immutability guards on finalized snapshot and child records
        assertThatThrownBy(previous::preventMutationAfterFinalization)
                .isInstanceOf(IllegalStateException.class);

        TopologySnapshotNode childNode = new TopologySnapshotNode(UUID.randomUUID(), previous, node1);
        assertThatThrownBy(childNode::guardParentMutableOnInsert)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(childNode::guardImmutable)
                .isInstanceOf(IllegalStateException.class);

        TopologySnapshotEdge childEdge = new TopologySnapshotEdge(UUID.randomUUID(), previous, edge);
        assertThatThrownBy(childEdge::guardParentMutableOnInsert)
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(childEdge::guardImmutable)
                .isInstanceOf(IllegalStateException.class);
    }
}
