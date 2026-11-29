package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.AffectedComponent;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ImpactClassification;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.PathHop;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.TruncationReason;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic in-memory adjacency projection of a single tenant-authorized topology.
 * Supports bounded BFS traversal, shortest paths, cycle handling, and stale-path tracking.
 */
final class TopologyGraphProjection {

    private static final BigDecimal LOW_CONFIDENCE_THRESHOLD = new BigDecimal("0.7000");

    private final Map<UUID, TopologyNode> nodesById;
    private final Map<UUID, List<TopologyEdge>> outgoingEdges;
    private final Map<UUID, List<TopologyEdge>> incomingEdges;

    TopologyGraphProjection(List<TopologyNode> nodes, List<TopologyEdge> edges) {
        this.nodesById = new LinkedHashMap<>();
        this.outgoingEdges = new HashMap<>();
        this.incomingEdges = new HashMap<>();

        List<TopologyNode> sortedNodes = nodes.stream()
                .sorted(Comparator.comparing(TopologyNode::getId))
                .toList();
        for (TopologyNode node : sortedNodes) {
            nodesById.put(node.getId(), node);
            outgoingEdges.put(node.getId(), new ArrayList<>());
            incomingEdges.put(node.getId(), new ArrayList<>());
        }

        List<TopologyEdge> sortedEdges = edges.stream()
                .sorted(Comparator.comparing(TopologyEdge::getId))
                .toList();
        for (TopologyEdge edge : sortedEdges) {
            UUID src = edge.getSourceNode().getId();
            UUID tgt = edge.getTargetNode().getId();
            if (nodesById.containsKey(src) && nodesById.containsKey(tgt)) {
                outgoingEdges.get(src).add(edge);
                incomingEdges.get(tgt).add(edge);
            }
        }
    }

    TopologyNode requireNode(UUID nodeId) {
        TopologyNode node = nodesById.get(nodeId);
        if (node == null) {
            throw new TopologyNotFoundException("Component " + nodeId + " not found in topology");
        }
        return node;
    }

    List<TopologyNode> allNodes() {
        return List.copyOf(nodesById.values());
    }

    TraversalResult traverseUpstream(
            UUID startNodeId,
            RelationshipTraversalPolicy policy,
            int maxDepth,
            int maxVisitedNodes
    ) {
        return bfs(startNodeId, policy, maxDepth, maxVisitedNodes, true);
    }

    TraversalResult traverseDownstream(
            UUID startNodeId,
            RelationshipTraversalPolicy policy,
            int maxDepth,
            int maxVisitedNodes
    ) {
        return bfs(startNodeId, policy, maxDepth, maxVisitedNodes, false);
    }

