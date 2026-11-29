package io.phantom.controlplane.domain.topology;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Request and response DTOs for M8.3 Dependency Intelligence & Blast-Radius Analysis.
 */
public final class DependencyAnalysisContracts {

    public static final int DEFAULT_MAX_DEPTH = 5;
    public static final int HARD_MAX_DEPTH = 10;
    public static final int DEFAULT_MAX_VISITED_NODES = 200;
    public static final int HARD_MAX_VISITED_NODES = 1000;

    private DependencyAnalysisContracts() {
    }

    public enum AnalysisDirection {
        UPSTREAM,
        DOWNSTREAM,
        BOTH
    }

    public enum RelationshipCategory {
        DEPENDENCY,
        STORAGE,
        HOSTING,
        ROUTING,
        OWNERSHIP,
        REPLICATION
    }

    public enum ImpactClassification {
        DIRECT_DEPENDENCY,
        INDIRECT_DEPENDENCY,
        POTENTIAL_IMPACT,
        UNCERTAIN_IMPACT,
        STALE_TOPOLOGY
    }

    public enum SeverityLabel {
        LOW,
        MODERATE,
        HIGH,
        CRITICAL
    }

    public enum TruncationReason {
        NONE,
        MAX_DEPTH_REACHED,
        MAX_VISITED_NODES_REACHED
    }

    public record BlastRadiusRequest(
            @NotNull UUID targetComponentId,
            AnalysisDirection direction,
            @Min(1) @Max(HARD_MAX_DEPTH) Integer maxDepth,
            @Min(1) @Max(HARD_MAX_VISITED_NODES) Integer maxVisitedNodes,
            Set<RelationshipType> relationshipFilters,
            Boolean includeOwnershipRelationships
    ) {
    }

    public record DependencyQueryRequest(
            @NotNull UUID targetComponentId,
            AnalysisDirection direction,
            @Min(1) @Max(HARD_MAX_DEPTH) Integer maxDepth,
            @Min(1) @Max(HARD_MAX_VISITED_NODES) Integer maxVisitedNodes,
            Set<RelationshipType> relationshipFilters,
            Boolean includeOwnershipRelationships
    ) {
    }

    public record SinglePointOfFailureRequest(
            @Min(1) @Max(HARD_MAX_DEPTH) Integer maxDepth,
            @Min(1) @Max(HARD_MAX_VISITED_NODES) Integer maxVisitedNodes,
            @Min(1) @Max(50) Integer minDependantsThreshold,
            Set<RelationshipType> relationshipFilters,
            Boolean includeOwnershipRelationships
    ) {
    }

    public record ComponentSummary(
            UUID id,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            CriticalityLevel criticality,
            ComponentLifecycleState lifecycleState
    ) {
    }

    public record PathHop(
            UUID fromComponentId,
            UUID toComponentId,
            RelationshipType relationshipType,
            RelationshipCategory category,
            String edgeLifecycleState,
            BigDecimal confidenceScore
    ) {
    }

    public record AffectedComponent(
            ComponentSummary component,
            int depth,
            ImpactClassification impactClassification,
            boolean containsStaleOrMissing,
            List<PathHop> shortestPath
    ) {
    }

    public record TopologyQualitySummary(
            long topologyVersion,
            UUID latestSnapshotId,
            Long latestSnapshotVersion,
            boolean latestReconciliationPartial,
            int staleNodesEncountered,
            int missingNodesEncountered,
            int staleEdgesEncountered
    ) {
    }

    public record BlastRadiusResponse(
            UUID topologyId,
            ComponentSummary target,
            AnalysisDirection direction,
            int maxDepthApplied,
            int maxVisitedNodesApplied,
            boolean truncated,
            TruncationReason truncationReason,
            TopologyQualitySummary topologyQuality,
            List<AffectedComponent> directlyAffected,
            List<AffectedComponent> indirectlyAffected,
            List<AffectedComponent> upstreamDependencies,
            Instant analyzedAt
    ) {
    }

    public record ScoreFactor(
            String factor,
            double points,
            String explanation
    ) {
    }

    public record ComponentExposureResponse(
            UUID topologyId,
            ComponentSummary component,
            double rawExposureScore,
            SeverityLabel severityLabel,
            int directDependantsCount,
            int indirectDependantsCount,
            int criticalApplicationsReachable,
            int upstreamDependenciesCount,
            boolean uncertainDueToStaleTopology,
            TopologyQualitySummary topologyQuality,
            List<ScoreFactor> scoreFactors,
            Instant analyzedAt
    ) {
    }

    public record SinglePointOfFailureCandidate(
            ComponentSummary component,
            String candidateClassification,
            double rawExposureScore,
            SeverityLabel severityLabel,
            int totalDownstreamDependants,
            int criticalApplicationsReachable,
            boolean uncertainDueToStaleTopology,
            List<ScoreFactor> scoreFactors
    ) {
    }

    public record SinglePointOfFailureResponse(
            UUID topologyId,
            TopologyQualitySummary topologyQuality,
            int componentsEvaluated,
            boolean truncated,
            List<SinglePointOfFailureCandidate> candidates,
            Instant analyzedAt
    ) {
    }
}
