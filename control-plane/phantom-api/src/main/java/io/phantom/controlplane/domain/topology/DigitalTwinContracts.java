package io.phantom.controlplane.domain.topology;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * API contracts (request/response DTOs) for the Digital Twin domain.
 * Persistence entities are never exposed directly over HTTP.
 */
public final class DigitalTwinContracts {

    private DigitalTwinContracts() {
    }

    public record CreateTopologyRequest(
            @NotNull UUID environmentId,
            @NotBlank @Size(max = 160) String name,
            @Size(max = 2000) String description,
            TopologyLifecycleStatus lifecycleStatus
    ) {
    }

    public record TopologyResponse(
            UUID id,
            UUID tenantId,
            UUID projectId,
            UUID environmentId,
            String name,
            String description,
            TopologyLifecycleStatus lifecycleStatus,
            long currentVersion,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record RegisterNodeRequest(
            @NotBlank @Size(max = 255) String externalResourceId,
            @NotBlank @Size(max = 160) String displayName,
            @NotNull ComponentType componentType,
            @NotNull InfrastructureProvider provider,
            @Size(max = 64) String region,
            @Size(max = 64) String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            Map<String, String> metadata,
            Map<String, String> labels
    ) {
    }

    public record UpdateNodeRequest(
            @Size(max = 160) String displayName,
            ComponentType componentType,
            InfrastructureProvider provider,
            @Size(max = 64) String region,
            @Size(max = 64) String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            Map<String, String> metadata,
            Map<String, String> labels
    ) {
    }

    public record TopologyNodeResponse(
            UUID id,
            UUID tenantId,
            UUID projectId,
            UUID environmentId,
            UUID topologyId,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            InfrastructureProvider provider,
            String region,
            String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            Map<String, String> metadata,
            Map<String, String> labels,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record CreateEdgeRequest(
            @NotNull UUID sourceNodeId,
            @NotNull UUID targetNodeId,
            @NotNull RelationshipType relationshipType,
            CriticalityLevel criticality,
            RelationshipProvenance provenance,
            @DecimalMin("0.0000") @DecimalMax("1.0000") BigDecimal confidenceScore,
            Map<String, String> metadata
    ) {
    }

    public record TopologyEdgeResponse(
            UUID id,
            UUID tenantId,
            UUID topologyId,
            UUID sourceNodeId,
            UUID targetNodeId,
            RelationshipType relationshipType,
            CriticalityLevel criticality,
            RelationshipProvenance provenance,
            BigDecimal confidenceScore,
            Map<String, String> metadata,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record RecordObservationRequest(
            @NotNull UUID environmentId,
            @NotBlank @Size(max = 255) String resourceIdentifier,
            @NotNull ComponentType observedComponentType,
            @NotNull ObservationSource observationSource,
            @NotNull ComponentLifecycleState observedState,
            @NotNull @DecimalMin("0.0000") @DecimalMax("1.0000") BigDecimal confidence,
            @NotNull Instant observedAt,
            @Size(max = 128) String sourceFingerprint,
            Map<String, String> metadata
    ) {
    }

    public record ObservationResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            UUID topologyId,
            String resourceIdentifier,
            ComponentType observedComponentType,
            ObservationSource observationSource,
            ComponentLifecycleState observedState,
            BigDecimal confidence,
            Instant observedAt,
            Instant receivedAt,
            String sourceFingerprint,
            Map<String, String> metadata
    ) {
    }

    public record CreateSnapshotRequest(
            RelationshipProvenance provenance,
            Map<String, String> summaryMetadata
    ) {
    }

    public record SnapshotNodeSummary(
            UUID nodeId,
            String externalResourceId,
            String displayName,
            ComponentType componentType,
            InfrastructureProvider provider,
            String region,
            String availabilityZone,
            ComponentLifecycleState lifecycleState,
            CriticalityLevel criticality,
            String metadataDigest
    ) {
    }

    public record SnapshotEdgeSummary(
            UUID edgeId,
            UUID sourceNodeId,
            UUID targetNodeId,
            RelationshipType relationshipType,
            CriticalityLevel criticality,
            RelationshipProvenance provenance,
            BigDecimal confidenceScore
    ) {
    }

    public record SnapshotResponse(
            UUID id,
            UUID tenantId,
            UUID topologyId,
            long versionNumber,
            SnapshotStatus snapshotStatus,
            RelationshipProvenance provenance,
            Map<String, String> summaryMetadata,
            int componentCount,
            int relationshipCount,
            Instant createdAt,
            Instant finalizedAt,
            List<SnapshotNodeSummary> nodes,
            List<SnapshotEdgeSummary> edges
    ) {
    }

    public record ApiErrorResponse(
            String error,
            String message,
            Instant timestamp
    ) {
    }

    public record ReconcileTopologyRequest(
            @NotNull UUID batchId,
            @NotBlank @Size(max = 128) String idempotencyKey,
            boolean completeFullScan
    ) {
    }

    public record ReconciliationRunResponse(
            UUID id,
            UUID tenantId,
            UUID environmentId,
            UUID topologyId,
            UUID batchId,
            UUID discoveryId,
            ObservationSource sourceType,
            String idempotencyKey,
            ReconciliationRunStatus status,
            boolean completeFullScan,
            boolean idempotentReplay,
            int observationsExamined,
            int nodesCreated,
            int nodesUpdated,
            int nodesUnchanged,
            int nodesMarkedStale,
            int edgesCreated,
            int edgesUpdated,
            int edgesUnchanged,
            int edgesMarkedStale,
            int unresolvedRelationships,
            int conflictsCount,
            UUID snapshotId,
            List<String> unresolvedDiagnostics,
            String failureSummary,
            Instant startedAt,
            Instant completedAt
    ) {
    }
}
