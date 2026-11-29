package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconcileTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ReconciliationRunResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic, tenant-safe Topology Reconciliation Engine.
 * Transforms validated infrastructure observations from a {@link DiscoveryIngestionBatch}
 * into canonical {@link TopologyNode} and {@link TopologyEdge} state, with safe stale-resource
 * handling, idempotency, pessimistic topology locking, and immutable snapshot integration.
 */
@Service
public class TopologyReconciliationService {

    private static final int MAX_DIAGNOSTICS = 50;

    private final TopologyRepository topologyRepository;
    private final TopologyNodeRepository nodeRepository;
    private final TopologyEdgeRepository edgeRepository;
    private final TopologySnapshotRepository snapshotRepository;
    private final TopologySnapshotNodeRepository snapshotNodeRepository;
    private final TopologySnapshotEdgeRepository snapshotEdgeRepository;
    private final DiscoveryIngestionBatchRepository batchRepository;
    private final TopologyObservationRepository observationRepository;
    private final ReconciliationRunRepository runRepository;
    private final Clock clock;

    @Autowired
    public TopologyReconciliationService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologyEdgeRepository edgeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            TopologySnapshotEdgeRepository snapshotEdgeRepository,
            DiscoveryIngestionBatchRepository batchRepository,
            TopologyObservationRepository observationRepository,
            ReconciliationRunRepository runRepository
    ) {
        this(topologyRepository, nodeRepository, edgeRepository, snapshotRepository,
                snapshotNodeRepository, snapshotEdgeRepository, batchRepository,
                observationRepository, runRepository, Clock.systemUTC());
    }

    TopologyReconciliationService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologyEdgeRepository edgeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            TopologySnapshotEdgeRepository snapshotEdgeRepository,
            DiscoveryIngestionBatchRepository batchRepository,
            TopologyObservationRepository observationRepository,
            ReconciliationRunRepository runRepository,
            Clock clock
    ) {
        this.topologyRepository = topologyRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotNodeRepository = snapshotNodeRepository;
        this.snapshotEdgeRepository = snapshotEdgeRepository;
        this.batchRepository = batchRepository;
        this.observationRepository = observationRepository;
        this.runRepository = runRepository;
        this.clock = clock;
    }

    @Transactional
    public ReconciliationRunResponse reconcileBatch(
            AuthorizedTenantContext auth,
            UUID topologyId,
            ReconcileTopologyRequest request
    ) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(topologyId, "topologyId must not be null");
        Objects.requireNonNull(request, "request must not be null");

        String idempotencyKey = request.idempotencyKey().trim();
        Optional<ReconciliationRun> existingRun = runRepository
                .findByTenantIdAndIdempotencyKey(auth.tenantId(), idempotencyKey);
        if (existingRun.isPresent()) {
            ReconciliationRun replay = existingRun.get();
            if (!Objects.equals(replay.getTopology().getId(), topologyId)) {
                throw new TopologyConflictException(
                        "Idempotency key already bound to a different topology");
            }
            return toResponse(replay, true);
        }

        // Acquire pessimistic write lock on the topology to serialize concurrent reconciliations and snapshots
        Topology topology = topologyRepository.findByIdAndTenantIdForUpdate(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());

        DiscoveryIngestionBatch batch = batchRepository.findById(request.batchId())
                .filter(b -> Objects.equals(b.getTenant().getId(), auth.tenantId()))
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Discovery batch " + request.batchId() + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(batch.getEnvironment().getId());
        if (!Objects.equals(batch.getEnvironment().getId(), topology.getEnvironment().getId())) {
            throw new SecurityException("Discovery batch environment does not match target topology environment");
        }

        Instant startedAt = Instant.now(clock);
        boolean eligibleForStaleSweep = request.completeFullScan()
                && "FULL".equals(batch.getDiscoveryMode())
                && "ACCEPTED".equals(batch.getStatus());

        ReconciliationRun run = new ReconciliationRun(
                UUID.randomUUID(),
                topology,
                batch.getId(),
                batch.getDiscoveryId(),
                batch.getSourceType(),
                idempotencyKey,
                eligibleForStaleSweep,
                startedAt
        );
        runRepository.save(run);

        List<TopologyObservation> observations = observationRepository
                .findAllByBatchIdAndTenantId(batch.getId(), auth.tenantId());

        List<TopologyNode> existingNodes = nodeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());
        Map<String, TopologyNode> nodesByExtId = new HashMap<>();
        for (TopologyNode n : existingNodes) {
            nodesByExtId.put(n.getExternalResourceId(), n);
        }

        List<TopologyEdge> existingEdges = edgeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());
        Map<String, TopologyEdge> edgesByKey = new HashMap<>();
        for (TopologyEdge e : existingEdges) {
            edgesByKey.put(edgeKey(e.getSourceNode().getId(), e.getTargetNode().getId(), e.getRelationshipType()), e);
        }

        List<TopologyObservation> componentObs = new ArrayList<>();
        List<TopologyObservation> relationshipObs = new ArrayList<>();
        int conflicts = 0;

        for (TopologyObservation obs : observations) {
            String prov = obs.getProvenance();
            if ("DIRECTLY_OBSERVED".equals(prov)) {
                componentObs.add(obs);
            } else if ("EXPLICIT_CONFIG_RELATIONSHIP".equals(prov)) {
                relationshipObs.add(obs);
            } else {
                // Inferred relationships are not automatically promoted into canonical edges
                conflicts++;
            }
        }

        Set<String> seenExternalIds = new HashSet<>();
        int nodesCreated = 0;
        int nodesUpdated = 0;
        int nodesUnchanged = 0;

        for (TopologyObservation obs : componentObs) {
            String extId = obs.getResourceIdentifier();
            seenExternalIds.add(extId);
            TopologyNode existing = nodesByExtId.get(extId);
            if (existing == null) {
                TopologyNode created = new TopologyNode(
                        UUID.randomUUID(),
                        topology,
                        extId,
                        obs.getDisplayName() != null ? obs.getDisplayName() : extId,
                        obs.getObservedComponentType(),
                        parseProvider(obs.getProvider()),
                        obs.getRegion(),
                        obs.getAvailabilityZone(),
                        obs.getObservedState(),
                        CriticalityLevel.MEDIUM,
                        obs.getMetadata(),
                        obs.getLabels()
                );
                created.recordReconciledObservation(obs.getObservationSource(), obs.getObservedAt(), startedAt);
                nodeRepository.save(created);
                nodesByExtId.put(extId, created);
                nodesCreated++;
            } else {
                boolean staleRestored = existing.getLifecycleState() == ComponentLifecycleState.STALE
                        || existing.getLifecycleState() == ComponentLifecycleState.MISSING;
                boolean changed = staleRestored || hasNodeChanged(existing, obs);
                if (changed) {
                    existing.updateComponent(
                            obs.getDisplayName() != null ? obs.getDisplayName() : existing.getDisplayName(),
                            obs.getObservedComponentType(),
                            parseProvider(obs.getProvider()),
                            obs.getRegion(),
                            obs.getAvailabilityZone(),
                            obs.getObservedState(),
                            null,
                            obs.getMetadata(),
                            obs.getLabels()
                    );
                    existing.recordReconciledObservation(obs.getObservationSource(), obs.getObservedAt(), startedAt);
                    nodeRepository.save(existing);
                    nodesUpdated++;
                } else {
                    existing.recordReconciledObservation(obs.getObservationSource(), obs.getObservedAt(), startedAt);
                    nodeRepository.save(existing);
                    nodesUnchanged++;
                }
            }
        }

        Set<String> seenEdgeKeys = new HashSet<>();
        List<String> unresolvedDiagnostics = new ArrayList<>();
        int edgesCreated = 0;
        int edgesUpdated = 0;
        int edgesUnchanged = 0;
        int unresolvedCount = 0;

        for (TopologyObservation relObs : relationshipObs) {
            Map<String, String> md = relObs.getMetadata();
            String relTypeRaw = md.get("rel.type");
            String sourceExtId = md.get("rel.source");
            String targetExtId = md.get("rel.target");

            RelationshipType relType = parseRelationshipType(relTypeRaw);
            if (relType == null || sourceExtId == null || targetExtId == null || sourceExtId.equals(targetExtId)) {
                conflicts++;
                continue;
            }

            TopologyNode sourceNode = nodesByExtId.get(sourceExtId);
            TopologyNode targetNode = nodesByExtId.get(targetExtId);
            if (sourceNode == null || targetNode == null) {
                unresolvedCount++;
                if (unresolvedDiagnostics.size() < MAX_DIAGNOSTICS) {
                    unresolvedDiagnostics.add("Unresolved " + relType + " edge: " + sourceExtId + " -> " + targetExtId);
                }
                continue;
            }
            if (!Objects.equals(sourceNode.getTenant().getId(), auth.tenantId())
                    || !Objects.equals(targetNode.getTenant().getId(), auth.tenantId())) {
                conflicts++;
                continue;
            }

            String key = edgeKey(sourceNode.getId(), targetNode.getId(), relType);
            seenEdgeKeys.add(key);
            TopologyEdge existingEdge = edgesByKey.get(key);
            if (existingEdge == null) {
                TopologyEdge created = new TopologyEdge(
                        UUID.randomUUID(),
                        topology,
                        sourceNode,
                        targetNode,
                        relType,
                        CriticalityLevel.MEDIUM,
                        RelationshipProvenance.OBSERVED,
                        relObs.getConfidence(),
                        Map.of()
                );
                created.markActiveObserved(RelationshipProvenance.OBSERVED, relObs.getConfidence(), relObs.getObservedAt());
                edgeRepository.save(created);
                edgesByKey.put(key, created);
                edgesCreated++;
            } else {
                boolean wasStale = !"ACTIVE".equals(existingEdge.getLifecycleState());
                existingEdge.markActiveObserved(
                        RelationshipProvenance.OBSERVED, relObs.getConfidence(), relObs.getObservedAt());
                edgeRepository.save(existingEdge);
                if (wasStale) {
                    edgesUpdated++;
                } else {
                    edgesUnchanged++;
                }
            }
        }

        // Safe stale-resource handling: ONLY after an explicit complete FULL scan with zero conflicts
        int nodesMarkedStale = 0;
        int edgesMarkedStale = 0;
        if (eligibleForStaleSweep && conflicts == 0) {
            for (TopologyNode node : nodesByExtId.values()) {
                if (node.getSourceType() == batch.getSourceType()
                        && !seenExternalIds.contains(node.getExternalResourceId())
                        && node.getLifecycleState() != ComponentLifecycleState.STALE) {
                    node.markStale(startedAt, "Absent from complete FULL scan batch " + batch.getId());
                    nodeRepository.save(node);
                    nodesMarkedStale++;
                }
            }
            for (TopologyEdge edge : edgesByKey.values()) {
                String key = edgeKey(edge.getSourceNode().getId(), edge.getTargetNode().getId(), edge.getRelationshipType());
                boolean endpointStale = edge.getSourceNode().getLifecycleState() == ComponentLifecycleState.STALE
                        || edge.getTargetNode().getLifecycleState() == ComponentLifecycleState.STALE;
                if ((endpointStale || !seenEdgeKeys.contains(key))
                        && edge.getProvenance() == RelationshipProvenance.OBSERVED
                        && !"STALE".equals(edge.getLifecycleState())) {
                    edge.markStale(startedAt);
                    edgeRepository.save(edge);
                    edgesMarkedStale++;
                }
            }
        }

        UUID snapshotId = null;
        boolean topologyChanged = (nodesCreated + nodesUpdated + nodesMarkedStale
                + edgesCreated + edgesUpdated + edgesMarkedStale) > 0;
        if (topologyChanged) {
            snapshotId = createReconciledSnapshot(topology, batch.getId(), auth.tenantId());
        }

        ReconciliationRunStatus finalStatus = (unresolvedCount > 0 || conflicts > 0 || !eligibleForStaleSweep)
                ? (unresolvedCount > 0 || conflicts > 0 ? ReconciliationRunStatus.PARTIAL : ReconciliationRunStatus.COMPLETED)
                : ReconciliationRunStatus.COMPLETED;

        run.complete(
                finalStatus,
                observations.size(),
                nodesCreated,
                nodesUpdated,
                nodesUnchanged,
                nodesMarkedStale,
                edgesCreated,
                edgesUpdated,
                edgesUnchanged,
                edgesMarkedStale,
                unresolvedCount,
                conflicts,
                snapshotId,
                unresolvedDiagnostics,
                null,
                Instant.now(clock)
        );
        return toResponse(runRepository.save(run), false);
    }

    @Transactional(readOnly = true)
    public ReconciliationRunResponse getRun(AuthorizedTenantContext auth, UUID topologyId, UUID runId) {
        Topology topology = topologyRepository.findByIdAndTenantId(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());

        ReconciliationRun run = runRepository.findByIdAndTopologyIdAndTenantId(runId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Reconciliation run " + runId + " not found in topology " + topologyId));
        return toResponse(run, false);
    }

    @Transactional(readOnly = true)
    public List<ReconciliationRunResponse> listRuns(AuthorizedTenantContext auth, UUID topologyId) {
        Topology topology = topologyRepository.findByIdAndTenantId(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());

        return runRepository.findAllByTopologyIdAndTenantIdOrderByStartedAtDesc(topologyId, auth.tenantId())
                .stream()
                .map(r -> toResponse(r, false))
                .toList();
    }

    private UUID createReconciledSnapshot(Topology topology, UUID batchId, UUID tenantId) {
        List<TopologyNode> allNodes = nodeRepository.findAllByTopologyIdAndTenantId(topology.getId(), tenantId);
        List<TopologyEdge> allEdges = edgeRepository.findAllByTopologyIdAndTenantId(topology.getId(), tenantId);

        long nextVersion = snapshotRepository
                .findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topology.getId(), tenantId)
                .map(latest -> latest.getVersionNumber() + 1L)
                .orElse(1L);

        TopologySnapshot snapshot = new TopologySnapshot(
                UUID.randomUUID(),
                topology,
                nextVersion,
                RelationshipProvenance.OBSERVED,
                Map.of("reconciliationBatchId", batchId.toString()),
                allNodes.size(),
                allEdges.size()
        );
        snapshotRepository.save(snapshot);

        List<TopologySnapshotNode> snapNodes = allNodes.stream()
                .map(n -> new TopologySnapshotNode(UUID.randomUUID(), snapshot, n))
                .toList();
        snapshotNodeRepository.saveAll(snapNodes);

        List<TopologySnapshotEdge> snapEdges = allEdges.stream()
                .map(e -> new TopologySnapshotEdge(UUID.randomUUID(), snapshot, e))
                .toList();
        snapshotEdgeRepository.saveAll(snapEdges);

        snapshot.finalizeSnapshot();
        snapshotRepository.save(snapshot);

        while (topology.getCurrentVersion() < nextVersion) {
            topology.incrementAndGetVersion();
        }
        topologyRepository.save(topology);
        return snapshot.getId();
    }

    private static boolean hasNodeChanged(TopologyNode existing, TopologyObservation obs) {
        String obsName = obs.getDisplayName() != null ? obs.getDisplayName() : existing.getDisplayName();
        return !Objects.equals(existing.getDisplayName(), obsName)
                || existing.getComponentType() != obs.getObservedComponentType()
                || existing.getLifecycleState() != obs.getObservedState()
                || !Objects.equals(existing.getRegion(), obs.getRegion())
                || !Objects.equals(existing.getAvailabilityZone(), obs.getAvailabilityZone())
                || !Objects.equals(existing.getMetadata(), obs.getMetadata())
                || !Objects.equals(existing.getLabels(), obs.getLabels());
    }

    private static InfrastructureProvider parseProvider(String raw) {
        if (raw == null || raw.isBlank()) {
            return InfrastructureProvider.UNKNOWN;
        }
        try {
            return InfrastructureProvider.valueOf(raw.trim());
        } catch (IllegalArgumentException ex) {
            return InfrastructureProvider.UNKNOWN;
        }
    }

    private static RelationshipType parseRelationshipType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return RelationshipType.valueOf(raw.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String edgeKey(UUID sourceId, UUID targetId, RelationshipType type) {
        return sourceId + "|" + targetId + "|" + type.name();
    }

    private static ReconciliationRunResponse toResponse(ReconciliationRun run, boolean replay) {
        return new ReconciliationRunResponse(
                run.getId(),
                run.getTenant().getId(),
                run.getEnvironment().getId(),
                run.getTopology().getId(),
                run.getBatchId(),
                run.getDiscoveryId(),
                run.getSourceType(),
                run.getIdempotencyKey(),
                run.getStatus(),
                run.isCompleteFullScan(),
                replay,
                run.getObservationsExamined(),
                run.getNodesCreated(),
                run.getNodesUpdated(),
                run.getNodesUnchanged(),
                run.getNodesMarkedStale(),
                run.getEdgesCreated(),
                run.getEdgesUpdated(),
                run.getEdgesUnchanged(),
                run.getEdgesMarkedStale(),
                run.getUnresolvedRelationships(),
                run.getConflictsCount(),
                run.getSnapshotId(),
                run.getUnresolvedDiagnostics(),
                run.getFailureSummary(),
                run.getStartedAt(),
                run.getCompletedAt()
        );
    }
}
