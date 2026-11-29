package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AffectedComponent;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AnalysisDirection;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.BlastRadiusResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentExposureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.DependencyQueryRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ScoreFactor;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureCandidate;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureRequest;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SinglePointOfFailureResponse;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TopologyQualitySummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TruncationReason;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.TopologyGraphProjection.TraversalResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only graph intelligence engine providing bounded blast-radius analysis,
 * upstream/downstream dependency queries, explainable exposure scoring, and
 * structural single-point-of-failure candidate detection.
 */
@Service
public class BlastRadiusAnalysisService {

    private static final int DEFAULT_SPOF_MIN_DEPENDANTS = 2;

    private final TopologyRepository topologyRepository;
    private final TopologyNodeRepository nodeRepository;
    private final TopologyEdgeRepository edgeRepository;
    private final TopologySnapshotRepository snapshotRepository;
    private final ReconciliationRunRepository reconciliationRunRepository;
    private final Clock clock;

    @Autowired
    public BlastRadiusAnalysisService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologyEdgeRepository edgeRepository,
            TopologySnapshotRepository snapshotRepository,
            ReconciliationRunRepository reconciliationRunRepository
    ) {
        this(topologyRepository, nodeRepository, edgeRepository, snapshotRepository,
                reconciliationRunRepository, Clock.systemUTC());
    }

    BlastRadiusAnalysisService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologyEdgeRepository edgeRepository,
            TopologySnapshotRepository snapshotRepository,
            ReconciliationRunRepository reconciliationRunRepository,
            Clock clock
    ) {
        this.topologyRepository = topologyRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.snapshotRepository = snapshotRepository;
        this.reconciliationRunRepository = reconciliationRunRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BlastRadiusResponse analyzeBlastRadius(
            AuthorizedTenantContext auth,
            UUID topologyId,
            BlastRadiusRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        return executeGraphQuery(
                auth,
                topologyId,
                request.targetComponentId(),
                request.direction() != null ? request.direction() : AnalysisDirection.DOWNSTREAM,
                boundedDepth(request.maxDepth()),
                boundedVisited(request.maxVisitedNodes()),
                RelationshipTraversalPolicy.resolve(request.relationshipFilters(), request.includeOwnershipRelationships())
        );
    }

    @Transactional(readOnly = true)
    public BlastRadiusResponse analyzeDependencies(
            AuthorizedTenantContext auth,
            UUID topologyId,
            DependencyQueryRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        return executeGraphQuery(
                auth,
                topologyId,
                request.targetComponentId(),
                request.direction() != null ? request.direction() : AnalysisDirection.UPSTREAM,
                boundedDepth(request.maxDepth()),
                boundedVisited(request.maxVisitedNodes()),
                RelationshipTraversalPolicy.resolve(request.relationshipFilters(), request.includeOwnershipRelationships())
        );
    }

    @Transactional(readOnly = true)
    public ComponentExposureResponse evaluateComponentExposure(
            AuthorizedTenantContext auth,
            UUID topologyId,
            UUID componentId
    ) {
        LoadedTopology loaded = loadAuthorizedTopology(auth, topologyId);
        TopologyNode target = loaded.graph().requireNode(componentId);
        RelationshipTraversalPolicy policy = RelationshipTraversalPolicy.resolve(null, false);

        TraversalResult downstream = loaded.graph().traverseDownstream(
                componentId,
                policy,
                DependencyAnalysisContracts.DEFAULT_MAX_DEPTH,
                DependencyAnalysisContracts.DEFAULT_MAX_VISITED_NODES
        );
        TraversalResult upstream = loaded.graph().traverseUpstream(
                componentId,
                policy,
                DependencyAnalysisContracts.DEFAULT_MAX_DEPTH,
                DependencyAnalysisContracts.DEFAULT_MAX_VISITED_NODES
        );

        ScoreResult score = computeExposureScore(target, downstream);
        TopologyQualitySummary quality = buildQualitySummary(loaded, downstream);

        return new ComponentExposureResponse(
                topologyId,
                TopologyGraphProjection.toSummary(target),
                score.rawScore(),
                score.severityLabel(),
                score.directDependants(),
                score.indirectDependants(),
                score.criticalApplicationsReachable(),
                upstream.affected().size(),
                score.uncertainDueToStale(),
                quality,
                score.factors(),
                Instant.now(clock)
        );
    }

    @Transactional(readOnly = true)
    public SinglePointOfFailureResponse detectSinglePointsOfFailure(
            AuthorizedTenantContext auth,
            UUID topologyId,
            SinglePointOfFailureRequest request
    ) {
        LoadedTopology loaded = loadAuthorizedTopology(auth, topologyId);
        int maxDepth = boundedDepth(request != null ? request.maxDepth() : null);
        int maxVisited = boundedVisited(request != null ? request.maxVisitedNodes() : null);
        int threshold = (request != null && request.minDependantsThreshold() != null)
                ? request.minDependantsThreshold()
                : DEFAULT_SPOF_MIN_DEPENDANTS;
        RelationshipTraversalPolicy policy = RelationshipTraversalPolicy.resolve(
                request != null ? request.relationshipFilters() : null,
                request != null ? request.includeOwnershipRelationships() : null
        );

        List<SinglePointOfFailureCandidate> candidates = new ArrayList<>();
        int totalStaleNodes = 0;
        int totalMissingNodes = 0;
        int totalStaleEdges = 0;
        boolean anyTruncated = false;

        List<TopologyNode> nodes = loaded.graph().allNodes();
        int evaluated = 0;
        for (TopologyNode node : nodes) {
            if (node.getLifecycleState() == ComponentLifecycleState.MISSING) {
                totalMissingNodes++;
                continue;
            }
            if (evaluated >= maxVisited) {
                anyTruncated = true;
                break;
            }
            evaluated++;

            TraversalResult downstream = loaded.graph().traverseDownstream(
                    node.getId(), policy, maxDepth, maxVisited);
            if (downstream.truncated()) {
                anyTruncated = true;
            }
            totalStaleNodes = Math.max(totalStaleNodes, downstream.staleNodesEncountered());
            totalStaleEdges = Math.max(totalStaleEdges, downstream.staleEdgesEncountered());

            ScoreResult score = computeExposureScore(node, downstream);
            int totalDependants = score.directDependants() + score.indirectDependants();
            if (totalDependants >= threshold || score.criticalApplicationsReachable() >= 1) {
                candidates.add(new SinglePointOfFailureCandidate(
                        TopologyGraphProjection.toSummary(node),
                        "STRUCTURAL_CANDIDATE",
                        score.rawScore(),
                        score.severityLabel(),
                        totalDependants,
                        score.criticalApplicationsReachable(),
                        score.uncertainDueToStale(),
                        score.factors()
                ));
            }
        }

        candidates.sort(Comparator
                .comparingDouble(SinglePointOfFailureCandidate::rawExposureScore).reversed()
                .thenComparing(c -> c.component().id()));

        TopologyQualitySummary quality = new TopologyQualitySummary(
                loaded.topology().getCurrentVersion(),
                loaded.latestSnapshot().map(TopologySnapshot::getId).orElse(null),
                loaded.latestSnapshot().map(TopologySnapshot::getVersionNumber).orElse(null),
                loaded.latestRunPartial(),
                totalStaleNodes,
                totalMissingNodes,
                totalStaleEdges
        );

        return new SinglePointOfFailureResponse(
                topologyId,
                quality,
                evaluated,
                anyTruncated,
                List.copyOf(candidates),
                Instant.now(clock)
        );
    }

    private BlastRadiusResponse executeGraphQuery(
            AuthorizedTenantContext auth,
            UUID topologyId,
            UUID targetComponentId,
            AnalysisDirection direction,
            int maxDepth,
            int maxVisited,
            RelationshipTraversalPolicy policy
    ) {
        LoadedTopology loaded = loadAuthorizedTopology(auth, topologyId);
        TopologyNode target = loaded.graph().requireNode(targetComponentId);

        TraversalResult downstream = (direction == AnalysisDirection.DOWNSTREAM || direction == AnalysisDirection.BOTH)
                ? loaded.graph().traverseDownstream(targetComponentId, policy, maxDepth, maxVisited)
                : new TraversalResult(List.of(), false, TruncationReason.NONE, 0, 0, 0);

        TraversalResult upstream = (direction == AnalysisDirection.UPSTREAM || direction == AnalysisDirection.BOTH)
                ? loaded.graph().traverseUpstream(targetComponentId, policy, maxDepth, maxVisited)
                : new TraversalResult(List.of(), false, TruncationReason.NONE, 0, 0, 0);

        List<AffectedComponent> direct = downstream.affected().stream()
                .filter(a -> a.depth() == 1)
                .toList();
        List<AffectedComponent> indirect = downstream.affected().stream()
                .filter(a -> a.depth() > 1)
                .toList();

        boolean truncated = downstream.truncated() || upstream.truncated();
        TruncationReason reason = downstream.truncated()
                ? downstream.truncationReason()
                : upstream.truncationReason();

        TopologyQualitySummary quality = new TopologyQualitySummary(
                loaded.topology().getCurrentVersion(),
                loaded.latestSnapshot().map(TopologySnapshot::getId).orElse(null),
                loaded.latestSnapshot().map(TopologySnapshot::getVersionNumber).orElse(null),
                loaded.latestRunPartial(),
                downstream.staleNodesEncountered() + upstream.staleNodesEncountered(),
                downstream.missingNodesEncountered() + upstream.missingNodesEncountered(),
                downstream.staleEdgesEncountered() + upstream.staleEdgesEncountered()
        );

        return new BlastRadiusResponse(
                topologyId,
                TopologyGraphProjection.toSummary(target),
                direction,
                maxDepth,
                maxVisited,
                truncated,
                reason,
                quality,
                direct,
                indirect,
                upstream.affected(),
                Instant.now(clock)
        );
    }

    private LoadedTopology loadAuthorizedTopology(AuthorizedTenantContext auth, UUID topologyId) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(topologyId, "topologyId must not be null");

        Topology topology = topologyRepository.findByIdAndTenantId(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());

        List<TopologyNode> nodes = nodeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());
        List<TopologyEdge> edges = edgeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());
        Optional<TopologySnapshot> latestSnapshot = snapshotRepository
                .findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyId, auth.tenantId());
        List<ReconciliationRun> runs = reconciliationRunRepository
                .findAllByTopologyIdAndTenantIdOrderByStartedAtDesc(topologyId, auth.tenantId());
        boolean latestPartial = !runs.isEmpty() && runs.get(0).getStatus() == ReconciliationRunStatus.PARTIAL;

        return new LoadedTopology(
                topology,
                new TopologyGraphProjection(nodes, edges),
                latestSnapshot,
                latestPartial
        );
    }

    private static TopologyQualitySummary buildQualitySummary(LoadedTopology loaded, TraversalResult traversal) {
        return new TopologyQualitySummary(
                loaded.topology().getCurrentVersion(),
                loaded.latestSnapshot().map(TopologySnapshot::getId).orElse(null),
                loaded.latestSnapshot().map(TopologySnapshot::getVersionNumber).orElse(null),
                loaded.latestRunPartial(),
                traversal.staleNodesEncountered(),
                traversal.missingNodesEncountered(),
                traversal.staleEdgesEncountered()
        );
    }

    /**
     * Deterministic, explainable exposure scoring formula:
     * rawScore = min(100, baseCriticality + downstreamDependants + criticalReachable + depthProximity)
     * Separate from SeverityLabel; staleness is surfaced explicitly as an uncertainty factor.
     */
    private static ScoreResult computeExposureScore(TopologyNode target, TraversalResult downstream) {
        double basePoints = switch (target.getCriticality()) {
            case CRITICAL -> 30.0;
            case HIGH -> 20.0;
            case MEDIUM -> 10.0;
            case LOW -> 5.0;
            case UNKNOWN -> 8.0;
        };

        int directCount = 0;
        int indirectCount = 0;
        int criticalAppsReachable = 0;
        int highNodesReachable = 0;
        int minDepth = Integer.MAX_VALUE;
        boolean uncertain = target.getLifecycleState() == ComponentLifecycleState.STALE
                || target.getLifecycleState() == ComponentLifecycleState.MISSING
                || downstream.staleNodesEncountered() > 0
                || downstream.missingNodesEncountered() > 0
                || downstream.staleEdgesEncountered() > 0;

        for (AffectedComponent affected : downstream.affected()) {
            if (affected.depth() == 1) {
                directCount++;
            } else {
                indirectCount++;
            }
            if (affected.depth() < minDepth) {
                minDepth = affected.depth();
            }
            ComponentType type = affected.component().componentType();
            CriticalityLevel crit = affected.component().criticality();
            if (crit == CriticalityLevel.CRITICAL
                    && (type == ComponentType.APPLICATION || type == ComponentType.MICROSERVICE
                    || type == ComponentType.API_GATEWAY)) {
                criticalAppsReachable++;
            } else if (crit == CriticalityLevel.HIGH) {
                highNodesReachable++;
            }
            if (affected.containsStaleOrMissing()) {
                uncertain = true;
            }
        }

        double dependantPoints = Math.min(30.0, directCount * 6.0 + indirectCount * 2.0);
        double criticalReachablePoints = Math.min(25.0, criticalAppsReachable * 10.0 + highNodesReachable * 4.0);
        double depthPoints = downstream.affected().isEmpty()
                ? 0.0
                : (directCount > 0 ? 15.0 : Math.max(3.0, 15.0 - minDepth * 3.0));

        double rawScore = Math.min(100.0, basePoints + dependantPoints + criticalReachablePoints + depthPoints);
        SeverityLabel severity = rawScore >= 75.0 ? SeverityLabel.CRITICAL
                : (rawScore >= 50.0 ? SeverityLabel.HIGH
                : (rawScore >= 25.0 ? SeverityLabel.MODERATE : SeverityLabel.LOW));

        List<ScoreFactor> factors = List.of(
                new ScoreFactor("BASE_CRITICALITY", basePoints,
                        "Component criticality is " + target.getCriticality()),
                new ScoreFactor("DOWNSTREAM_DEPENDANTS", dependantPoints,
                        directCount + " direct and " + indirectCount + " indirect downstream dependants"),
                new ScoreFactor("CRITICAL_APPLICATIONS_REACHABLE", criticalReachablePoints,
                        criticalAppsReachable + " critical applications/services and "
                                + highNodesReachable + " high-criticality components reachable"),
                new ScoreFactor("DEPENDENCY_DEPTH_PROXIMITY", depthPoints,
                        downstream.affected().isEmpty() ? "No downstream dependants"
                                : "Nearest downstream dependant at depth " + minDepth),
                new ScoreFactor("TOPOLOGY_UNCERTAINTY", 0.0,
                        uncertain ? "Path or target contains stale/missing/low-confidence topology data"
                                : "All traversed nodes and edges are active")
        );

        return new ScoreResult(
                rawScore,
                severity,
                directCount,
                indirectCount,
                criticalAppsReachable,
                uncertain,
                factors
        );
    }

    private static int boundedDepth(Integer requested) {
        if (requested == null) {
            return DependencyAnalysisContracts.DEFAULT_MAX_DEPTH;
        }
        return Math.min(DependencyAnalysisContracts.HARD_MAX_DEPTH, Math.max(1, requested));
    }

    private static int boundedVisited(Integer requested) {
        if (requested == null) {
            return DependencyAnalysisContracts.DEFAULT_MAX_VISITED_NODES;
        }
        return Math.min(DependencyAnalysisContracts.HARD_MAX_VISITED_NODES, Math.max(1, requested));
    }

    private record LoadedTopology(
            Topology topology,
            TopologyGraphProjection graph,
            Optional<TopologySnapshot> latestSnapshot,
            boolean latestRunPartial
    ) {
    }

    private record ScoreResult(
            double rawScore,
            SeverityLabel severityLabel,
            int directDependants,
            int indirectDependants,
            int criticalApplicationsReachable,
            boolean uncertainDueToStale,
            List<ScoreFactor> factors
    ) {
    }
}