    private TraversalResult bfs(
            UUID startNodeId,
            RelationshipTraversalPolicy policy,
            int maxDepth,
            int maxVisitedNodes,
            boolean upstream
    ) {
        requireNode(startNodeId);
        Deque<BfsState> queue = new ArrayDeque<>();
        Set<UUID> visited = new HashSet<>();
        visited.add(startNodeId);
        queue.add(new BfsState(startNodeId, 0, List.of(), false));

        List<AffectedComponent> discovered = new ArrayList<>();
        Set<UUID> staleNodes = new HashSet<>();
        Set<UUID> missingNodes = new HashSet<>();
        Set<UUID> staleEdges = new HashSet<>();
        boolean truncated = false;
        TruncationReason truncationReason = TruncationReason.NONE;

        TopologyNode startNode = nodesById.get(startNodeId);
        if (startNode.getLifecycleState() == ComponentLifecycleState.STALE) {
            staleNodes.add(startNodeId);
        } else if (startNode.getLifecycleState() == ComponentLifecycleState.MISSING) {
            missingNodes.add(startNodeId);
        }

        while (!queue.isEmpty()) {
            BfsState current = queue.poll();
            if (current.depth >= maxDepth) {
                // Check if there are further unexplored allowed neighbors to accurately report truncation
                List<TopologyEdge> peekEdges = upstream
                        ? outgoingEdges.getOrDefault(current.nodeId, List.of())
                        : incomingEdges.getOrDefault(current.nodeId, List.of());
                for (TopologyEdge edge : peekEdges) {
                    if (!policy.allows(edge.getRelationshipType())) {
                        continue;
                    }
                    UUID nextId = upstream ? edge.getTargetNode().getId() : edge.getSourceNode().getId();
                    if (!visited.contains(nextId)) {
                        truncated = true;
                        truncationReason = TruncationReason.MAX_DEPTH_REACHED;
                        break;
                    }
                }
                continue;
            }

            List<TopologyEdge> edges = upstream
                    ? outgoingEdges.getOrDefault(current.nodeId, List.of())
                    : incomingEdges.getOrDefault(current.nodeId, List.of());

            for (TopologyEdge edge : edges) {
                if (!policy.allows(edge.getRelationshipType())) {
                    continue;
                }
                UUID nextId = upstream ? edge.getTargetNode().getId() : edge.getSourceNode().getId();
                if (!visited.add(nextId)) {
                    continue;
                }

                if (visited.size() - 1 > maxVisitedNodes) {
                    truncated = true;
                    truncationReason = TruncationReason.MAX_VISITED_NODES_REACHED;
                    queue.clear();
                    break;
                }

                TopologyNode nextNode = nodesById.get(nextId);
                boolean edgeStale = !"ACTIVE".equals(edge.getLifecycleState());
                boolean edgeLowConfidence = edge.getConfidenceScore() != null
                        && edge.getConfidenceScore().compareTo(LOW_CONFIDENCE_THRESHOLD) < 0;
                boolean nodeStale = nextNode.getLifecycleState() == ComponentLifecycleState.STALE;
                boolean nodeMissing = nextNode.getLifecycleState() == ComponentLifecycleState.MISSING;

                if (edgeStale) {
                    staleEdges.add(edge.getId());
                }
                if (nodeStale) {
                    staleNodes.add(nextId);
                }
                if (nodeMissing) {
                    missingNodes.add(nextId);
                }

                boolean pathUncertain = current.uncertain || edgeStale || edgeLowConfidence || nodeStale || nodeMissing;
                List<PathHop> nextPath = new ArrayList<>(current.path.size() + 1);
                nextPath.addAll(current.path);
                nextPath.add(new PathHop(
                        edge.getSourceNode().getId(),
                        edge.getTargetNode().getId(),
                        edge.getRelationshipType(),
                        RelationshipTraversalPolicy.categorize(edge.getRelationshipType()),
                        edge.getLifecycleState(),
                        edge.getConfidenceScore()
                ));

                int nextDepth = current.depth + 1;
                ImpactClassification classification;
                if (pathUncertain) {
                    classification = ImpactClassification.UNCERTAIN_IMPACT;
                } else if (upstream) {
                    classification = nextDepth == 1
                            ? ImpactClassification.DIRECT_DEPENDENCY
                            : ImpactClassification.INDIRECT_DEPENDENCY;
                } else {
                    classification = nextDepth == 1
                            ? ImpactClassification.DIRECT_DEPENDENCY
                            : ImpactClassification.POTENTIAL_IMPACT;
                }

                discovered.add(new AffectedComponent(
                        toSummary(nextNode),
                        nextDepth,
                        classification,
                        pathUncertain,
                        List.copyOf(nextPath)
                ));

                queue.add(new BfsState(nextId, nextDepth, nextPath, pathUncertain));
            }
        }

        return new TraversalResult(
                List.copyOf(discovered),
                truncated,
                truncationReason,
                staleNodes.size(),
                missingNodes.size(),
                staleEdges.size()
        );
    }

    static ComponentSummary toSummary(TopologyNode node) {
        return new ComponentSummary(
                node.getId(),
                node.getExternalResourceId(),
                node.getDisplayName(),
                node.getComponentType(),
                node.getCriticality(),
                node.getLifecycleState()
        );
    }

    private record BfsState(
            UUID nodeId,
            int depth,
            List<PathHop> path,
            boolean uncertain
    ) {
    }

    record TraversalResult(
            List<AffectedComponent> affected,
            boolean truncated,
            TruncationReason truncationReason,
            int staleNodesEncountered,
            int missingNodesEncountered,
            int staleEdgesEncountered
    ) {
    }
}
