package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationResultResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationRunResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReliabilitySimulationServiceTest {

    @Mock
    private TopologyRepository topologyRepository;
    @Mock
    private TopologyNodeRepository nodeRepository;
    @Mock
    private TopologySnapshotRepository snapshotRepository;
    @Mock
    private TopologySnapshotNodeRepository snapshotNodeRepository;
    @Mock
    private TopologySnapshotEdgeRepository snapshotEdgeRepository;
    @Mock
    private ReliabilityScenarioRepository scenarioRepository;
    @Mock
    private SimulationRunRepository simulationRunRepository;
    @Mock
    private SimulationImpactRecordRepository impactRecordRepository;

    private ReliabilitySimulationService service;

    private Tenant tenantA;
    private Tenant tenantB;
    private ExecutionEnvironment envA;
    private ExecutionEnvironment envB;
    private Topology topologyA;
    private TopologySnapshot snapshot1;
    private AuthorizedTenantContext authA;

    private TopologyNode node1;
    private TopologyNode node2;
    private TopologyNode rsNode;
    private TopologyNode pod1;
    private TopologyNode pod2;
    private TopologyNode svc;
    private TopologyNode ingress;
    private TopologyNode db;
    private TopologyNode pvc;
    private TopologyNode staleApp;

    private List<TopologySnapshotNode> snapNodes;
    private List<TopologySnapshotEdge> snapEdges;

    @BeforeEach
    void setUp() {
        service = new ReliabilitySimulationService(
                topologyRepository, nodeRepository, snapshotRepository,
                snapshotNodeRepository, snapshotEdgeRepository, scenarioRepository,
                simulationRunRepository, impactRecordRepository, Clock.systemUTC());

        tenantA = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        tenantB = new Tenant(UUID.randomUUID(), "Globex", "globex", TenantStatus.ACTIVE);
        Project projA = new Project(UUID.randomUUID(), tenantA, "Core", "core", null);
        envA = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "prod", EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        envB = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        topologyA = new Topology(
                UUID.randomUUID(), tenantA, projA, envA, "prod-graph", null, TopologyLifecycleStatus.ACTIVE);
        authA = new AuthorizedTenantContext(tenantA.getId(), envA.getId(), UUID.randomUUID());

        node1 = node("node-1", ComponentType.KUBERNETES_NODE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        node2 = node("node-2", ComponentType.KUBERNETES_NODE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        rsNode = node("checkout-rs", ComponentType.MICROSERVICE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        pod1 = node("checkout-pod-1", ComponentType.CONTAINER, CriticalityLevel.MEDIUM, ComponentLifecycleState.ACTIVE);
        pod2 = node("checkout-pod-2", ComponentType.CONTAINER, CriticalityLevel.MEDIUM, ComponentLifecycleState.ACTIVE);
        svc = node("checkout-svc", ComponentType.NETWORK, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        ingress = node("checkout-ing", ComponentType.LOAD_BALANCER, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        db = node("orders-db", ComponentType.DATABASE, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        pvc = node("orders-pvc", ComponentType.STORAGE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        staleApp = node("legacy-app", ComponentType.APPLICATION, CriticalityLevel.LOW, ComponentLifecycleState.STALE);

        snapshot1 = new TopologySnapshot(
                UUID.randomUUID(), topologyA, 1L, RelationshipProvenance.OBSERVED, Map.of(), 10, 11);
        snapshot1.finalizeSnapshot();

        snapNodes = List.of(node1, node2, rsNode, pod1, pod2, svc, ingress, db, pvc, staleApp).stream()
                .map(n -> new TopologySnapshotNode(UUID.randomUUID(), snapshot1, n))
                .toList();

        snapEdges = List.of(
                snapEdge(rsNode, pod1, RelationshipType.OWNS),
                snapEdge(rsNode, pod2, RelationshipType.OWNS),
                snapEdge(pod1, node1, RelationshipType.HOSTED_ON),
                snapEdge(pod2, node2, RelationshipType.HOSTED_ON),
                snapEdge(svc, pod1, RelationshipType.ROUTES_TO),
                snapEdge(svc, pod2, RelationshipType.ROUTES_TO),
                snapEdge(ingress, svc, RelationshipType.ROUTES_TO),
                snapEdge(pod1, db, RelationshipType.READS_FROM),
                snapEdge(pod1, pvc, RelationshipType.STORES_IN),
                snapEdge(staleApp, svc, RelationshipType.CALLS)
        );
    }

    @Test
    void validatesScenarioParametersAndRejectsScriptsOrInvalidValues() {
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(nodeRepository.findByIdAndTopologyIdAndTenantId(db.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(db));

        assertThatThrownBy(() -> service.createScenario(
                authA, topologyA.getId(),
                new CreateScenarioRequest("bad-latency", null, ScenarioFailureType.INCREASED_LATENCY,
                        db.getId(), Map.of("addedLatencyMs", "-10"), CriticalityLevel.HIGH, true)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> service.createScenario(
                authA, topologyA.getId(),
                new CreateScenarioRequest("bad-script", null, ScenarioFailureType.DATABASE_UNAVAILABLE,
                        db.getId(), Map.of("shellCommand", "rm -rf /"), CriticalityLevel.HIGH, true)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> service.createScenario(
                authA, topologyA.getId(),
                new CreateScenarioRequest("bad-partition", null, ScenarioFailureType.NETWORK_PARTITION,
                        db.getId(), Map.of(), CriticalityLevel.HIGH, true)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void simulatesPodFailureWithMultipleReplicasVsDatabaseAndStorageAndNodeFailure() {
        stubSnapshotExecution();

        // 1. Pod failure with healthy sibling pod2 -> UNCERTAIN_IMPACT + redundancy assumption
        ReliabilityScenario podScenario = new ReliabilityScenario(
                UUID.randomUUID(), topologyA, "pod1-fail", null,
                ScenarioFailureType.POD_FAILURE, pod1, Map.of(), CriticalityLevel.MEDIUM, true, "test");
        when(scenarioRepository.findByIdAndTopologyIdAndTenantId(podScenario.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(podScenario));

        List<SimulationImpactRecord> captured = new ArrayList<>();
        when(impactRecordRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<SimulationImpactRecord> list = inv.getArgument(0);
            captured.addAll(list);
            return list;
        });

        SimulationRunResponse podRun = service.simulateScenario(
                authA, topologyA.getId(), podScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-pod-1", 5, 200));
        assertThat(podRun.simulationMode()).isEqualTo("SIMULATION_ONLY");
        assertThat(podRun.status()).isEqualTo(SimulationRunStatus.PARTIAL);
        assertThat(captured).anyMatch(r -> r.getDisplayName().equals("checkout-svc") && r.isUncertain());

        // 2. Database unavailable -> propagates to pod1 -> svc -> ingress/legacy-app (flags stale)
        ReliabilityScenario dbScenario = new ReliabilityScenario(
                UUID.randomUUID(), topologyA, "db-down", null,
                ScenarioFailureType.DATABASE_UNAVAILABLE, db, Map.of(), CriticalityLevel.CRITICAL, true, "test");
        when(scenarioRepository.findByIdAndTopologyIdAndTenantId(dbScenario.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(dbScenario));
        captured.clear();

        SimulationRunResponse dbRun = service.simulateScenario(
                authA, topologyA.getId(), dbScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-db-1", 5, 200));
        assertThat(dbRun.snapshotVersion()).isEqualTo(1L);
        assertThat(captured.stream().map(SimulationImpactRecord::getDisplayName))
                .contains("checkout-pod-1", "checkout-svc", "checkout-ing", "legacy-app");

        // 3. Node failure -> identifies hosted pod1 + replica on node2
        ReliabilityScenario nodeScenario = new ReliabilityScenario(
                UUID.randomUUID(), topologyA, "node1-down", null,
                ScenarioFailureType.NODE_FAILURE, node1, Map.of(), CriticalityLevel.HIGH, true, "test");
        when(scenarioRepository.findByIdAndTopologyIdAndTenantId(nodeScenario.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(nodeScenario));
        captured.clear();

        service.simulateScenario(
                authA, topologyA.getId(), nodeScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-node-1", 5, 200));
        assertThat(captured.stream().map(SimulationImpactRecord::getDisplayName))
                .contains("checkout-pod-1", "checkout-svc");

        // 4. Storage unavailable -> identifies pod1 via STORES_IN
        ReliabilityScenario storageScenario = new ReliabilityScenario(
                UUID.randomUUID(), topologyA, "pvc-down", null,
                ScenarioFailureType.STORAGE_UNAVAILABLE, pvc, Map.of("mountMode", "READ_WRITE"),
                CriticalityLevel.HIGH, true, "test");
        when(scenarioRepository.findByIdAndTopologyIdAndTenantId(
                storageScenario.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(storageScenario));
        captured.clear();

        service.simulateScenario(
                authA, topologyA.getId(), storageScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-pvc-1", 5, 200));
        assertThat(captured.stream().map(SimulationImpactRecord::getDisplayName))
                .contains("checkout-pod-1");

        // Proof canonical topology is never mutated by simulation
        verify(nodeRepository, never()).save(any());
        verify(snapshotRepository, never()).save(any());
    }

    @Test
    void supportsLatencyNetworkPartitionIdempotencyAndTenantIsolation() {
        stubSnapshotExecution();

        ReliabilityScenario latencyScenario = new ReliabilityScenario(
                UUID.randomUUID(), topologyA, "db-latency", null,
                ScenarioFailureType.INCREASED_LATENCY, db, Map.of("addedLatencyMs", "250"),
                CriticalityLevel.HIGH, true, "test");
        when(scenarioRepository.findByIdAndTopologyIdAndTenantId(
                latencyScenario.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(latencyScenario));

        SimulationRunResponse latRun = service.simulateScenario(
                authA, topologyA.getId(), latencyScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-lat-1", 1, 200));
        assertThat(latRun.truncated()).isTrue();
        assertThat(latRun.status()).isEqualTo(SimulationRunStatus.PARTIAL);

        // Idempotent replay
        SimulationRun completedRun = new SimulationRun(
                latRun.runId(), topologyA, latencyScenario, snapshot1.getId(), 1L,
                "sim-lat-1", "digest", 1, 200, Instant.now());
        completedRun.complete(SimulationRunStatus.PARTIAL, true, Map.of("exposureScore", 65.0), null, Instant.now());
        when(simulationRunRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "sim-lat-1"))
                .thenReturn(Optional.of(completedRun));

        SimulationRunResponse replay = service.simulateScenario(
                authA, topologyA.getId(), latencyScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-lat-1", 1, 200));
        assertThat(replay.idempotentReplay()).isTrue();

        // Cross-tenant rejected
        AuthorizedTenantContext authB = new AuthorizedTenantContext(tenantB.getId(), UUID.randomUUID(), UUID.randomUUID());
        when(simulationRunRepository.findByTenantIdAndIdempotencyKey(tenantB.getId(), "sim-x"))
                .thenReturn(Optional.empty());
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantB.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.simulateScenario(
                authB, topologyA.getId(), latencyScenario.getId(),
                new SimulateScenarioRequest(snapshot1.getId(), "sim-x", 5, 200)))
                .isInstanceOf(TopologyNotFoundException.class);
    }

    private void stubSnapshotExecution() {
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(snapshotRepository.findByIdAndTopologyIdAndTenantId(snapshot1.getId(), topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(snapshot1));
        when(snapshotNodeRepository.findAllBySnapshotId(snapshot1.getId())).thenReturn(snapNodes);
        when(snapshotEdgeRepository.findAllBySnapshotId(snapshot1.getId())).thenReturn(snapEdges);
        when(simulationRunRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private TopologyNode node(
            String name, ComponentType type, CriticalityLevel crit, ComponentLifecycleState state
    ) {
        return new TopologyNode(
                UUID.randomUUID(), topologyA, "ext://" + name, name, type,
                InfrastructureProvider.KUBERNETES, "us-east-1", null, state, crit, Map.of(), Map.of());
    }

    private TopologySnapshotEdge snapEdge(TopologyNode src, TopologyNode tgt, RelationshipType type) {
        TopologyEdge edge = new TopologyEdge(
                UUID.randomUUID(), topologyA, src, tgt, type,
                CriticalityLevel.HIGH, RelationshipProvenance.OBSERVED, new BigDecimal("0.9800"), Map.of());
        return new TopologySnapshotEdge(UUID.randomUUID(), snapshot1, edge);
    }
}
