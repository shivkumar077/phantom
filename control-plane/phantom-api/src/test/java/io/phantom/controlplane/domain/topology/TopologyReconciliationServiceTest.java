package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.connector.Connector;
import io.phantom.controlplane.domain.connector.ConnectorStatus;
import io.phantom.controlplane.domain.environment.EnvironmentStatus;
import io.phantom.controlplane.domain.environment.EnvironmentType;
import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantStatus;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconcileTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconciliationRunResponse;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TopologyReconciliationServiceTest {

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
    private DiscoveryIngestionBatchRepository batchRepository;
    @Mock
    private TopologyObservationRepository observationRepository;
    @Mock
    private ReconciliationRunRepository runRepository;

    private TopologyReconciliationService service;

    private Tenant tenantA;
    private Tenant tenantB;
    private ExecutionEnvironment envA;
    private ExecutionEnvironment envB;
    private Topology topologyA;
    private Connector connectorA;
    private AuthorizedTenantContext authA;

    @BeforeEach
    void setUp() {
        service = new TopologyReconciliationService(
                topologyRepository, nodeRepository, edgeRepository,
                snapshotRepository, snapshotNodeRepository, snapshotEdgeRepository,
                batchRepository, observationRepository, runRepository, Clock.systemUTC());

        tenantA = new Tenant(UUID.randomUUID(), "Acme", "acme", TenantStatus.ACTIVE);
        tenantB = new Tenant(UUID.randomUUID(), "Globex", "globex", TenantStatus.ACTIVE);
        Project projA = new Project(UUID.randomUUID(), tenantA, "Core", "core", null);
        envA = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "prod", EnvironmentType.PRODUCTION, EnvironmentStatus.ACTIVE);
        envB = new ExecutionEnvironment(
                UUID.randomUUID(), tenantA, projA, "staging", EnvironmentType.STAGING, EnvironmentStatus.ACTIVE);
        topologyA = new Topology(
                UUID.randomUUID(), tenantA, projA, envA, "prod-graph", null, TopologyLifecycleStatus.ACTIVE);
        connectorA = new Connector(UUID.randomUUID(), tenantA, projA, envA, ConnectorStatus.ACTIVE);
        authA = new AuthorizedTenantContext(tenantA.getId(), envA.getId(), connectorA.getId());
    }

    @Test
    void reconcilesNewNodesValidEdgesAndUnresolvedRelationshipsWithSnapshot() {
        UUID batchId = UUID.randomUUID();
        DiscoveryIngestionBatch batch = new DiscoveryIngestionBatch(
                batchId, tenantA, envA, connectorA, UUID.randomUUID(),
                "disc-1:batch:0", ObservationSource.KUBERNETES, "FULL",
                4, 4, 0, 0, "ACCEPTED", "OK");

        TopologyObservation podObs = nodeObs(batchId, "k8s://c1/core/Pod/ns/p1", ComponentType.CONTAINER,
                ComponentLifecycleState.ACTIVE, Map.of("k8s.phase", "Running"));
        TopologyObservation nodeObs = nodeObs(batchId, "k8s://c1/core/Node/n1", ComponentType.KUBERNETES_NODE,
                ComponentLifecycleState.ACTIVE, Map.of());
        TopologyObservation validRel = relObs(batchId, "HOSTED_ON",
                "k8s://c1/core/Pod/ns/p1", "k8s://c1/core/Node/n1", "DIRECTLY");
        TopologyObservation unresolvedRel = relObs(batchId, "STORES_IN",
                "k8s://c1/core/Pod/ns/p1", "k8s://c1/core/PersistentVolumeClaim/ns/missing-pvc", "DIRECTLY");

        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-1")).thenReturn(Optional.empty());
        when(topologyRepository.findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(batchRepository.findById(batchId)).thenReturn(Optional.of(batch));
        when(observationRepository.findAllByBatchIdAndTenantId(batchId, tenantA.getId()))
                .thenReturn(List.of(podObs, nodeObs, validRel, unresolvedRel));
        when(nodeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of());
        when(edgeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of());
        when(snapshotRepository.findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.empty());
        when(runRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(snapshotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationRunResponse resp = service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(batchId, "rec-1", true));

        assertThat(resp.status()).isEqualTo(ReconciliationRunStatus.PARTIAL);
        assertThat(resp.nodesCreated()).isEqualTo(2);
        assertThat(resp.edgesCreated()).isEqualTo(1);
        assertThat(resp.unresolvedRelationships()).isEqualTo(1);
        assertThat(resp.unresolvedDiagnostics()).hasSize(1);
        assertThat(resp.snapshotId()).isNotNull();
        verify(topologyRepository).findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId());
    }

    @Test
    void doesNotMarkStaleOnPartialOrIncrementalScanAndRestoresStaleNodesOnCompleteScan() {
        TopologyNode existingNode = new TopologyNode(
                UUID.randomUUID(), topologyA, "k8s://c1/core/Pod/ns/old-pod", "old-pod",
                ComponentType.CONTAINER, InfrastructureProvider.KUBERNETES, null, null,
                ComponentLifecycleState.ACTIVE, CriticalityLevel.MEDIUM, Map.of(), Map.of());
        existingNode.recordReconciledObservation(ObservationSource.KUBERNETES, Instant.now(), Instant.now());

        UUID partialBatchId = UUID.randomUUID();
        DiscoveryIngestionBatch partialBatch = new DiscoveryIngestionBatch(
                partialBatchId, tenantA, envA, connectorA, UUID.randomUUID(),
                "disc-partial", ObservationSource.KUBERNETES, "FULL",
                0, 0, 0, 0, "PARTIAL", "403 on NetworkPolicy");

        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-partial")).thenReturn(Optional.empty());
        when(topologyRepository.findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(batchRepository.findById(partialBatchId)).thenReturn(Optional.of(partialBatch));
        when(observationRepository.findAllByBatchIdAndTenantId(partialBatchId, tenantA.getId())).thenReturn(List.of());
        when(nodeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId()))
                .thenReturn(List.of(existingNode));
        when(edgeRepository.findAllByTopologyIdAndTenantId(topologyA.getId(), tenantA.getId())).thenReturn(List.of());
        when(runRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationRunResponse partialResp = service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(partialBatchId, "rec-partial", true));
        assertThat(partialResp.nodesMarkedStale()).isZero();
        assertThat(existingNode.getLifecycleState()).isEqualTo(ComponentLifecycleState.ACTIVE);
        verify(snapshotRepository, never()).save(any());

        // Now complete FULL scan without old-pod -> marks STALE
        UUID fullBatchId = UUID.randomUUID();
        DiscoveryIngestionBatch fullBatch = new DiscoveryIngestionBatch(
                fullBatchId, tenantA, envA, connectorA, UUID.randomUUID(),
                "disc-full", ObservationSource.KUBERNETES, "FULL",
                0, 0, 0, 0, "ACCEPTED", "Complete");

        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-full")).thenReturn(Optional.empty());
        when(batchRepository.findById(fullBatchId)).thenReturn(Optional.of(fullBatch));
        when(observationRepository.findAllByBatchIdAndTenantId(fullBatchId, tenantA.getId())).thenReturn(List.of());
        when(snapshotRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationRunResponse fullResp = service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(fullBatchId, "rec-full", true));
        assertThat(fullResp.nodesMarkedStale()).isEqualTo(1);
        assertThat(existingNode.getLifecycleState()).isEqualTo(ComponentLifecycleState.STALE);

        // Later observation restores old-pod back to ACTIVE
        UUID restoreBatchId = UUID.randomUUID();
        DiscoveryIngestionBatch restoreBatch = new DiscoveryIngestionBatch(
                restoreBatchId, tenantA, envA, connectorA, UUID.randomUUID(),
                "disc-restore", ObservationSource.KUBERNETES, "INCREMENTAL",
                1, 1, 0, 0, "ACCEPTED", "Restored");
        TopologyObservation restoredObs = nodeObs(
                restoreBatchId, "k8s://c1/core/Pod/ns/old-pod", ComponentType.CONTAINER,
                ComponentLifecycleState.ACTIVE, Map.of());

        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-restore")).thenReturn(Optional.empty());
        when(batchRepository.findById(restoreBatchId)).thenReturn(Optional.of(restoreBatch));
        when(observationRepository.findAllByBatchIdAndTenantId(restoreBatchId, tenantA.getId()))
                .thenReturn(List.of(restoredObs));

        ReconciliationRunResponse restoreResp = service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(restoreBatchId, "rec-restore", false));
        assertThat(restoreResp.nodesUpdated()).isEqualTo(1);
        assertThat(existingNode.getLifecycleState()).isEqualTo(ComponentLifecycleState.ACTIVE);
        assertThat(existingNode.getStaleSince()).isNull();
    }

    @Test
    void enforcesIdempotencyAndRejectsCrossTenantOrCrossEnvironmentBatch() {
        UUID batchId = UUID.randomUUID();
        ReconciliationRun existingRun = new ReconciliationRun(
                UUID.randomUUID(), topologyA, batchId, UUID.randomUUID(),
                ObservationSource.KUBERNETES, "rec-idem", true, Instant.now());
        existingRun.complete(ReconciliationRunStatus.COMPLETED, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                UUID.randomUUID(), List.of(), null, Instant.now());

        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-idem"))
                .thenReturn(Optional.of(existingRun));

        ReconciliationRunResponse replay = service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(batchId, "rec-idem", true));
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.nodesCreated()).isEqualTo(2);

        // Cross-environment batch rejected
        DiscoveryIngestionBatch foreignEnvBatch = new DiscoveryIngestionBatch(
                batchId, tenantA, envB, connectorA, UUID.randomUUID(),
                "disc-env-b", ObservationSource.KUBERNETES, "FULL",
                0, 0, 0, 0, "ACCEPTED", "OK");
        when(runRepository.findByTenantIdAndIdempotencyKey(tenantA.getId(), "rec-cross-env"))
                .thenReturn(Optional.empty());
        when(topologyRepository.findByIdAndTenantIdForUpdate(topologyA.getId(), tenantA.getId()))
                .thenReturn(Optional.of(topologyA));
        when(batchRepository.findById(batchId)).thenReturn(Optional.of(foreignEnvBatch));

        assertThatThrownBy(() -> service.reconcileBatch(
                authA, topologyA.getId(), new ReconcileTopologyRequest(batchId, "rec-cross-env", false)))
                .isInstanceOf(SecurityException.class);

        // Cross-tenant access rejected
        AuthorizedTenantContext authB = new AuthorizedTenantContext(tenantB.getId(), UUID.randomUUID(), UUID.randomUUID());
        when(runRepository.findByTenantIdAndIdempotencyKey(tenantB.getId(), "rec-cross-tenant"))
                .thenReturn(Optional.empty());
        when(topologyRepository.findByIdAndTenantIdForUpdate(topologyA.getId(), tenantB.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reconcileBatch(
                authB, topologyA.getId(), new ReconcileTopologyRequest(batchId, "rec-cross-tenant", false)))
                .isInstanceOf(TopologyNotFoundException.class);
    }

    private TopologyObservation nodeObs(
            UUID batchId, String extId, ComponentType type,
            ComponentLifecycleState state, Map<String, String> metadata
    ) {
        return new TopologyObservation(
                UUID.randomUUID(), tenantA, envA, UUID.randomUUID(), batchId,
                extId, type, ObservationSource.KUBERNETES, state, BigDecimal.ONE,
                Instant.now(), "fp", "obs-fp-" + extId, "DIRECTLY_OBSERVED",
                extId, "KUBERNETES", null, null, Map.of(), metadata);
    }

    private TopologyObservation relObs(
            UUID batchId, String relType, String source, String target, String unused
    ) {
        return new TopologyObservation(
                UUID.randomUUID(), tenantA, envA, UUID.randomUUID(), batchId,
                source + "->" + relType + "->" + target, ComponentType.UNKNOWN,
                ObservationSource.KUBERNETES, ComponentLifecycleState.ACTIVE,
                new BigDecimal("0.9800"), Instant.now(), "fp", "rel-fp-" + UUID.randomUUID(),
                "EXPLICIT_CONFIG_RELATIONSHIP", relType, "KUBERNETES", null, null,
                Map.of(), Map.of("rel.type", relType, "rel.source", source, "rel.target", target));
    }
}
