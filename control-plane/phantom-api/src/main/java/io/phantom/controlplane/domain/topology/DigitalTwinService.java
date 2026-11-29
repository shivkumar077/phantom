package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.environment.ExecutionEnvironment;
import io.phantom.controlplane.domain.environment.ExecutionEnvironmentRepository;
import io.phantom.controlplane.domain.project.Project;
import io.phantom.controlplane.domain.project.ProjectRepository;
import io.phantom.controlplane.domain.tenant.Tenant;
import io.phantom.controlplane.domain.tenant.TenantRepository;
import io.phantom.controlplane.domain.topology.DigitalTwinAuthorizationService.AuthorizedTenantContext;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ObservationResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotEdgeSummary;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotNodeSummary;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyEdgeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.UpdateNodeRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Transactional domain service managing PHANTOM's Digital Twin topologies, components,
 * relationships, immutable snapshots, and separated infrastructure observations.
 * Every operation requires a verified {@link AuthorizedTenantContext} and enforces
 * tenant, project, and environment ownership boundaries.
 */
@Service
public class DigitalTwinService {

    private final TenantRepository tenantRepository;
    private final ProjectRepository projectRepository;
    private final ExecutionEnvironmentRepository environmentRepository;
    private final TopologyRepository topologyRepository;
    private final TopologyNodeRepository nodeRepository;
    private final TopologyEdgeRepository edgeRepository;
    private final TopologySnapshotRepository snapshotRepository;
    private final TopologySnapshotNodeRepository snapshotNodeRepository;
    private final TopologySnapshotEdgeRepository snapshotEdgeRepository;
    private final TopologyObservationRepository observationRepository;

    public DigitalTwinService(
            TenantRepository tenantRepository,
            ProjectRepository projectRepository,
            ExecutionEnvironmentRepository environmentRepository,
            TopologyRepository topologyRepository,
            TopologyNodeRepository nodeRepository,
            TopologyEdgeRepository edgeRepository,
            TopologySnapshotRepository snapshotRepository,
            TopologySnapshotNodeRepository snapshotNodeRepository,
            TopologySnapshotEdgeRepository snapshotEdgeRepository,
            TopologyObservationRepository observationRepository
    ) {
        this.tenantRepository = tenantRepository;
        this.projectRepository = projectRepository;
        this.environmentRepository = environmentRepository;
        this.topologyRepository = topologyRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotNodeRepository = snapshotNodeRepository;
        this.snapshotEdgeRepository = snapshotEdgeRepository;
        this.observationRepository = observationRepository;
    }

    @Transactional
    public TopologyResponse createTopology(
            AuthorizedTenantContext auth,
            UUID projectId,
            CreateTopologyRequest request
    ) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(projectId, "projectId must not be null");
        Objects.requireNonNull(request, "request must not be null");

        auth.requireEnvironmentAccess(request.environmentId());

