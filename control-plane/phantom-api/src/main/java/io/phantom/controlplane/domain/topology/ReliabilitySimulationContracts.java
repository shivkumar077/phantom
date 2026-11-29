package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.ComponentSummary;
import io.phantom.controlplane.domain.topology.DependencyAnalysisContracts.SeverityLabel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request and response DTOs for M9.1 Reliability Scenario Simulation.
 */
public final class ReliabilitySimulationContracts {

    private ReliabilitySimulationContracts() {
    }

    public record CreateScenarioRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 2000) String description,
            @NotNull ScenarioFailureType failureType,
            @NotNull UUID targetNodeId,
            Map<String, String> parameters,
            CriticalityLevel severity,
            Boolean enabled
    ) {
    }

    public record ScenarioResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            UUID topologyId,
            String name,
            String description,
            ScenarioFailureType failureType,
            UUID targetNodeId,
            Map<String, String> parameters,
            CriticalityLevel severity,
            long scenarioVersion,
            boolean enabled,
            String createdBy,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record SimulateScenarioRequest(
            @NotNull UUID snapshotId,
            @NotBlank @Size(max = 128) String idempotencyKey,
            @Min(1) @Max(DependencyAnalysisContracts.HARD_MAX_DEPTH) Integer maxDepth,
            @Min(1) @Max(DependencyAnalysisContracts.HARD_MAX_VISITED_NODES) Integer maxVisitedNodes
    ) {
    }

    public record SimulatedImpactItem(
            UUID nodeId,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            CriticalityLevel criticality,
            String impactTier,
            String impactClassification,
            int depth,
            boolean uncertain,
            List<String> dependencyPath
    ) {
    }

    public record SimulationRunResponse(
            UUID runId,
            UUID tenantId,
            UUID environmentId,
            UUID topologyId,
            UUID scenarioId,
            long scenarioVersion,
            UUID snapshotId,
            long snapshotVersion,
            String idempotencyKey,
            SimulationRunStatus status,
            String engineVersion,
            String simulationMode,
            String parametersDigest,
            boolean truncated,
            boolean idempotentReplay,
            String failureDiagnostics,
            Instant startedAt,
            Instant completedAt
    ) {
    }

    public record SimulationResultResponse(
            UUID runId,
            UUID topologyId,
            ScenarioResponse scenario,
            UUID snapshotId,
            long snapshotVersion,
            SimulationRunStatus status,
            String engineVersion,
            String simulationMode,
            ComponentSummary targetResource,
            double exposureScore,
            SeverityLabel severityLabel,
            boolean truncated,
            List<SimulatedImpactItem> directlyAffected,
            List<SimulatedImpactItem> indirectlyAffected,
            List<ComponentSummary> potentiallyAffectedApplications,
            List<String> topologyQualityWarnings,
            List<String> assumptions,
            List<String> uncertaintyIndicators,
            List<String> recommendedInvestigationAreas,
            Instant startedAt,
            Instant completedAt
    ) {
    }
}
