package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AnalysisDirection;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.DependencyQueryRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ImpactClassification;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TruncationReason;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BlastRadiusAnalysisServiceTest {

    @Mock
    private TopologyRepository topologyRepository;
    @Mock
    private TopologyNodeRepository nodeRepository;
    @Mock
    private TopologyEdgeRepository edgeRepository;
    @Mock
    private TopologySnapshotRepository snapshotRepository;
    @Mock
    private ReconciliationRunRepository reconciliationRunRepository;

    private BlastRadiusAnalysisService service;

    private Tenant tenantA;
    private Tenant tenantB;
    private ExecutionEnvironment envA;
    private ExecutionEnvironment envB;
    private Topology topologyA;
    private AuthorizedTenantContext authA;

    private TopologyNode ingress;
    private TopologyNode gateway;
    private TopologyNode checkoutApi;
    private TopologyNode billingApi;
    private TopologyNode ordersDb;
    private TopologyNode cache;
    private TopologyNode k8sNode;
    private TopologyNode deployment;
    private TopologyNode staleService;
    private TopologyNode missingService;

    private List<TopologyNode> allNodes;
    private List<TopologyEdge> allEdges;

    @BeforeEach
    void setUp() {
        service = new BlastRadiusAnalysisService(
                topologyRepository, nodeRepository, edgeRepository,
                snapshotRepository, reconciliationRunRepository, Clock.systemUTC());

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

        ingress = node("ingress", ComponentType.LOAD_BALANCER, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        gateway = node("gateway", ComponentType.API_GATEWAY, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        checkoutApi = node("checkout-api", ComponentType.MICROSERVICE, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        billingApi = node("billing-api", ComponentType.MICROSERVICE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        ordersDb = node("orders-db", ComponentType.DATABASE, CriticalityLevel.CRITICAL, ComponentLifecycleState.ACTIVE);
        cache = node("redis-cache", ComponentType.CACHE, CriticalityLevel.MEDIUM, ComponentLifecycleState.ACTIVE);
        k8sNode = node("worker-node-1", ComponentType.KUBERNETES_NODE, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        deployment = node("checkout-deploy", ComponentType.APPLICATION, CriticalityLevel.HIGH, ComponentLifecycleState.ACTIVE);
        staleService = node("legacy-svc", ComponentType.MICROSERVICE, CriticalityLevel.LOW, ComponentLifecycleState.STALE);
        missingService = node("ghost-svc", ComponentType.MICROSERVICE, CriticalityLevel.LOW, ComponentLifecycleState.MISSING);

        allNodes = List.of(ingress, gateway, checkoutApi, billingApi, ordersDb, cache,
                k8sNode, deployment, staleService, missingService);

        // Realistic multi-tier graph + cycle (checkoutApi <-> billingApi) + ownership + hosting + stale/missing
        allEdges = List.of(
                edge(ingress, gateway, RelationshipType.ROUTES_TO),
                edge(gateway, checkoutApi, RelationshipType.CALLS),
                edge(gateway, billingApi, RelationshipType.CALLS),
                edge(checkoutApi, ordersDb, RelationshipType.READS_FROM),
                edge(billingApi, ordersDb, RelationshipType.WRITES_TO),
                edge(checkoutApi, cache, RelationshipType.READS_FROM),
                edge(checkoutApi, billingApi, RelationshipType.CALLS),
                edge(billingApi, checkoutApi, RelationshipType.CALLS), // cycle!
                edge(checkoutApi, k8sNode, RelationshipType.HOSTED_ON),
                edge(deployment, checkoutApi, RelationshipType.OWNS), // ownership (excluded by default)
                edge(staleService, ordersDb, RelationshipType.READS_FROM),
                edge(missingService, cache, RelationshipType.READS_FROM)
        );
    }

    @Test
    void computesDirectIndirectDownstreamAndUpstreamWithCycleHandlingAndDeterminism() {
        stubTopologyLoad(false);

        BlastRadiusResponse downstream1 = service.analyzeBlastRadius(
                authA, topologyA.getId(),
                new BlastRadiusRequest(ordersDb.getId(), AnalysisDirection.DOWNSTREAM, 5, 200, null, false));
        BlastRadiusResponse downstream2 = service.analyzeBlastRadius(
                authA, topologyA.getId(),
                new BlastRadiusRequest(ordersDb.getId(), AnalysisDirection.DOWNSTREAM, 5, 200, null, false));

        assertThat(downstream1.directlyAffected().stream().map(a -> a.component().displayName()))
                .containsExactlyInAnyOrder("checkout-api", "billing-api", "legacy-svc");
        assertThat(downstream1.indirectlyAffected().stream().map(a -> a.component().displayName()))
                .containsExactlyInAnyOrder("gateway", "ingress");
        // Ownership edge (deployment OWNS checkoutApi) excluded by default
        assertThat(downstream1.indirectlyAffected().stream().map(a -> a.component().displayName()))
                .doesNotContain("checkout-deploy");
        // Stale node flagged as UNCERTAIN_IMPACT
        assertThat(downstream1.directlyAffected())
                .anyMatch(a -> a.component().displayName().equals("legacy-svc")
                        && a.impactClassification() == ImpactClassification.UNCERTAIN_IMPACT
                        && a.containsStaleOrMissing());
        assertThat(downstream1.topologyQuality().staleNodesEncountered()).isEqualTo(1);
        assertThat(downstream1.topologyQuality().latestSnapshotVersion()).isEqualTo(3L);
        // Deterministic across repeated runs
        assertThat(downstream1.directlyAffected()).isEqualTo(downstream2.directlyAffected());
        assertThat(downstream1.indirectlyAffected()).isEqualTo(downstream2.indirectlyAffected());

        // Upstream dependencies of checkoutApi
        BlastRadiusResponse upstream = service.analyzeDependencies(
                authA, topologyA.getId(),
                new DependencyQueryRequest(checkoutApi.getId(), AnalysisDirection.UPSTREAM, 5, 200, null, false));
        assertThat(upstream.upstreamDependencies().stream().map(a -> a.component().displayName()))
                .containsExactlyInAnyOrder("orders-db", "redis-cache", "billing-api", "worker-node-1");
    }

    @Test
    void respectsRelationshipFiltersAndOwnershipInclusionAndDepthVisitedLimits() {
        stubTopologyLoad(true);

        // Include ownership -> checkout-deploy now appears downstream of checkoutApi
        BlastRadiusResponse withOwnership = service.analyzeBlastRadius(
                authA, topologyA.getId(),
                new BlastRadiusRequest(checkoutApi.getId(), AnalysisDirection.DOWNSTREAM, 5, 200, null, true));
        assertThat(withOwnership.directlyAffected().stream().map(a -> a.component().displayName()))
                .contains("checkout-deploy");
        assertThat(withOwnership.topologyQuality().latestReconciliationPartial()).isTrue();

        // Depth = 1 truncates indirect dependants of ordersDb
        BlastRadiusResponse depthLimited = service.analyzeBlastRadius(
                authA, topologyA.getId(),
                new BlastRadiusRequest(ordersDb.getId(), AnalysisDirection.DOWNSTREAM, 1, 200, null, false));
        assertThat(depthLimited.truncated()).isTrue();
        assertThat(depthLimited.truncationReason()).isEqualTo(TruncationReason.MAX_DEPTH_REACHED);
        assertThat(depthLimited.indirectlyAffected()).isEmpty();

        // Max visited = 2 truncates BFS
        BlastRadiusResponse visitedLimited = service.analyzeBlastRadius(
                authA, topologyA.getId(),
                new BlastRadiusRequest(ordersDb.getId(), AnalysisDirection.DOWNSTREAM, 5, 2, null, false));
        assertThat(visitedLimited.truncated()).isTrue();
        assertThat(visitedLimited.truncationReason()).isEqualTo(TruncationReason.MAX_VISITED_NODES_REACHED);
    }

    @Test
    void computesExplainableExposureScoresAndSinglePointsOfFailure() {
        stubTopologyLoad(false);

        ComponentExposureResponse dbExposure = service.evaluateComponentExposure(
                authA, topologyA.getId(), ordersDb.getId());
        assertThat(dbExposure.rawExposureScore()).isGreaterThanOrEqualTo(75.0);
        assertThat(dbExposure.severityLabel()).isEqualTo(SeverityLabel.CRITICAL);
        assertThat(dbExposure.directDependantsCount()).isEqualTo(3);
        assertThat(dbExposure.indirectDependantsCount()).isEqualTo(2);
        assertThat(dbExposure.criticalApplicationsReachable()).isGreaterThanOrEqualTo(2);
        assertThat(dbExposure.scoreFactors()).hasSize(5);

        SinglePointOfFailureResponse spof = service.detectSinglePointsOfFailure(
                authA, topologyA.getId(), new SinglePointOfFailureRequest(5, 200, 2, null, false));
        assertThat(spof.candidates()).isNotEmpty();
        assertThat(spof.candidates().get(0).component().displayName()).isEqualTo("orders-db");
        assertThat(spof.candidates().get(0).candidateClassification()).isEqualTo("STRUCTURAL_CANDIDATE");
        // MISSING component is excluded from SPOF evaluation
        assertThat(spof.candidates().stream().map(c -> c.component().displayName()))
                .doesNotContain("ghost-svc");
    }

    @Test
    void enforcesCrossTenantAndCrossEnvironmentIsolation() {
        AuthorizedTenantContext authB = new AuthorizedTenantContext(tenantB.getId(), UUID.randomUUID(), UUID.randomUUID());
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantB.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.evaluateComponentExposure(authB, topologyA.getId(), ordersDb.getId()))
                .isInstanceOf(TopologyNotFoundException.class);

        AuthorizedTenantContext wrongEnv = new AuthorizedTenantContext(tenantA.getId(), envB.getId(), UUID.randomUUID());
        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));

        assertThatThrownBy(() -> service.evaluateComponentExposure(wrongEnv, topologyA.getId(), ordersDb.getId()))
                .isInstanceOf(SecurityException.class);
    }

    private void stubTopologyLoad(boolean partialRun) {
        TopologySnapshot snap = new TopologySnapshot(
                UUID.randomUUID(), topologyA, 3L, RelationshipProvenance.OBSERVED, Map.of(), 10, 12);
        snap.finalizeSnapshot();
        ReconciliationRun run = new ReconciliationRun(
                UUID.randomUUID(), topologyA, UUID.randomUUID(), UUID.randomUUID(),
                ObservationSource.KUBERNETES, "run-1", !partialRun, Instant.now());
        run.complete(partialRun ? ReconciliationRunStatus.PARTIAL : ReconciliationRunStatus.COMPLETED,
                10, 10, 0, 0, 0, 12, 0, 0, 0, 0, 0, snap.getId(), List.of(), null, Instant.now());

        when(topologyRepository.findByIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(nodeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(allNodes);
        when(edgeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(allEdges);
        when(snapshotRepository.findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(snap));
        when(reconciliationRunRepository.findAllByTopologyIdAndTenantIdOrderByStartedAtDesc(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of(run));
    }

    private TopologyNode node(
            String name, ComponentType type, CriticalityLevel crit, ComponentLifecycleState state
    ) {
        return new TopologyNode(
                UUID.randomUUID(), topologyA, "ext://" + name, name, type,
                InfrastructureProvider.KUBERNETES, "us-east-1", null, state, crit, Map.of(), Map.of());
    }

    private TopologyEdge edge(TopologyNode src, TopologyNode tgt, RelationshipType type) {
        return new TopologyEdge(
                UUID.randomUUID(), topologyA, src, tgt, type,
                CriticalityLevel.HIGH, RelationshipProvenance.OBSERVED, new BigDecimal("0.9800"), Map.of());
    }
}
