package io.phantom.controlplane.domain.topology;

import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ApiErrorResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateEdgeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateSnapshotRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.CreateTopologyRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.ObservationResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RecordObservationRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.RegisterNodeRequest;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.SnapshotResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyEdgeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyNodeResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.TopologyResponse;
import io.phantom.controlplane.domain.topology.DigitalTwinContracts.UpdateNodeRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped REST API for PHANTOM Digital Twin topologies, components,
 * relationships, observations, and immutable snapshots.
 */
@RestController
@RequestMapping("/api/v1")
public class DigitalTwinController {

    public static final String TENANT_HEADER = "X-Phantom-Tenant-Id";

    private final DigitalTwinService digitalTwinService;

    public DigitalTwinController(DigitalTwinService digitalTwinService) {
        this.digitalTwinService = digitalTwinService;
    }

    @PostMapping(
            value = "/projects/{projectId}/topologies",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyResponse> createTopology(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("projectId") UUID projectId,
            @Valid @RequestBody CreateTopologyRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createTopology(tenantId, projectId, request));
    }

    @GetMapping(value = "/projects/{projectId}/topologies", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyResponse>> listProjectTopologies(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("projectId") UUID projectId
    ) {
        return ResponseEntity.ok(digitalTwinService.listProjectTopologies(tenantId, projectId));
    }

    @GetMapping(value = "/topologies/{topologyId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TopologyResponse> getTopology(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        return ResponseEntity.ok(digitalTwinService.getTopology(tenantId, topologyId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/nodes",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyNodeResponse> registerNode(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody RegisterNodeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.registerComponent(tenantId, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/nodes", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyNodeResponse>> listNodes(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        return ResponseEntity.ok(digitalTwinService.listComponents(tenantId, topologyId));
    }

    @PatchMapping(
            value = "/topologies/{topologyId}/nodes/{nodeId}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyNodeResponse> updateNode(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("nodeId") UUID nodeId,
            @Valid @RequestBody UpdateNodeRequest request
    ) {
        return ResponseEntity.ok(digitalTwinService.updateComponent(tenantId, topologyId, nodeId, request));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/edges",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<TopologyEdgeResponse> createEdge(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody CreateEdgeRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createRelationship(tenantId, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/edges", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<TopologyEdgeResponse>> listEdges(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        return ResponseEntity.ok(digitalTwinService.listRelationships(tenantId, topologyId));
    }

    @DeleteMapping(value = "/topologies/{topologyId}/edges/{edgeId}")
    public ResponseEntity<Void> removeEdge(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("edgeId") UUID edgeId
    ) {
        digitalTwinService.removeRelationship(tenantId, topologyId, edgeId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(
            value = "/topologies/{topologyId}/observations",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ObservationResponse> recordObservation(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody RecordObservationRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.recordObservation(tenantId, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/observations", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ObservationResponse>> listObservations(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        return ResponseEntity.ok(digitalTwinService.listObservations(tenantId, topologyId));
    }

    @PostMapping(
            value = "/topologies/{topologyId}/snapshots",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<SnapshotResponse> createSnapshot(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @Valid @RequestBody(required = false) CreateSnapshotRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(digitalTwinService.createSnapshot(tenantId, topologyId, request));
    }

    @GetMapping(value = "/topologies/{topologyId}/snapshots", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<SnapshotResponse>> listSnapshots(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId
    ) {
        return ResponseEntity.ok(digitalTwinService.listSnapshots(tenantId, topologyId));
    }

    @GetMapping(value = "/topologies/{topologyId}/snapshots/{snapshotId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SnapshotResponse> getSnapshot(
            @RequestHeader(TENANT_HEADER) UUID tenantId,
            @PathVariable("topologyId") UUID topologyId,
            @PathVariable("snapshotId") UUID snapshotId
    ) {
        return ResponseEntity.ok(digitalTwinService.getSnapshot(tenantId, topologyId, snapshotId));
    }

    @ExceptionHandler(TopologyNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(TopologyNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiErrorResponse("NOT_FOUND", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler(TopologyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(TopologyConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiErrorResponse("CONFLICT", ex.getMessage(), Instant.now()));
    }

    @ExceptionHandler({
            IllegalArgumentException.class,
            IllegalStateException.class,
            MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("BAD_REQUEST", ex.getMessage(), Instant.now()));
    }
}
