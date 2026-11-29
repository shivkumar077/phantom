package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ImpactClassification;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.CreateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.ScenarioResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulateScenarioRequest;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulatedImpactItem;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationResultResponse;
import io.phantom.controlplane.domain.topology.ReliabilitySimulationContracts.SimulationRunResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Non-destructive Reliability Scenario Simulation Engine (M9.1).
 * Evaluates hypothetical failure scenarios strictly against immutable {@link TopologySnapshot}
 * projections in memory. Never mutates canonical topology state or customer infrastructure.
 */
@Service
public class ReliabilitySimulationService {

    private static final BigDecimal LOW_CONFIDENCE = new BigDecimal("0.7000");

    private final TopologyRepository topologyRepository;
    private final TopologyNodeRepository nodeRepository;
    private final TopologySnapshotRepository snapshotRepository;
    private final TopologySnapshotNodeRepository snapshotNodeRepository;
    private final TopologySnapshotEdgeRepository snapshotEdgeRepository;
    private final ReliabilityScenarioRepository scenarioRepository;
    private final SimulationRunRepository simulationRunRepository;
    private final SimulationImpactRecordRepository impactRecordRepository;
    private final Clock clock;

    @Autowired
    public ReliabilitySimulationService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            TopologySnapshotEdgeRepository snapshotEdgeRepository,
            ReliabilityScenarioRepository scenarioRepository,
            SimulationRunRepository simulationRunRepository,
            SimulationImpactRecordRepository impactRecordRepository
    ) {
        this(topologyRepository, nodeRepository, snapshotRepository, snapshotNodeRepository,
                snapshotEdgeRepository, scenarioRepository, simulationRunRepository,
                impactRecordRepository, Clock.systemUTC());
    }

    ReliabilitySimulationService(
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            TopologySnapshotEdgeRepository snapshotEdgeRepository,
            ReliabilityScenarioRepository scenarioRepository,
            SimulationRunRepository simulationRunRepository,
            SimulationImpactRecordRepository impactRecordRepository,
            Clock clock
    ) {
        this.topologyRepository = topologyRepository;
        this.nodeRepository = nodeRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotNodeRepository = snapshotNodeRepository;
        this.snapshotEdgeRepository = snapshotEdgeRepository;
        this.scenarioRepository = scenarioRepository;
        this.simulationRunRepository = simulationRunRepository;
        this.impactRecordRepository = impactRecordRepository;
        this.clock = clock;
    }

    @Transactional
    public ScenarioResponse createScenario(
            AuthorizedTenantContext auth,
            UUID topologyId,
            CreateScenarioRequest request
    ) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(request, "request must not be null");

        Topology topology = requireAuthorizedTopology(auth, topologyId);
        String trimmedName = request.name().trim();
        if (scenarioRepository.existsByTopologyIdAndName(topologyId, trimmedName)) {
            throw new TopologyConflictException(
                    "Scenario '" + trimmedName + "' already exists in topology " + topologyId);
        }

        TopologyNode targetNode = nodeRepository
                .findByIdAndTopologyIdAndTenantId(request.targetNodeId(), topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Target component " + request.targetNodeId()
                                + " not found in topology " + topologyId));

        Map<String, String> validatedParams = ScenarioParameterValidator.validateAndNormalize(
                request.failureType(), targetNode.getId(), request.parameters());

        ReliabilityScenario scenario = new ReliabilityScenario(
                UUID.randomUUID(),
                topology,
                trimmedName,
                request.description(),
                request.failureType(),
                targetNode,
                validatedParams,
                request.severity() != null ? request.severity() : targetNode.getCriticality(),
                request.enabled() == null || request.enabled(),
                auth.actorIdentity()
        );
        return toScenarioResponse(scenarioRepository.save(scenario));
    }

    @Transactional(readOnly = true)
    public List<ScenarioResponse> listScenarios(AuthorizedTenantContext auth, UUID topologyId) {
        requireAuthorizedTopology(auth, topologyId);
        return scenarioRepository.findAllByTopologyIdAndTenantIdOrderByCreatedAtDesc(topologyId, auth.tenantId())
                .stream()
                .map(ReliabilitySimulationService::toScenarioResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ScenarioResponse getScenario(AuthorizedTenantContext auth, UUID topologyId, UUID scenarioId) {
        requireAuthorizedTopology(auth, topologyId);
        ReliabilityScenario scenario = scenarioRepository
                .findByIdAndTopologyIdAndTenantId(scenarioId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Scenario " + scenarioId + " not found in topology " + topologyId));
        return toScenarioResponse(scenario);
    }

    /**
     * Executes a deterministic, non-destructive simulation of {@code scenarioId} against
     * an immutable {@link TopologySnapshot}. Never modifies canonical topology or live infra.
     */
    @Transactional
    public SimulationRunResponse simulateScenario(
            AuthorizedTenantContext auth,
            UUID topologyId,
            UUID scenarioId,
            SimulateScenarioRequest request
    ) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(request, "request must not be null");

        String idempotencyKey = request.idempotencyKey().trim();
        Optional<SimulationRun> existingRun = simulationRunRepository
                .findByTenantIdAndIdempotencyKey(auth.tenantId(), idempotencyKey);
        if (existingRun.isPresent()) {
            SimulationRun replay = existingRun.get();
            if (!Objects.equals(replay.getTopology().getId(), topologyId)
                    || !Objects.equals(replay.getScenario().getId(), scenarioId)) {
                throw new TopologyConflictException(
                        "Simulation idempotency key already bound to a different scenario or topology");
            }
            return toRunResponse(replay, true);
        }

        Topology topology = requireAuthorizedTopology(auth, topologyId);
        ReliabilityScenario scenario = scenarioRepository
                .findByIdAndTopologyIdAndTenantId(scenarioId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Scenario " + scenarioId + " not found in topology " + topologyId));
        if (!scenario.isEnabled()) {
            throw new IllegalStateException("Scenario " + scenarioId + " is disabled");
        }

        TopologySnapshot snapshot = snapshotRepository
                .findByIdAndTopologyIdAndTenantId(request.snapshotId(), topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Snapshot " + request.snapshotId() + " not found in topology " + topologyId));
        if (snapshot.getSnapshotStatus() != SnapshotStatus.FINALIZED) {
            throw new IllegalStateException("Simulation requires a FINALIZED immutable snapshot");
        }

        int maxDepth = request.maxDepth() != null
                ? Math.min(DependencyAnalysisContracts.HARD_MAX_DEPTH, Math.max(1, request.maxDepth()))
                : DependencyAnalysisContracts.DEFAULT_MAX_DEPTH;
        int maxVisited = request.maxVisitedNodes() != null
                ? Math.min(DependencyAnalysisContracts.HARD_MAX_VISITED_NODES, Math.max(1, request.maxVisitedNodes()))
                : DependencyAnalysisContracts.DEFAULT_MAX_VISITED_NODES;

        String paramsDigest = TopologyMetadataSanitizer.digest(scenario.getParameters());
        Instant startedAt = Instant.now(clock);

        SimulationRun run = new SimulationRun(
                UUID.randomUUID(),
                topology,
                scenario,
                snapshot.getId(),
                snapshot.getVersionNumber(),
                idempotencyKey,
                paramsDigest,
                maxDepth,
                maxVisited,
                startedAt
        );
        simulationRunRepository.save(run);

        List<TopologySnapshotNode> snapNodes = snapshotNodeRepository.findAllBySnapshotId(snapshot.getId());
        List<TopologySnapshotEdge> snapEdges = snapshotEdgeRepository.findAllBySnapshotId(snapshot.getId());

        SnapshotGraph graph = new SnapshotGraph(snapNodes, snapEdges);
        TopologySnapshotNode targetNode = graph.nodesById.get(scenario.getTargetNode().getId());
        if (targetNode == null) {
            throw new TopologyNotFoundException(
                    "Target component " + scenario.getTargetNode().getId()
                            + " does not exist in snapshot " + snapshot.getId());
        }

        SimulationOutcome outcome = runFailureModel(scenario, targetNode, graph, maxDepth, maxVisited);

        List<SimulationImpactRecord> records = new ArrayList<>();
        for (SimulatedImpactItem item : outcome.directlyAffected) {
            records.add(toImpactRecord(run, item));
        }
        for (SimulatedImpactItem item : outcome.indirectlyAffected) {
            records.add(toImpactRecord(run, item));
        }
        if (!records.isEmpty()) {
            impactRecordRepository.saveAll(records);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("exposureScore", outcome.exposureScore);
        summary.put("severityLabel", outcome.severityLabel.name());
        summary.put("directCount", outcome.directlyAffected.size());
        summary.put("indirectCount", outcome.indirectlyAffected.size());
        summary.put("affectedApplicationsCount", outcome.affectedApplications.size());
        summary.put("topologyQualityWarnings", outcome.qualityWarnings);
        summary.put("assumptions", outcome.assumptions);
        summary.put("uncertaintyIndicators", outcome.uncertaintyIndicators);
        summary.put("recommendedInvestigationAreas", outcome.recommendations);

        SimulationRunStatus finalStatus = (!outcome.uncertaintyIndicators.isEmpty() || outcome.truncated)
                ? SimulationRunStatus.PARTIAL
                : SimulationRunStatus.COMPLETED;

        run.complete(finalStatus, outcome.truncated, summary, null, Instant.now(clock));
        return toRunResponse(simulationRunRepository.save(run), false);
    }

    @Transactional(readOnly = true)
    public SimulationRunResponse getSimulationRun(AuthorizedTenantContext auth, UUID topologyId, UUID runId) {
        requireAuthorizedTopology(auth, topologyId);
        SimulationRun run = simulationRunRepository
                .findByIdAndTopologyIdAndTenantId(runId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Simulation run " + runId + " not found in topology " + topologyId));
        return toRunResponse(run, false);
    }

    @Transactional(readOnly = true)
    public SimulationResultResponse getSimulationResults(
            AuthorizedTenantContext auth,
            UUID topologyId,
            UUID runId
    ) {
        requireAuthorizedTopology(auth, topologyId);
        SimulationRun run = simulationRunRepository
                .findByIdAndTopologyIdAndTenantId(runId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Simulation run " + runId + " not found in topology " + topologyId));

        List<SimulationImpactRecord> records = impactRecordRepository
                .findAllBySimulationRunIdOrderByDepthAscDisplayNameAsc(run.getId());
        List<SimulatedImpactItem> direct = new ArrayList<>();
        List<SimulatedImpactItem> indirect = new ArrayList<>();
        List<ComponentSummary> apps = new ArrayList<>();

        for (SimulationImpactRecord rec : records) {
            SimulatedImpactItem item = new SimulatedImpactItem(
                    rec.getAffectedNodeId(),
                    rec.getExternalResourceId(),
                    rec.getDisplayName(),
                    rec.getComponentType(),
                    rec.getCriticality(),
                    rec.getImpactTier(),
                    rec.getImpactClassification(),
                    rec.getDepth(),
                    rec.isUncertain(),
                    rec.getDependencyPath()
            );
            if ("DIRECT".equals(rec.getImpactTier())) {
                direct.add(item);
            } else {
                indirect.add(item);
            }
            if (rec.getComponentType() == ComponentType.APPLICATION
                    || rec.getComponentType() == ComponentType.MICROSERVICE
                    || rec.getComponentType() == ComponentType.API_GATEWAY) {
                apps.add(new ComponentSummary(
                        rec.getAffectedNodeId(),
                        rec.getExternalResourceId(),
                        rec.getDisplayName(),
                        rec.getComponentType(),
                        rec.getCriticality(),
                        ComponentLifecycleState.UNKNOWN
                ));
            }
        }

        ReliabilityScenario scenario = run.getScenario();
        TopologyNode target = scenario.getTargetNode();
        Map<String, Object> summary = run.getResultSummary();
        double score = summary.get("exposureScore") instanceof Number n ? n.doubleValue() : 0.0;
        SeverityLabel severity = summary.get("severityLabel") instanceof String s
                ? SeverityLabel.valueOf(s)
                : SeverityLabel.LOW;

        return new SimulationResultResponse(
                run.getId(),
                topologyId,
                toScenarioResponse(scenario),
                run.getSnapshotId(),
                run.getSnapshotVersion(),
                run.getStatus(),
                run.getEngineVersion(),
                run.getSimulationMode(),
                new ComponentSummary(
                        target.getId(),
                        target.getExternalResourceId(),
                        target.getDisplayName(),
                        target.getComponentType(),
                        target.getCriticality(),
                        target.getLifecycleState()
                ),
                score,
                severity,
                run.isTruncated(),
                direct,
                indirect,
                apps,
                stringList(summary.get("topologyQualityWarnings")),
                stringList(summary.get("assumptions")),
                stringList(summary.get("uncertaintyIndicators")),
                stringList(summary.get("recommendedInvestigationAreas")),
                run.getStartedAt(),
                run.getCompletedAt()
        );
    }

    private SimulationOutcome runFailureModel(
            ReliabilityScenario scenario,
            TopologySnapshotNode target,
            SnapshotGraph graph,
            int maxDepth,
            int maxVisited
    ) {
        List<String> assumptions = new ArrayList<>();
        List<String> uncertainty = new ArrayList<>();
        List<String> qualityWarnings = new ArrayList<>();
        List<String> recommendations = new ArrayList<>();

        if (target.getLifecycleState() == ComponentLifecycleState.STALE
                || target.getLifecycleState() == ComponentLifecycleState.MISSING) {
            qualityWarnings.add("Target component '" + target.getDisplayName()
                    + "' is marked " + target.getLifecycleState() + " in snapshot");
            uncertainty.add("Target resource state in snapshot is " + target.getLifecycleState());
        }

        Set<UUID> initialFailedSeeds = new HashSet<>();
        initialFailedSeeds.add(target.getNodeId());
        boolean forceUncertain = false;

        Set<RelationshipType> allowedRels = EnumSet.of(
                RelationshipType.DEPENDS_ON, RelationshipType.CALLS, RelationshipType.CONNECTS_TO,
                RelationshipType.READS_FROM, RelationshipType.WRITES_TO, RelationshipType.PUBLISHES_TO,
                RelationshipType.CONSUMES_FROM, RelationshipType.STORES_IN, RelationshipType.BACKED_BY,
                RelationshipType.HOSTED_ON, RelationshipType.ROUTES_TO
        );

        switch (scenario.getFailureType()) {
            case POD_FAILURE -> {
                assumptions.add("Simulated target Pod '" + target.getDisplayName() + "' as unavailable.");
                int healthySiblings = countHealthySiblingPods(target.getNodeId(), graph);
                boolean ignoreRedundancy = "true".equalsIgnoreCase(
                        scenario.getParameters().get("ignoreRedundancy"));
                if (healthySiblings > 0 && !ignoreRedundancy) {
                    forceUncertain = true;
                    assumptions.add("Parent controller has " + healthySiblings
                            + " healthy sibling Pod replica(s); Deployment/Service is not assumed completely unavailable.");
                    uncertainty.add("Replica failover behavior depends on readiness probes and load balancing.");
                } else {
                    assumptions.add("No healthy sibling Pod replicas detected in snapshot; downstream impact propagated.");
                }
                recommendations.add("Verify PodDisruptionBudget and readiness probe thresholds for workload.");
            }
            case NODE_FAILURE -> {
                assumptions.add("Simulated Kubernetes Node '" + target.getDisplayName() + "' as unavailable.");
                List<UUID> hostedPods = graph.incomingOfType(target.getNodeId(), RelationshipType.HOSTED_ON);
                if (hostedPods.isEmpty()) {
                    uncertainty.add("No workloads found HOSTED_ON this Node in snapshot.");
                } else {
                    for (UUID podId : hostedPods) {
                        initialFailedSeeds.add(podId);
                        if (hasReplicaOnOtherNode(podId, target.getNodeId(), graph)) {
                            forceUncertain = true;
                            uncertainty.add("Workload for Pod " + graph.nodesById.get(podId).getDisplayName()
                                    + " has replicas on other active Nodes; full outage not guaranteed.");
                        }
                    }
                }
                uncertainty.add("Cluster autoscaler and Pod rescheduling capacity are not modeled in static snapshot.");
                recommendations.add("Review node anti-affinity rules and multi-AZ replica distribution.");
            }
            case DATABASE_UNAVAILABLE -> {
                assumptions.add("Simulated Database '" + target.getDisplayName() + "' as unreachable.");
                recommendations.add("Inspect connection pool timeouts, circuit breakers, and read-replica failover.");
            }
            case SERVICE_UNAVAILABLE -> {
                assumptions.add("Simulated Service '" + target.getDisplayName()
                        + "' as unavailable across routing (ROUTES_TO) and application dependency edges.");
                recommendations.add("Distinguish Ingress/gateway routing impact from upstream service call retries.");
            }
            case NETWORK_PARTITION -> {
                String peerIdRaw = scenario.getParameters().get("peerNodeId");
                assumptions.add("Simulated hypothetical network partition affecting '" + target.getDisplayName() + "'.");
                if (peerIdRaw != null) {
                    UUID peerId = UUID.fromString(peerIdRaw);
                    if (!graph.nodesById.containsKey(peerId)) {
                        throw new TopologyNotFoundException(
                                "Partition peer component " + peerId + " not found in snapshot");
                    }
                    initialFailedSeeds.add(peerId);
                    assumptions.add("Partition scoped explicitly between target and peer " + peerId + ".");
                }
                uncertainty.add("Actual packet drop vs asymmetric routing behavior requires runtime network telemetry.");
                recommendations.add("Verify NetworkPolicies and cross-AZ fallback paths.");
            }
            case INCREASED_LATENCY -> {
                String addedMs = scenario.getParameters().get("addedLatencyMs");
                forceUncertain = true;
                assumptions.add("Simulated hypothetical +" + addedMs + "ms latency injection on '"
                        + target.getDisplayName() + "'.");
                uncertainty.add("Latency propagation cannot confirm SLA violations without live workload telemetry.");
                recommendations.add("Audit downstream RPC timeouts and retry amplification budgets.");
            }
            case STORAGE_UNAVAILABLE -> {
                assumptions.add("Simulated Storage resource '" + target.getDisplayName() + "' as unavailable.");
                allowedRels = EnumSet.of(
                        RelationshipType.STORES_IN, RelationshipType.BACKED_BY,
                        RelationshipType.READS_FROM, RelationshipType.WRITES_TO,
                        RelationshipType.DEPENDS_ON, RelationshipType.CALLS, RelationshipType.ROUTES_TO
                );
                uncertainty.add("Actual I/O stall vs read-only remount behavior depends on runtime volume mount options.");
                recommendations.add("Check StorageClass reclaimPolicy and stateful Pod mount resilience.");
            }
        }

        // Bounded downstream BFS from initialFailedSeeds
        Deque<SimBfsNode> queue = new ArrayDeque<>();
        Set<UUID> visited = new HashSet<>(initialFailedSeeds);
        for (UUID seed : initialFailedSeeds) {
            queue.add(new SimBfsNode(seed, 0, List.of(), forceUncertain));
        }

        List<SimulatedImpactItem> direct = new ArrayList<>();
        List<SimulatedImpactItem> indirect = new ArrayList<>();
        List<ComponentSummary> apps = new ArrayList<>();
        boolean truncated = false;

        // Include co-failed hosted Pods for NODE_FAILURE at depth 1 if they are not the target itself
        for (UUID seed : initialFailedSeeds) {
            if (!seed.equals(target.getNodeId())) {
                TopologySnapshotNode seedNode = graph.nodesById.get(seed);
                if (seedNode != null) {
                    boolean stale = seedNode.getLifecycleState() == ComponentLifecycleState.STALE
                            || seedNode.getLifecycleState() == ComponentLifecycleState.MISSING;
                    boolean itemUncertain = forceUncertain || stale;
                    direct.add(new SimulatedImpactItem(
                            seedNode.getNodeId(),
                            seedNode.getExternalResourceId(),
                            seedNode.getDisplayName(),
                            seedNode.getComponentType(),
                            seedNode.getCriticality(),
                            "DIRECT",
                            itemUncertain ? ImpactClassification.UNCERTAIN_IMPACT.name()
                                    : ImpactClassification.POTENTIAL_IMPACT.name(),
                            1,
                            itemUncertain,
                            List.of(target.getDisplayName() + " -[HOSTED_ON]-> " + seedNode.getDisplayName())
                    ));
                }
            }
        }

        while (!queue.isEmpty()) {
            SimBfsNode current = queue.poll();
            if (current.depth >= maxDepth) {
                for (TopologySnapshotEdge edge : graph.incomingEdges.getOrDefault(current.nodeId, List.of())) {
                    if (allowedRels.contains(edge.getRelationshipType()) && !visited.contains(edge.getSourceNodeId())) {
                        truncated = true;
                        break;
                    }
                }
                continue;
            }

            for (TopologySnapshotEdge edge : graph.incomingEdges.getOrDefault(current.nodeId, List.of())) {
                if (!allowedRels.contains(edge.getRelationshipType())) {
                    continue;
                }
                UUID nextId = edge.getSourceNodeId();
                if (!visited.add(nextId)) {
                    continue;
                }
                if (visited.size() - initialFailedSeeds.size() > maxVisited) {
                    truncated = true;
                    queue.clear();
                    break;
                }

                TopologySnapshotNode nextNode = graph.nodesById.get(nextId);
                if (nextNode == null) {
                    continue;
                }

                boolean staleNode = nextNode.getLifecycleState() == ComponentLifecycleState.STALE
                        || nextNode.getLifecycleState() == ComponentLifecycleState.MISSING;
                boolean lowConfEdge = edge.getConfidenceScore() != null
                        && edge.getConfidenceScore().compareTo(LOW_CONFIDENCE) < 0;
                if (staleNode) {
                    qualityWarnings.add("Traversed " + nextNode.getLifecycleState()
                            + " node '" + nextNode.getDisplayName() + "'");
                }
                boolean itemUncertain = current.uncertain || staleNode || lowConfEdge;

                int nextDepth = current.depth + 1;
                List<String> nextPath = new ArrayList<>(current.path.size() + 1);
                nextPath.addAll(current.path);
                nextPath.add(nextNode.getDisplayName() + " -[" + edge.getRelationshipType() + "]-> "
                        + graph.nodesById.get(current.nodeId).getDisplayName());

                String tier = nextDepth == 1 ? "DIRECT" : "INDIRECT";
                String classification = itemUncertain
                        ? ImpactClassification.UNCERTAIN_IMPACT.name()
                        : (nextDepth == 1 ? ImpactClassification.DIRECT_DEPENDENCY.name()
                        : ImpactClassification.POTENTIAL_IMPACT.name());

                SimulatedImpactItem item = new SimulatedImpactItem(
                        nextNode.getNodeId(),
                        nextNode.getExternalResourceId(),
                        nextNode.getDisplayName(),
                        nextNode.getComponentType(),
                        nextNode.getCriticality(),
                        tier,
                        classification,
                        nextDepth,
                        itemUncertain,
                        List.copyOf(nextPath)
                );

                if (nextDepth == 1) {
                    direct.add(item);
                } else {
                    indirect.add(item);
                }

                if (nextNode.getComponentType() == ComponentType.APPLICATION
                        || nextNode.getComponentType() == ComponentType.MICROSERVICE
                        || nextNode.getComponentType() == ComponentType.API_GATEWAY) {
                    apps.add(new ComponentSummary(
                            nextNode.getNodeId(),
                            nextNode.getExternalResourceId(),
                            nextNode.getDisplayName(),
                            nextNode.getComponentType(),
                            nextNode.getCriticality(),
                            nextNode.getLifecycleState()
                    ));
                }

                queue.add(new SimBfsNode(nextId, nextDepth, nextPath, itemUncertain));
            }
        }

        double base = switch (target.getCriticality()) {
            case CRITICAL -> 30.0;
            case HIGH -> 20.0;
            case MEDIUM -> 10.0;
            case LOW -> 5.0;
            case UNKNOWN -> 8.0;
        };
        double depPoints = Math.min(30.0, direct.size() * 6.0 + indirect.size() * 2.0);
        double appPoints = Math.min(25.0, apps.size() * 8.0);
        double proximity = (direct.isEmpty() && indirect.isEmpty()) ? 0.0 : (direct.isEmpty() ? 8.0 : 15.0);
        double score = Math.min(100.0, base + depPoints + appPoints + proximity);
        SeverityLabel severity = score >= 75.0 ? SeverityLabel.CRITICAL
                : (score >= 50.0 ? SeverityLabel.HIGH
                : (score >= 25.0 ? SeverityLabel.MODERATE : SeverityLabel.LOW));

        return new SimulationOutcome(
                score,
                severity,
                truncated,
                direct,
                indirect,
                apps,
                qualityWarnings,
                assumptions,
                uncertainty,
                recommendations
        );
    }

    private int countHealthySiblingPods(UUID podId, SnapshotGraph graph) {
        int siblings = 0;
        for (TopologySnapshotEdge ownEdge : graph.incomingEdges.getOrDefault(podId, List.of())) {
            if (ownEdge.getRelationshipType() == RelationshipType.OWNS) {
                UUID ownerId = ownEdge.getSourceNodeId();
                for (TopologySnapshotEdge childEdge : graph.outgoingEdges.getOrDefault(ownerId, List.of())) {
                    if (childEdge.getRelationshipType() == RelationshipType.OWNS
                            && !childEdge.getTargetNodeId().equals(podId)) {
                        TopologySnapshotNode sibling = graph.nodesById.get(childEdge.getTargetNodeId());
                        if (sibling != null && sibling.getLifecycleState() == ComponentLifecycleState.ACTIVE) {
                            siblings++;
                        }
                    }
                }
            }
        }
        return siblings;
    }

    private boolean hasReplicaOnOtherNode(UUID podId, UUID failedNodeId, SnapshotGraph graph) {
        for (TopologySnapshotEdge ownEdge : graph.incomingEdges.getOrDefault(podId, List.of())) {
            if (ownEdge.getRelationshipType() == RelationshipType.OWNS) {
                UUID ownerId = ownEdge.getSourceNodeId();
                for (TopologySnapshotEdge childEdge : graph.outgoingEdges.getOrDefault(ownerId, List.of())) {
                    if (childEdge.getRelationshipType() == RelationshipType.OWNS
                            && !childEdge.getTargetNodeId().equals(podId)) {
                        for (TopologySnapshotEdge hostEdge : graph.outgoingEdges
                                .getOrDefault(childEdge.getTargetNodeId(), List.of())) {
                            if (hostEdge.getRelationshipType() == RelationshipType.HOSTED_ON
                                    && !hostEdge.getTargetNodeId().equals(failedNodeId)) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private Topology requireAuthorizedTopology(AuthorizedTenantContext auth, UUID topologyId) {
        Topology topology = topologyRepository.findByIdAndTenantId(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());
        return topology;
    }

    private static SimulationImpactRecord toImpactRecord(SimulationRun run, SimulatedImpactItem item) {
        return new SimulationImpactRecord(
                UUID.randomUUID(),
                run,
                item.nodeId(),
                item.externalResourceId(),
                item.displayName(),
                item.componentType(),
                item.criticality(),
                item.impactTier(),
                item.impactClassification(),
                item.depth(),
                item.uncertain(),
                item.dependencyPath()
        );
    }

    private static ScenarioResponse toScenarioResponse(ReliabilityScenario s) {
        return new ScenarioResponse(
                s.getId(),
                s.getTenant().getId(),
                s.getEnvironment().getId(),
                s.getTopology().getId(),
                s.getName(),
                s.getDescription(),
                s.getFailureType(),
                s.getTargetNode().getId(),
                s.getParameters(),
                s.getSeverity(),
                s.getScenarioVersion(),
                s.isEnabled(),
                s.getCreatedBy(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }

    private static SimulationRunResponse toRunResponse(SimulationRun r, boolean replay) {
        return new SimulationRunResponse(
                r.getId(),
                r.getTenant().getId(),
                r.getEnvironment().getId(),
                r.getTopology().getId(),
                r.getScenario().getId(),
                r.getScenarioVersion(),
                r.getSnapshotId(),
                r.getSnapshotVersion(),
                r.getIdempotencyKey(),
                r.getStatus(),
                r.getEngineVersion(),
                r.getSimulationMode(),
                r.getParametersDigest(),
                r.isTruncated(),
                replay,
                r.getFailureDiagnostics(),
                r.getStartedAt(),
                r.getCompletedAt()
        );
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object raw) {
        if (raw instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static final class SnapshotGraph {
        final Map<UUID, TopologySnapshotNode> nodesById = new LinkedHashMap<>();
        final Map<UUID, List<TopologySnapshotEdge>> outgoingEdges = new HashMap<>();
        final Map<UUID, List<TopologySnapshotEdge>> incomingEdges = new HashMap<>();

        SnapshotGraph(List<TopologySnapshotNode> nodes, List<TopologySnapshotEdge> edges) {
            nodes.stream().sorted(Comparator.comparing(TopologySnapshotNode::getNodeId)).forEach(n -> {
                nodesById.put(n.getNodeId(), n);
                outgoingEdges.put(n.getNodeId(), new ArrayList<>());
                incomingEdges.put(n.getNodeId(), new ArrayList<>());
            });
            edges.stream().sorted(Comparator.comparing(TopologySnapshotEdge::getEdgeId)).forEach(e -> {
                if (nodesById.containsKey(e.getSourceNodeId()) && nodesById.containsKey(e.getTargetNodeId())) {
                    outgoingEdges.get(e.getSourceNodeId()).add(e);
                    incomingEdges.get(e.getTargetNodeId()).add(e);
                }
            });
        }

        List<UUID> incomingOfType(UUID targetId, RelationshipType type) {
            List<UUID> result = new ArrayList<>();
            for (TopologySnapshotEdge edge : incomingEdges.getOrDefault(targetId, List.of())) {
                if (edge.getRelationshipType() == type) {
                    result.add(edge.getSourceNodeId());
                }
            }
            return result;
        }
    }

    private record SimBfsNode(UUID nodeId, int depth, List<String> path, boolean uncertain) {
    }

    private record SimulationOutcome(
            double exposureScore,
            SeverityLabel severityLabel,
            boolean truncated,
            List<SimulatedImpactItem> directlyAffected,
            List<SimulatedImpactItem> indirectlyAffected,
            List<ComponentSummary> affectedApplications,
            List<String> qualityWarnings,
            List<String> assumptions,
            List<String> uncertaintyIndicators,
            List<String> recommendations
    ) {
    }
}