        Tenant tenant = tenantRepository.findById(auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException("Tenant not found: " + auth.tenantId()));
        Project project = projectRepository.findByIdAndTenantId(projectId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Project " + projectId + " not found for tenant " + auth.tenantId()));
        ExecutionEnvironment environment = environmentRepository
                .findByIdAndTenantId(request.environmentId(), auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Environment " + request.environmentId() + " not found for tenant " + auth.tenantId()));

        if (!Objects.equals(environment.getProject().getId(), project.getId())) {
            throw new IllegalArgumentException(
                    "Environment " + environment.getId() + " does not belong to project " + projectId);
        }
        String trimmedName = request.name().trim();
        if (topologyRepository.existsByEnvironmentIdAndName(environment.getId(), trimmedName)) {
            throw new TopologyConflictException(
                    "Topology '" + trimmedName + "' already exists in environment " + environment.getId());
        }

        TopologyLifecycleStatus status = request.lifecycleStatus() != null
                ? request.lifecycleStatus()
                : TopologyLifecycleStatus.ACTIVE;

        Topology topology = new Topology(
                UUID.randomUUID(),
                tenant,
                project,
                environment,
                trimmedName,
                request.description(),
                status
        );
        return toTopologyResponse(topologyRepository.save(topology));
    }

    @Transactional(readOnly = true)
    public TopologyResponse getTopology(AuthorizedTenantContext auth, UUID topologyId) {
        Topology topology = requireAuthorizedTopology(auth, topologyId);
        return toTopologyResponse(topology);
    }

    @Transactional(readOnly = true)
    public List<TopologyResponse> listProjectTopologies(AuthorizedTenantContext auth, UUID projectId) {
        Objects.requireNonNull(auth, "auth must not be null");
        if (projectRepository.findByIdAndTenantId(projectId, auth.tenantId()).isEmpty()) {
            throw new TopologyNotFoundException(
                    "Project " + projectId + " not found for tenant " + auth.tenantId());
        }
        return topologyRepository.findAllByTenantIdAndProjectId(auth.tenantId(), projectId).stream()
                .filter(t -> auth.environmentId() == null || Objects.equals(t.getEnvironment().getId(), auth.environmentId()))
                .map(DigitalTwinService::toTopologyResponse)
                .toList();
    }

    @Transactional
    public TopologyNodeResponse registerComponent(
            AuthorizedTenantContext auth,
            UUID topologyId,
            RegisterNodeRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        Topology topology = requireAuthorizedTopology(auth, topologyId);

        String extId = request.externalResourceId().trim();
        if (nodeRepository.existsByTopologyIdAndExternalResourceId(topologyId, extId)) {
            throw new TopologyConflictException(
                    "Component with externalResourceId '" + extId + "' already exists in topology " + topologyId);
        }

        TopologyNode node = new TopologyNode(
                UUID.randomUUID(),
                topology,
                extId,
                request.displayName(),
                request.componentType(),
                request.provider(),
                request.region(),
                request.availabilityZone(),
                request.lifecycleState() != null ? request.lifecycleState() : ComponentLifecycleState.ACTIVE,
                request.criticality() != null ? request.criticality() : CriticalityLevel.MEDIUM,
                request.metadata(),
                request.labels()
        );
        return toNodeResponse(nodeRepository.save(node));
    }

    @Transactional
    public TopologyNodeResponse updateComponent(
            AuthorizedTenantContext auth,
            UUID topologyId,
            UUID nodeId,
            UpdateNodeRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        requireAuthorizedTopology(auth, topologyId);
        TopologyNode node = nodeRepository.findByIdAndTopologyIdAndTenantId(nodeId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Component " + nodeId + " not found in topology " + topologyId
                                + " for tenant " + auth.tenantId()));

        node.updateComponent(
                request.displayName(),
                request.componentType(),
                request.provider(),
                request.region(),
                request.availabilityZone(),
                request.lifecycleState(),
                request.criticality(),
                request.metadata(),
                request.labels()
        );
        return toNodeResponse(nodeRepository.save(node));
    }

    @Transactional(readOnly = true)
    public List<TopologyNodeResponse> listComponents(AuthorizedTenantContext auth, UUID topologyId) {
        requireAuthorizedTopology(auth, topologyId);
        return nodeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId()).stream()
                .map(DigitalTwinService::toNodeResponse)
                .toList();
    }

    @Transactional
    public TopologyEdgeResponse createRelationship(
            AuthorizedTenantContext auth,
            UUID topologyId,
            CreateEdgeRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        Topology topology = requireAuthorizedTopology(auth, topologyId);

        if (Objects.equals(request.sourceNodeId(), request.targetNodeId())) {
            throw new IllegalArgumentException("Self-referential relationships are not permitted");
        }

        TopologyNode sourceNode = nodeRepository
                .findByIdAndTopologyIdAndTenantId(request.sourceNodeId(), topologyId, auth.tenantId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Source component " + request.sourceNodeId()
                                + " does not exist in topology " + topologyId + " for tenant " + auth.tenantId()));
        TopologyNode targetNode = nodeRepository
                .findByIdAndTopologyIdAndTenantId(request.targetNodeId(), topologyId, auth.tenantId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Target component " + request.targetNodeId()
                                + " does not exist in topology " + topologyId + " for tenant " + auth.tenantId()));

        if (edgeRepository.existsByTopologyIdAndSourceNodeIdAndTargetNodeIdAndRelationshipType(
                topologyId, sourceNode.getId(), targetNode.getId(), request.relationshipType())) {
            throw new TopologyConflictException(
                    "Relationship " + request.relationshipType() + " already exists between "
                            + sourceNode.getId() + " and " + targetNode.getId());
        }

        TopologyEdge edge = new TopologyEdge(
                UUID.randomUUID(),
                topology,
                sourceNode,
                targetNode,
                request.relationshipType(),
                request.criticality() != null ? request.criticality() : CriticalityLevel.MEDIUM,
                request.provenance() != null ? request.provenance() : RelationshipProvenance.MANUAL,
                request.confidenceScore(),
                request.metadata()
        );
        return toEdgeResponse(edgeRepository.save(edge));
    }

    @Transactional
    public void removeRelationship(AuthorizedTenantContext auth, UUID topologyId, UUID edgeId) {
        requireAuthorizedTopology(auth, topologyId);
        TopologyEdge edge = edgeRepository.findByIdAndTopologyIdAndTenantId(edgeId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Relationship " + edgeId + " not found in topology " + topologyId
                                + " for tenant " + auth.tenantId()));
        edgeRepository.delete(edge);
    }

    @Transactional(readOnly = true)
    public List<TopologyEdgeResponse> listRelationships(AuthorizedTenantContext auth, UUID topologyId) {
        requireAuthorizedTopology(auth, topologyId);
        return edgeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId()).stream()
                .map(DigitalTwinService::toEdgeResponse)
                .toList();
    }

    @Transactional
    public ObservationResponse recordObservation(
            AuthorizedTenantContext auth,
            UUID topologyId,
            RecordObservationRequest request
    ) {
        Objects.requireNonNull(request, "request must not be null");
        Topology topology = requireAuthorizedTopology(auth, topologyId);
        auth.requireEnvironmentAccess(request.environmentId());

        ExecutionEnvironment environment = environmentRepository
                .findByIdAndTenantId(request.environmentId(), auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Environment " + request.environmentId() + " not found for tenant " + auth.tenantId()));

        if (!Objects.equals(topology.getEnvironment().getId(), environment.getId())) {
            throw new IllegalArgumentException(
                    "Observation environment " + environment.getId()
                            + " does not match topology environment " + topology.getEnvironment().getId());
        }

        TopologyObservation observation = new TopologyObservation(
                UUID.randomUUID(),
                topology.getTenant(),
                environment,
                topology,
                request.resourceIdentifier(),
                request.observedComponentType(),
                request.observationSource(),
                request.observedState(),
                request.confidence(),
                request.observedAt(),
                request.sourceFingerprint(),
                request.metadata()
        );
        return toObservationResponse(observationRepository.save(observation));
    }

    @Transactional(readOnly = true)
    public List<ObservationResponse> listObservations(AuthorizedTenantContext auth, UUID topologyId) {
        requireAuthorizedTopology(auth, topologyId);
        return observationRepository
                .findAllByTopologyIdAndTenantIdOrderByObservedAtDesc(topologyId, auth.tenantId())
                .stream()
                .map(DigitalTwinService::toObservationResponse)
                .toList();
    }

    /**
     * Captures a consistent, immutable point-in-time snapshot of the topology.
     * Acquires a PESSIMISTIC_WRITE lock on the parent {@link Topology} row so version
     * allocation and node/edge reads are serialized across concurrent requests.
     */
    @Transactional
    public SnapshotResponse createSnapshot(
            AuthorizedTenantContext auth,
            UUID topologyId,
            CreateSnapshotRequest request
    ) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(topologyId, "topologyId must not be null");

        Topology topology = topologyRepository.findByIdAndTenantIdForUpdate(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());

        List<TopologyNode> nodes = nodeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());
        List<TopologyEdge> edges = edgeRepository.findAllByTopologyIdAndTenantId(topologyId, auth.tenantId());

        long nextVersion = snapshotRepository
                .findTopByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyId, auth.tenantId())
                .map(latest -> latest.getVersionNumber() + 1L)
                .orElse(1L);

        RelationshipProvenance provenance = (request != null && request.provenance() != null)
                ? request.provenance()
                : RelationshipProvenance.MANUAL;

        TopologySnapshot snapshot = new TopologySnapshot(
                UUID.randomUUID(),
                topology,
                nextVersion,
                provenance,
                request != null ? request.summaryMetadata() : null,
                nodes.size(),
                edges.size()
        );
        snapshotRepository.save(snapshot);

        List<TopologySnapshotNode> snapshotNodes = nodes.stream()
                .map(node -> new TopologySnapshotNode(UUID.randomUUID(), snapshot, node))
                .toList();
        snapshotNodeRepository.saveAll(snapshotNodes);

        List<TopologySnapshotEdge> snapshotEdges = edges.stream()
                .map(edge -> new TopologySnapshotEdge(UUID.randomUUID(), snapshot, edge))
                .toList();
        snapshotEdgeRepository.saveAll(snapshotEdges);

        snapshot.finalizeSnapshot();
        TopologySnapshot saved = snapshotRepository.save(snapshot);

        while (topology.getCurrentVersion() < nextVersion) {
            topology.incrementAndGetVersion();
        }
        topologyRepository.save(topology);

        return toSnapshotResponse(saved, snapshotNodes, snapshotEdges);
    }

    @Transactional(readOnly = true)
    public SnapshotResponse getSnapshot(AuthorizedTenantContext auth, UUID topologyId, UUID snapshotId) {
        requireAuthorizedTopology(auth, topologyId);
        TopologySnapshot snapshot = snapshotRepository
                .findByIdAndTopologyIdAndTenantId(snapshotId, topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Snapshot " + snapshotId + " not found in topology " + topologyId
                                + " for tenant " + auth.tenantId()));
        List<TopologySnapshotNode> nodes = snapshotNodeRepository.findAllBySnapshotId(snapshot.getId());
        List<TopologySnapshotEdge> edges = snapshotEdgeRepository.findAllBySnapshotId(snapshot.getId());
        return toSnapshotResponse(snapshot, nodes, edges);
    }

    @Transactional(readOnly = true)
    public List<SnapshotResponse> listSnapshots(AuthorizedTenantContext auth, UUID topologyId) {
        requireAuthorizedTopology(auth, topologyId);
        return snapshotRepository
                .findAllByTopologyIdAndTenantIdOrderByVersionNumberDesc(topologyId, auth.tenantId())
                .stream()
                .map(s -> toSnapshotResponse(s, List.of(), List.of()))
                .toList();
    }

    private Topology requireAuthorizedTopology(AuthorizedTenantContext auth, UUID topologyId) {
        Objects.requireNonNull(auth, "auth must not be null");
        Objects.requireNonNull(topologyId, "topologyId must not be null");
        Topology topology = topologyRepository.findByIdAndTenantId(topologyId, auth.tenantId())
                .orElseThrow(() -> new TopologyNotFoundException(
                        "Topology " + topologyId + " not found for tenant " + auth.tenantId()));
        auth.requireEnvironmentAccess(topology.getEnvironment().getId());
        return topology;
    }

    private static TopologyResponse toTopologyResponse(Topology topology) {
        return new TopologyResponse(
                topology.getId(),
                topology.getTenant().getId(),
                topology.getProject().getId(),
                topology.getEnvironment().getId(),
                topology.getName(),
                topology.getDescription(),
                topology.getLifecycleStatus(),
                topology.getCurrentVersion(),
                topology.getCreatedAt(),
                topology.getUpdatedAt()
        );
    }

    private static TopologyNodeResponse toNodeResponse(TopologyNode node) {
        return new TopologyNodeResponse(
                node.getId(),
                node.getTenant().getId(),
                node.getProject().getId(),
                node.getEnvironment().getId(),
                node.getTopology().getId(),
                node.getExternalResourceId(),
                node.getDisplayName(),
                node.getComponentType(),
                node.getProvider(),
                node.getRegion(),
                node.getAvailabilityZone(),
                node.getLifecycleState(),
                node.getCriticality(),
                node.getMetadata(),
                node.getLabels(),
                node.getCreatedAt(),
                node.getUpdatedAt()
        );
    }

    private static TopologyEdgeResponse toEdgeResponse(TopologyEdge edge) {
        return new TopologyEdgeResponse(
                edge.getId(),
                edge.getTenant().getId(),
                edge.getTopology().getId(),
                edge.getSourceNode().getId(),
                edge.getTargetNode().getId(),
                edge.getRelationshipType(),
                edge.getCriticality(),
                edge.getProvenance(),
                edge.getConfidenceScore(),
                edge.getMetadata(),
                edge.getCreatedAt(),
                edge.getUpdatedAt()
        );
    }

    private static ObservationResponse toObservationResponse(TopologyObservation obs) {
        return new ObservationResponse(
                obs.getId(),
                obs.getTenant().getId(),
                obs.getEnvironment().getId(),
                obs.getTopology() != null ? obs.getTopology().getId() : null,
                obs.getResourceIdentifier(),
                obs.getObservedComponentType(),
                obs.getObservationSource(),
                obs.getObservedState(),
                obs.getConfidence(),
                obs.getObservedAt(),
                obs.getReceivedAt(),
                obs.getSourceFingerprint(),
                obs.getMetadata()
        );
    }

    private static SnapshotResponse toSnapshotResponse(
            TopologySnapshot snapshot,
            List<TopologySnapshotNode> nodes,
            List<TopologySnapshotEdge> edges
    ) {
        return new SnapshotResponse(
                snapshot.getId(),
                snapshot.getTenant().getId(),
                snapshot.getTopology().getId(),
                snapshot.getVersionNumber(),
                snapshot.getSnapshotStatus(),
                snapshot.getProvenance(),
                snapshot.getSummaryMetadata(),
                snapshot.getComponentCount(),
                snapshot.getRelationshipCount(),
                snapshot.getCreatedAt(),
                snapshot.getFinalizedAt(),
                nodes.stream().map(n -> new SnapshotNodeSummary(
                        n.getNodeId(),
                        n.getExternalResourceId(),
                        n.getDisplayName(),
                        n.getComponentType(),
                        n.getProvider(),
                        n.getRegion(),
                        n.getAvailabilityZone(),
                        n.getLifecycleState(),
                        n.getCriticality(),
                        n.getMetadataDigest()
                )).toList(),
                edges.stream().map(e -> new SnapshotEdgeSummary(
                        e.getEdgeId(),
                        e.getSourceNodeId(),
                        e.getTargetNodeId(),
                        e.getRelationshipType(),
                        e.getCriticality(),
                        e.getProvenance(),
                        e.getConfidenceScore()
                )).toList()
        );
    }
}
